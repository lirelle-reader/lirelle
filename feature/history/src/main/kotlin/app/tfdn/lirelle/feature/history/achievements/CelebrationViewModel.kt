package app.tfdn.lirelle.feature.history.achievements

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tfdn.lirelle.core.library.AchievementsRepository
import app.tfdn.lirelle.core.library.model.AchievementCelebration
import app.tfdn.lirelle.core.network.ApiResult
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val CheckDebounceMs = 5_000L
private const val MaxDrainCount = 200

/** Active celebration modal state, including whether a bulk-skip action is offered. */
data class CelebrationPrompt(
    val celebration: AchievementCelebration,
    val showSkipAll: Boolean = false,
)

/**
 * Shell-level controller that claims pending BookOrbit achievement celebrations and chains through
 * queued unlocks when the user taps the primary button, while allowing single-dismiss or bulk skip.
 */
@HiltViewModel
class CelebrationViewModel @Inject constructor(
    private val repository: AchievementsRepository,
) : ViewModel() {

    private val _current = MutableStateFlow<CelebrationPrompt?>(null)
    val current: StateFlow<CelebrationPrompt?> = _current.asStateFlow()

    private var claimInFlight = false
    private var lastCheckEpochMs = 0L

    /**
     * Checks for a pending celebration when the current source supports achievements.
     *
     * @param force bypasses the short debounce window (used when returning from a reader or player).
     */
    fun checkCelebrations(force: Boolean = false) {
        if (!repository.supported || claimInFlight || _current.value != null) return
        val now = System.currentTimeMillis()
        if (!force && now - lastCheckEpochMs < CheckDebounceMs) return
        lastCheckEpochMs = now
        claimNext(chained = false)
    }

    /** Acknowledges the displayed celebration and claims the next queued one (offering bulk skip). */
    fun acknowledgeAndContinue() {
        val prompt = _current.value ?: return
        _current.value = null
        viewModelScope.launch {
            repository.acknowledgeCelebration(prompt.celebration.claimId)
            claimNext(chained = true)
        }
    }

    /** Acknowledges the displayed celebration without claiming another immediately. */
    fun acknowledgeAndStop() {
        val prompt = _current.value ?: return
        _current.value = null
        viewModelScope.launch {
            repository.acknowledgeCelebration(prompt.celebration.claimId)
        }
    }

    /** Acknowledges the displayed celebration and silently drains all remaining queued celebrations. */
    fun skipAllRemaining() {
        val prompt = _current.value ?: return
        _current.value = null
        if (!repository.supported || claimInFlight) return
        claimInFlight = true
        viewModelScope.launch {
            try {
                repository.acknowledgeCelebration(prompt.celebration.claimId)
                var drained = 0
                while (drained < MaxDrainCount) {
                    val next = (repository.claimCelebration() as? ApiResult.Success)?.value ?: break
                    repository.acknowledgeCelebration(next.claimId)
                    drained++
                }
            } finally {
                claimInFlight = false
            }
        }
    }

    private fun claimNext(chained: Boolean) {
        if (!repository.supported || claimInFlight) return
        claimInFlight = true
        viewModelScope.launch {
            try {
                val celebration = (repository.claimCelebration() as? ApiResult.Success)?.value
                if (celebration != null) {
                    _current.value = CelebrationPrompt(
                        celebration = celebration,
                        showSkipAll = chained,
                    )
                }
            } finally {
                claimInFlight = false
            }
        }
    }
}
