package agdesigns.elevatefitness.ui.common

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.ELEVATE_FITNESS_SHARE_MIME_TYPE
import agdesigns.elevatefitness.utils.getShareFileUri
import android.content.ClipData
import android.content.ClipDescription
import android.net.Uri
import android.view.View
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.awaitDragOrCancellation
import androidx.compose.ui.draganddrop.DragAndDropSourceModifierNode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.toSize
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.runBlocking

/** Drag a plan to another app or window, as the same file of the share button. */
@Composable
fun Modifier.planDragSource(planName: String, planJson: suspend () -> String): Modifier {
    val context = LocalContext.current
    val shadow = rememberGraphicsLayer()
    return this
        .drawWithContent {
            shadow.record { this@drawWithContent.drawContent() }
            drawLayer(shadow)
        }
        .then(ClickableDragSourceElement(shadow, planName to planJson) {
            // the file is small and read from the local database, and the drag can't start without it
            val uri = getShareFileUri(context, planName, runBlocking { planJson() })
            DragAndDropTransferData(
                ClipData(
                    ClipDescription(planName, arrayOf(ELEVATE_FITNESS_SHARE_MIME_TYPE)),
                    ClipData.Item(uri)
                ),
                // only the window where the drag started can see it, so that it is not a target too
                localState = uri,
                flags = View.DRAG_FLAG_GLOBAL or View.DRAG_FLAG_GLOBAL_URI_READ
            )
        })
}

/** Like dragAndDropSource, which ignores long presses on something that can also be clicked. */
private class ClickableDragSourceElement(
    private val shadow: GraphicsLayer,
    private val key: Any,
    private val transferData: () -> DragAndDropTransferData
) : ModifierNodeElement<ClickableDragSourceNode>() {
    override fun create() = ClickableDragSourceNode(shadow, transferData)

    override fun update(node: ClickableDragSourceNode) {
        node.shadow = shadow
        node.transferData = transferData
    }

    override fun equals(other: Any?) =
        other is ClickableDragSourceElement && other.shadow == shadow && other.key == key

    override fun hashCode() = 31 * shadow.hashCode() + key.hashCode()
}

private class ClickableDragSourceNode(
    var shadow: GraphicsLayer,
    var transferData: () -> DragAndDropTransferData
) : DelegatingNode() {
    private val source = delegate(DragAndDropSourceModifierNode {
        startDragAndDropTransfer(transferData(), shadow.size.toSize()) { drawLayer(shadow) }
    })

    init {
        delegate(SuspendingPointerInputModifierNode {
            awaitEachGesture {
                // used by the click
                val down = awaitFirstDown(requireUnconsumed = false)
                val start = if (down.type == PointerType.Mouse) {
                    if (!currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
                    // at the first movement: for a mouse the swipe to archive doesn't wait for more
                    awaitDragOrCancellation(down.id)?.takeIf { it.pressed }?.also { it.consume() }
                } else awaitLongPressOrCancellation(down.id)
                if (start != null) source.requestDragAndDropTransfer(down.position)
            }
        })
    }
}

/** Around the whole app: files of plans from other apps can be dropped anywhere. */
@Composable
fun PlanDropTarget(onDrop: (Uri) -> Unit, content: @Composable () -> Unit) {
    val activity = LocalActivity.current
    val currentOnDrop by rememberUpdatedState(onDrop)
    var isOver by remember { mutableStateOf(false) }
    val target = remember(activity) {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) {
                isOver = true
            }

            override fun onExited(event: DragAndDropEvent) {
                isOver = false
            }

            override fun onEnded(event: DragAndDropEvent) {
                isOver = false
            }

            override fun onDrop(event: DragAndDropEvent): Boolean {
                isOver = false
                val dragEvent = event.toAndroidDragEvent()
                val uri = dragEvent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
                    ?: return false
                // not released: it is only needed until the file is read, and ends with the activity
                activity?.requestDragAndDropPermissions(dragEvent)
                currentOnDrop(uri)
                return true
            }
        }
    }
    Box(
        Modifier.dragAndDropTarget(
            shouldStartDragAndDrop = { event ->
                val dragEvent = event.toAndroidDragEvent()
                // no local state: it is not a plan dragged from this same window.
                // File managers don't know the type of plans
                dragEvent.localState == null && dragEvent.clipDescription?.let {
                    it.hasMimeType(ELEVATE_FITNESS_SHARE_MIME_TYPE) ||
                            it.hasMimeType("application/octet-stream")
                } == true
            },
            target = target
        )
    ) {
        content()
        AnimatedVisibility(visible = isOver, enter = fadeIn(), exit = fadeOut()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f))
            ) {
                Text(
                    stringResource(R.string.drop_plan_here),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}
