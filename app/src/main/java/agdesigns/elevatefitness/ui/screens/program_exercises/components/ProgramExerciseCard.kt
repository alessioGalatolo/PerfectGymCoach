package agdesigns.elevatefitness.ui.screens.program_exercises.components

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.db.entity.Exercise
import agdesigns.elevatefitness.data.db.entity.ProgramExercise
import agdesigns.elevatefitness.ui.navigation.AddExerciseDialogDestination
import agdesigns.elevatefitness.ui.navigation.DestinationsNavigator
import agdesigns.elevatefitness.ui.common.addExerciseDialogKey
import agdesigns.elevatefitness.ui.common.sharedContentEnabled
import agdesigns.elevatefitness.utils.isMultiPaneLayout
import agdesigns.elevatefitness.ui.common.SharedElementType
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment.TopRight
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.toBitmap
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyListState
import agdesigns.elevatefitness.ui.common.heroImage


@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
context(lazyItemScope: LazyItemScope)
fun SharedTransitionScope.ProgramExerciseCard(
    animatedVisibilityScope: AnimatedVisibilityScope,
    navigator: DestinationsNavigator,
    reorderableListState: ReorderableLazyListState,
    exercise: Exercise?,
    programExercise: ProgramExercise,
    brightImage: MutableState<Boolean>,
    dragStarted: MutableState<Boolean>,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    moveUp: () -> Unit,
    moveDown: () -> Unit,
    deleteExercise: () -> Unit,
    duplicateExercise: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }
    val sharedKey = { type: SharedElementType ->
        addExerciseDialogKey(type, programExercise.extExerciseId, programExercise.programExerciseId)
    }
    // On multi-pane layouts the dialog opens in another pane while this card stays on screen
    val sharedConfig = sharedContentEnabled(!isMultiPaneLayout())
    with(lazyItemScope) {
        ReorderableItem(reorderableListState, key = programExercise.programExerciseId) {
            val interactionSource = remember { MutableInteractionSource() }
            ElevatedCard(
                onClick = {
                    navigator.navigate(
                        AddExerciseDialogDestination(
                            previewExercise = exercise!!,
                            programId = programExercise.extProgramId,
                            programExerciseId = programExercise.programExerciseId,
                            continueAdding = false
                        )
                    )
                },
                interactionSource = interactionSource,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = dimensionResource(R.dimen.card_outside_padding),
                        vertical = dimensionResource(R.dimen.card_space_between) / 2
                    )
                    .longPressDraggableHandle(
                        onDragStarted = {
                            dragStarted.value = true
                            haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                        },
                        onDragStopped = {
                            dragStarted.value = false
                            haptic.performHapticFeedback(HapticFeedbackType.GestureEnd)
                        },
                        interactionSource = interactionSource,
                    )
                    .sharedBounds(
                        rememberSharedContentState(
                            sharedKey(SharedElementType.Bounds),
                            sharedConfig
                        ),
                        animatedVisibilityScope,
                        boundsTransform = { _, _ ->
                            MotionScheme.expressive().slowSpatialSpec()
                        }
                    )
                    // clip removes card elevation, we need to reapply the shadow
                    .shadow(1.dp, CardDefaults.shape)
                    .clip(CardDefaults.shape)
            ) {
                this@ElevatedCard.AnimatedVisibility(!dragStarted.value) {
                    Box(Modifier.fillMaxWidth()) {
                        AsyncImage(
                            ImageRequest.Builder(context)
                                .allowHardware(false)
                                .data(exercise?.image ?: R.drawable.finish_workout)
                                .crossfade(true)
                                .listener { _, result ->
                                    val image = result.image.toBitmap()
                                    Palette.from(image).maximumColorCount(3)
                                        .clearFilters()
                                        .setRegion(image.width - 50, 0, image.width, 50)
                                        .generate {
                                            brightImage.value = (ColorUtils.calculateLuminance(
                                                it?.getDominantColor(
                                                    Color.Black.toArgb()
                                                ) ?: 0
                                            )) > 0.5
                                        }
                                }
                                .build(),
                            stringResource(R.string.exercise_image),
                            Modifier
                                // sized on the card, not the window, which may hold several panes
                                .heroImage(aspectRatio = 3f, maxHeight = 200.dp)
                                .align(Alignment.TopCenter)
                                .sharedElement(
                                    rememberSharedContentState(
                                        sharedKey(SharedElementType.Image),
                                        sharedConfig
                                    ),
                                    animatedVisibilityScope,
                                    boundsTransform = { _, _ ->
                                        MotionScheme.expressive().slowSpatialSpec()
                                    }
                                )
                                .clip(RoundedCornerShape(12.dp)),
                            contentScale = ContentScale.Crop
                        )
                        IconButton(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .draggableHandle(
                                    onDragStarted = {
                                        dragStarted.value = true
                                        haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                    },
                                    onDragStopped = {
                                        dragStarted.value = false
                                        haptic.performHapticFeedback(HapticFeedbackType.GestureEnd)
                                    },
                                    interactionSource = interactionSource,
                                ),
                            onClick = {},

                        ) {
                            Icon(
                                Icons.Rounded.DragHandle,
                                contentDescription = stringResource(R.string.reorder_icon),
                                tint = if (brightImage.value) Color.Black else Color.White
                            )
                        }
                        Box(
                            modifier = Modifier
                                .wrapContentSize()
                                .align(TopRight)
                        ) {
                            TooltipBox(
                                positionProvider =
                                    TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                                tooltip = { PlainTooltip { Text(stringResource(R.string.morevert_icon_options)) } },
                                state = rememberTooltipState(),
                            ) {
                                IconButton(onClick = { menuExpanded = true }) {
                                    Icon(
                                        Icons.Default.MoreVert,
                                        contentDescription = stringResource(R.string.morevert_icon_options),
                                        tint = if (brightImage.value) Color.Black else Color.White
                                    )
                                }
                            }
                            DropdownMenuPopup(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false }
                            ) {
                                DropdownMenuGroup(
                                    shapes = MenuDefaults.groupShape(0, 1),
                                    interactionSource = remember { MutableInteractionSource() },
                                ) {
                                    DropdownMenuItem(
                                        shape = MenuDefaults.itemShape(0, 5).shape,
                                        text = { Text(stringResource(R.string.move_up)) },
                                        onClick = {
                                            moveUp()
                                            menuExpanded = false
                                        },
                                        enabled = canMoveUp,
                                        leadingIcon = {
                                            Icon(
                                                Icons.Outlined.ArrowUpward,
                                                contentDescription = stringResource(R.string.move_up)
                                            )
                                        }
                                    )
                                    DropdownMenuItem(
                                        shape = MenuDefaults.itemShape(1, 5).shape,
                                        text = { Text(stringResource(R.string.move_down)) },
                                        onClick = {
                                            moveDown()
                                            menuExpanded = false
                                        },
                                        enabled = canMoveDown,
                                        leadingIcon = {
                                            Icon(
                                                Icons.Outlined.ArrowDownward,
                                                contentDescription = stringResource(R.string.move_down)
                                            )
                                        }
                                    )
                                    DropdownMenuItem(
                                        shape = MenuDefaults.itemShape(2, 5).shape,
                                        text = { Text(stringResource(R.string.edit)) },
                                        onClick = {
                                            navigator.navigate(
                                                AddExerciseDialogDestination(
                                                    previewExercise = exercise!!,
                                                    programId = programExercise.extProgramId,
                                                    programExerciseId = programExercise.programExerciseId,
                                                    continueAdding = false
                                                )
                                            )
                                            menuExpanded = false
                                        },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Outlined.Edit,
                                                contentDescription = stringResource(R.string.edit)
                                            )
                                        }
                                    )
                                    DropdownMenuItem(
                                        shape = MenuDefaults.itemShape(3, 5).shape,
                                        text = { Text(stringResource(R.string.duplicate)) },
                                        onClick = {
                                            duplicateExercise()
                                            menuExpanded = false
                                        },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Default.ContentCopy,
                                                contentDescription = null // FIXME
                                            )
                                        }
                                    )
                                    DropdownMenuItem(
                                        shape = MenuDefaults.itemShape(4, 5).shape,
                                        text = { Text(stringResource(R.string.remove)) },
                                        onClick = {
                                            deleteExercise()
                                            menuExpanded = false
                                        },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Outlined.Delete,
                                                contentDescription = stringResource(R.string.delete)
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
                Column(Modifier.padding(dimensionResource(R.dimen.card_inner_padding))) {
                    val variation =
                        if (programExercise.variation.isBlank()) "" else " (${programExercise.variation})"
                    Text(
                        text = (exercise?.name ?: "") + variation,
                        style = MaterialTheme.typography.titleLarge,
                        // bounds, not element: the dialog title has no variation, so the texts differ
                        modifier = Modifier.sharedBounds(
                            rememberSharedContentState(
                                sharedKey(SharedElementType.Title),
                                sharedConfig
                            ),
                            animatedVisibilityScope,
                            boundsTransform = { _, _ ->
                                MotionScheme.expressive().slowSpatialSpec()
                            },
                            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds()
                        )
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(text = buildAnnotatedString {
                        withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                            append(stringResource(R.string.sets))
                            append(": ")
                        }
                        append(programExercise.reps.size.toString())
                        withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                            append(" • ")
                            if (programExercise.overriddenDurationBased) {
                                append(stringResource(R.string.exercise_hold))
                                append(" (s)")
                            } else
                                append(stringResource(R.string.reps))
                            append(": ")
                        }
                        if (programExercise.reps.all { it == programExercise.reps[0] })
                            append(programExercise.reps[0].toString())
                        else
                            append(programExercise.reps.joinToString(", "))
                        withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                            append(" • ")
                            append(stringResource(R.string.rest))
                            append(": ")
                        }
                        if (programExercise.rest.all { it == programExercise.rest[0] })
                            append(programExercise.rest[0].toString() + "s")
                        else
                            append(programExercise.rest.joinToString("s, ") + "s")
                    })
                    if (programExercise.note.isNotBlank())
                        Text(text = buildAnnotatedString {
                            withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                                append(stringResource(R.string.note))
                            }
                            append(programExercise.note)
                        })
                }
            }
        }
    }
}