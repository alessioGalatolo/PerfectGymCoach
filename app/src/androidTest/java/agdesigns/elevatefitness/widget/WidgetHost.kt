package agdesigns.elevatefitness.widget

import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.media.ImageReader
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.core.graphics.applyCanvas
import androidx.core.graphics.createBitmap
import androidx.test.platform.app.InstrumentationRegistry

/** Draws RemoteViews in a window of a display of its own, as the player needs to be attached. */
object WidgetHost {
    fun draw(context: Context, views: RemoteViews, width: Int, height: Int): Bitmap {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        val display = context.getSystemService(DisplayManager::class.java).createVirtualDisplay(
            "widget", width, height, context.resources.displayMetrics.densityDpi, reader.surface,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
        )
        val bitmap = createBitmap(width, height)
        lateinit var presentation: Presentation
        lateinit var parent: FrameLayout
        try {
            instrumentation.runOnMainSync {
                presentation = Presentation(context, display.display)
                parent = FrameLayout(context)
                parent.addView(views.apply(context, parent))
                presentation.setContentView(parent, ViewGroup.LayoutParams(width, height))
                presentation.show()
            }
            // a failure while drawing is only visible from the second time
            repeat(2) {
                Thread.sleep(FRAME_MILLIS)
                instrumentation.runOnMainSync {
                    bitmap.applyCanvas {
                        drawColor(Color.WHITE)
                        parent.draw(this)
                    }
                }
            }
        } finally {
            instrumentation.runOnMainSync { presentation.dismiss() }
            display.release()
            reader.close()
        }
        return bitmap
    }

    private const val FRAME_MILLIS = 60L
}
