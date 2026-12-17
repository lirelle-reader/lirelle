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

/**
 * Shell-level controller that claims pending BookOrbit achievement celebrations and chains through
 * any queued unlocks as the user acknowledges each modal.
 */
@HiltViewModel
class CelebrationViewModel @Inject constructor(
    private val repository: AchievementsRepository,
) : ViewModel() {

    private val _current = MutableStateFlow<AchievementCelebration?>(null)
    val current: StateFlow<AchievementCelebration?> = _current.asStateFlow()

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
        claimNext()
    }

    /** Acknowledges the currently displayed celebration and immediately checks for the next queued one. */
    fun acknowledgeCurrent() {
        val celebration = _current.value ?: return
        _current.value = null
        viewModelScope.launch {
            repository.acknowledgeCelebration(celebration.claimId)
            claimNext()
        }
    }

    private fun claimNext() {
        if (!repository.supported || claimInFlight) return
        claimInFlight = true
        viewModelScope.launch {
            try {
                val result = repository.claimCelebration()
                if (result is ApiResult.Success && result.value != null) {
                    _current.value = result.value
                }
            } finally {
                claimInFlight = false
            }
        }
    }
}
