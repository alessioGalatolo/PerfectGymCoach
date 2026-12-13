package agdesigns.elevatefitness.utils

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingCommand
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

// same grace period used for stateIn: survives configuration changes and quick tab switches
private const val STOP_COLLECTING_DELAY_MS = 5_000L

/**
 * Collects this flow only while someone observes [state] (with a short grace period).
 *
 * The view models of the bottom bar destinations are kept alive while another destination is shown,
 * so the screens that process the whole history should use this: otherwise they would do it again
 * in the background every time a set is recorded.
 */
suspend fun <T> Flow<T>.collectWhileObserved(
    state: MutableStateFlow<*>,
    collector: suspend (T) -> Unit
) {
    SharingStarted.WhileSubscribed(STOP_COLLECTING_DELAY_MS)
        .command(state.subscriptionCount)
        .distinctUntilChanged()
        .collectLatest { if (it == SharingCommand.START) collect { value -> collector(value) } }
}
