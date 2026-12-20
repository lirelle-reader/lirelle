package app.tfdn.lirelle.feature.history.achievements

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tfdn.lirelle.core.library.AchievementsRepository
import app.tfdn.lirelle.core.library.model.AchievementCelebration
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlin.time.Clock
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
@Inject
@ViewModelKey(CelebrationViewModel::class)
@ContributesIntoMap(ViewModelScope::class)
class CelebrationViewModel(
    private val repository: AchievementsRepository,
) : ViewModel() {

    private val _current = MutableStateFlow<CelebrationPrompt?>(null)
    val current: StateFlow<CelebrationPrompt?> = _current.asStateFlow()

    private val pendingAckRetries = ArrayDeque<String>()
    private var operationInFlight = false
    private var lastCheckEpochMs = 0L

    /**
     * Checks for a pending celebration when the current source supports achievements.
     *
     * @param force bypasses the short debounce window (used when returning from a reader or player).
     */
    fun checkCelebrations(force: Boolean = false) {
        if (!repository.supported || operationInFlight || _current.value != null) return
        val now = Clock.System.now().toEpochMilliseconds()
        if (!force && now - lastCheckEpochMs < CheckDebounceMs) return
        lastCheckEpochMs = now
        operationInFlight = true
        viewModelScope.launch {
            try {
                flushPendingAcks()
                claimOne(chained = false)
            } finally {
                operationInFlight = false
            }
        }
    }

    /** Acknowledges the displayed celebration and claims the next queued one (offering bulk skip). */
    fun acknowledgeAndContinue() {
        val prompt = _current.value ?: return
        if (operationInFlight) return
        _current.value = null
        operationInFlight = true
        viewModelScope.launch {
            try {
                acknowledgeOrQueue(prompt.celebration.claimId)
                flushPendingAcks()
                claimOne(chained = true)
            } finally {
                operationInFlight = false
            }
        }
    }

    /** Acknowledges the displayed celebration without claiming another immediately. */
    fun acknowledgeAndStop() {
        val prompt = _current.value ?: return
        if (operationInFlight) return
        _current.value = null
        operationInFlight = true
        viewModelScope.launch {
            try {
                acknowledgeOrQueue(prompt.celebration.claimId)
            } finally {
                operationInFlight = false
            }
        }
    }

    /** Acknowledges the displayed celebration and silently drains all remaining queued celebrations. */
    fun skipAllRemaining() {
        val prompt = _current.value ?: return
        if (!repository.supported || operationInFlight) return
        _current.value = null
        operationInFlight = true
        viewModelScope.launch {
            try {
                acknowledgeOrQueue(prompt.celebration.claimId)
                flushPendingAcks()
                var drained = 0
                while (drained < MaxDrainCount) {
                    val next = (repository.claimCelebration() as? ApiResult.Success)?.value ?: break
                    acknowledgeOrQueue(next.claimId)
                    drained++
                }
            } finally {
                operationInFlight = false
            }
        }
    }

    private suspend fun claimOne(chained: Boolean) {
        if (!repository.supported) return
        val celebration = (repository.claimCelebration() as? ApiResult.Success)?.value
        if (celebration != null) {
            _current.value = CelebrationPrompt(
                celebration = celebration,
                showSkipAll = chained,
            )
        }
    }

    private suspend fun acknowledgeOrQueue(claimId: String) {
        val result = repository.acknowledgeCelebration(claimId)
        if (result is ApiResult.Failure && claimId !in pendingAckRetries) {
            pendingAckRetries.addLast(claimId)
        }
    }

    private suspend fun flushPendingAcks() {
        var remaining = pendingAckRetries.size
        while (remaining > 0) {
            remaining--
            val claimId = pendingAckRetries.removeFirst()
            if (repository.acknowledgeCelebration(claimId) is ApiResult.Failure) {
                pendingAckRetries.addLast(claimId)
                break
            }
        }
    }
}
