package agdesigns.elevatefitness.di

import agdesigns.elevatefitness.MainApplication
import agdesigns.elevatefitness.data.AutoBackupRepository
import agdesigns.elevatefitness.data.MediaPlayingRepository
import agdesigns.elevatefitness.data.PhoneWorkoutRepository
import agdesigns.elevatefitness.data.PreferenceRepository
import agdesigns.elevatefitness.data.Repository
import agdesigns.elevatefitness.data.V1PrefsMigration
import agdesigns.elevatefitness.data.V2PrefsMigration
import agdesigns.elevatefitness.data.db.WorkoutDatabase
import agdesigns.elevatefitness.service.NotificationService
import agdesigns.elevatefitness.widget.WidgetUpdater
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.lifecycle.ViewModel
import com.google.android.horologist.annotations.ExperimentalHorologistApi
import com.google.android.horologist.data.WearDataLayerRegistry
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.MetroViewModelFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlin.reflect.KClass

private const val PREFS_FILE = "app_prefs"

/** What the classes created by Android (activities, services, widgets...) can't get in the constructor. */
val Context.appGraph: AppGraph
    get() = (applicationContext as MainApplication).graph

/**
 * All the dependencies of the app. The only [Context] in it is the application. Classes with
 * [Inject] are found on their own, here there are only the ones that need code to be created
 * (see also [DataLayerBindings]).
 */
@OptIn(ExperimentalHorologistApi::class)
@DependencyGraph(AppScope::class)
interface AppGraph : ViewModelGraph {
    val autoBackupRepository: AutoBackupRepository
    val mediaPlayingRepository: MediaPlayingRepository
    val notificationService: NotificationService
    val phoneWorkoutRepository: PhoneWorkoutRepository
    val preferences: PreferenceRepository
    val registry: WearDataLayerRegistry
    val repository: Repository
    val scope: CoroutineScope
    val widgetUpdater: WidgetUpdater

    @Provides
    @SingleIn(AppScope::class)
    fun provideCoroutineScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Provides
    @SingleIn(AppScope::class)
    fun provideDatabase(context: Context, scope: CoroutineScope): WorkoutDatabase =
        WorkoutDatabase.getInstance(context, scope)

    @Provides
    @SingleIn(AppScope::class)
    fun providePreferencesDataStore(context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(
            migrations = listOf(V1PrefsMigration(context), V2PrefsMigration(context)),
            produceFile = { context.preferencesDataStoreFile(PREFS_FILE) }
        )

    @DependencyGraph.Factory
    fun interface Factory {
        fun create(@Provides context: Context): AppGraph
    }
}

/** Creates the view models requested by the screens with `metroViewModel()`. */
@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class AppViewModelFactory(
    override val viewModelProviders: Map<KClass<out ViewModel>, () -> ViewModel>,
    override val assistedFactoryProviders: Map<KClass<out ViewModel>, () -> ViewModelAssistedFactory>,
    override val manualAssistedFactoryProviders:
        Map<KClass<out ManualViewModelAssistedFactory>, () -> ManualViewModelAssistedFactory>
) : MetroViewModelFactory()
