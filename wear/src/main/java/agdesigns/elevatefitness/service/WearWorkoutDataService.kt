package agdesigns.elevatefitness.service

import agdesigns.elevatefitness.widget.WIDGET_DATA_PATH
import agdesigns.elevatefitness.widget.updateWorkoutWidget
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.horologist.annotations.ExperimentalHorologistApi
import com.google.android.horologist.data.WearDataLayerRegistry
import com.google.android.horologist.data.WearDataService
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.runBlocking
import javax.inject.Inject

@AndroidEntryPoint
class WearWorkoutDataService: WearDataService() {
    @OptIn(ExperimentalHorologistApi::class)
    @Inject
    override lateinit var registry: WearDataLayerRegistry

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        // read before the buffer is consumed
        val widgetDataChanged = dataEvents.any { it.dataItem.uri.path == WIDGET_DATA_PATH }
        super.onDataChanged(dataEvents)
        // called on a background thread, the service may be destroyed as soon as this returns
        if (widgetDataChanged)
            runBlocking { updateWorkoutWidget(applicationContext) }
    }
}
