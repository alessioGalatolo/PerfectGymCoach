package agdesigns.elevatefitness.ui.screens.gym

import agdesigns.elevatefitness.data.GymLocator
import agdesigns.elevatefitness.data.PreferenceRepository
import agdesigns.elevatefitness.data.Repository
import agdesigns.elevatefitness.data.db.entity.Gym
import agdesigns.elevatefitness.shared.Equipment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelKey

/** Equipment with an increment, in the order they are shown. */
val GYM_EQUIPMENT = listOf(
    Equipment.BARBELL,
    Equipment.DUMBBELL,
    Equipment.MACHINE,
    Equipment.CABLES,
    Equipment.BODY_WEIGHT,
)

/** Increment as typed by the user, without a useless trailing ".0". */
fun Float.toIncrementText(): String =
    if (this % 1f == 0f) toInt().toString() else toString()

fun String.toValidIncrement(): Float? =
    replace(',', '.').toFloatOrNull()?.takeIf { it > 0f }

enum class EditGymMessage { LOCATION_UNAVAILABLE, LOCATION_UPDATED, LOCATION_PERMISSION_DENIED }

data class EditGymState(
    val isLoaded: Boolean = false,
    val gymId: Long = 0L,
    val name: String = "",
    // as typed, validated on save
    val increments: Map<Equipment, String> = emptyMap(),
    // the global increments, which new gyms start from
    val defaultIncrements: Map<Equipment, Float> = emptyMap(),
    val latitude: Double? = null,
    val longitude: Double? = null,
    val isLocating: Boolean = false,
    val imperialSystem: Boolean = false,
    val message: EditGymMessage? = null,
) {
    val isNew: Boolean get() = gymId == 0L
    val hasLocation: Boolean get() = latitude != null && longitude != null
    val isValid: Boolean
        get() = name.isNotBlank() && GYM_EQUIPMENT.all { increments[it]?.toValidIncrement() != null }
    val usesDefaultIncrements: Boolean
        get() = GYM_EQUIPMENT.all { increments[it]?.toValidIncrement() == defaultIncrements[it] }
}

sealed class EditGymEvent {
    data class Init(val gymId: Long, val name: String) : EditGymEvent()
    data class UpdateName(val name: String) : EditGymEvent()
    data class UpdateIncrement(val equipment: Equipment, val value: String) : EditGymEvent()
    data object ResetIncrements : EditGymEvent()
    // sent once location permission is granted
    data object SaveLocation : EditGymEvent()
    data object ClearLocation : EditGymEvent()
    data class SetLocation(val latitude: Double, val longitude: Double) : EditGymEvent()
    data object LocationPermissionDenied : EditGymEvent()
    data object MessageShown : EditGymEvent()
}

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class)
class EditGymViewModel(
    private val repository: Repository,
    private val preferences: PreferenceRepository,
    private val gymLocator: GymLocator,
) : ViewModel() {
    private val _state = MutableStateFlow(EditGymState())
    val state: StateFlow<EditGymState> = _state.asStateFlow()

    fun onEvent(event: EditGymEvent) {
        when (event) {
            is EditGymEvent.Init -> {
                if (state.value.isLoaded) return
                viewModelScope.launch {
                    val defaults = mapOf(
                        Equipment.BARBELL to preferences.getBarbellIncrement().first(),
                        Equipment.DUMBBELL to preferences.getDumbbellIncrement().first(),
                        Equipment.MACHINE to preferences.getMachineIncrement().first(),
                        Equipment.CABLES to preferences.getCableIncrement().first(),
                        Equipment.BODY_WEIGHT to preferences.getBodyweightIncrement().first(),
                    )
                    val imperialSystem = preferences.getImperialSystem().first()
                    val gym = if (event.gymId != 0L) repository.getGym(event.gymId).first() else null
                    _state.update {
                        it.copy(
                            isLoaded = true,
                            gymId = gym?.gymId ?: 0L,
                            name = gym?.name ?: event.name.trim(),
                            increments = GYM_EQUIPMENT.associateWith { equipment ->
                                (gym?.incrementFor(equipment) ?: defaults.getValue(equipment))
                                    .toIncrementText()
                            },
                            defaultIncrements = defaults,
                            latitude = gym?.latitude,
                            longitude = gym?.longitude,
                            imperialSystem = imperialSystem,
                        )
                    }
                }
            }
            is EditGymEvent.UpdateName -> _state.update { it.copy(name = event.name) }
            is EditGymEvent.UpdateIncrement -> _state.update {
                it.copy(increments = it.increments + (event.equipment to event.value))
            }
            is EditGymEvent.ResetIncrements -> _state.update {
                it.copy(increments = it.defaultIncrements.mapValues { (_, v) -> v.toIncrementText() })
            }
            is EditGymEvent.SaveLocation -> {
                _state.update { it.copy(isLocating = true) }
                viewModelScope.launch {
                    val location = gymLocator.getCurrentLocation()
                    _state.update {
                        if (location == null)
                            it.copy(isLocating = false, message = EditGymMessage.LOCATION_UNAVAILABLE)
                        else
                            it.copy(
                                isLocating = false,
                                latitude = location.latitude,
                                longitude = location.longitude,
                                message = EditGymMessage.LOCATION_UPDATED
                            )
                    }
                }
            }
            is EditGymEvent.ClearLocation -> _state.update { it.copy(latitude = null, longitude = null) }
            is EditGymEvent.SetLocation -> _state.update {
                it.copy(latitude = event.latitude, longitude = event.longitude)
            }
            is EditGymEvent.LocationPermissionDenied -> _state.update {
                it.copy(message = EditGymMessage.LOCATION_PERMISSION_DENIED)
            }
            is EditGymEvent.MessageShown -> _state.update { it.copy(message = null) }
        }
    }

    /** Saves the gym, then calls [onSaved] with its id. Does nothing if some field is invalid. */
    fun save(onSaved: (Long) -> Unit) {
        val s = state.value
        if (!s.isValid) return
        fun increment(equipment: Equipment) = s.increments.getValue(equipment).toValidIncrement()!!
        val gym = Gym(
            gymId = s.gymId,
            name = s.name.trim(),
            latitude = s.latitude,
            longitude = s.longitude,
            incrementBodyweight = increment(Equipment.BODY_WEIGHT),
            incrementBarbell = increment(Equipment.BARBELL),
            incrementDumbbell = increment(Equipment.DUMBBELL),
            incrementMachine = increment(Equipment.MACHINE),
            incrementCable = increment(Equipment.CABLES),
        )
        viewModelScope.launch {
            val gymId = if (s.isNew) repository.addGym(gym) else gym.gymId.also { repository.updateGym(gym) }
            onSaved(gymId)
        }
    }

    fun delete(onDeleted: () -> Unit) {
        val gymId = state.value.gymId
        if (gymId == 0L) return
        viewModelScope.launch {
            repository.deleteGym(gymId)
            onDeleted()
        }
    }
}
