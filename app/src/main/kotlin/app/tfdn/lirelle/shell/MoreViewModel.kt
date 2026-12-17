package app.tfdn.lirelle.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tfdn.lirelle.core.library.AchievementsRepository
import app.tfdn.lirelle.core.library.NoOpAchievementsRepository
import app.tfdn.lirelle.core.library.SourceCapabilities
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Summary shown on the Achievements row in the More screen. */
data class AchievementsMoreState(
    val supported: Boolean = false,
    val earned: Int? = null,
    val total: Int? = null,
) {
    val progress: Pair<Int, Int>?
        get() = if (earned != null && total != null && total > 0) earned to total else null
}

/** What More offers beside its fixed rows: reading history and achievements when the profile's source supports them. */
@HiltViewModel
class MoreViewModel @Inject constructor(
    capabilities: SourceCapabilities,
    private val achievementsRepository: AchievementsRepository = NoOpAchievementsRepository,
) : ViewModel() {
    val history: Boolean = capabilities.history

    private val _achievements = MutableStateFlow(
        AchievementsMoreState(supported = achievementsRepository.supported),
    )
    val achievements: StateFlow<AchievementsMoreState> = _achievements.asStateFlow()

    init {
        refreshAchievements()
    }

    /** Refreshes the achievements progress counter shown on the More row. */
    fun refreshAchievements() {
        if (!achievementsRepository.supported) {
            _achievements.value = AchievementsMoreState(supported = false)
            return
        }
        viewModelScope.launch {
            when (val result = achievementsRepository.catalogue()) {
                is ApiResult.Success -> {
                    _achievements.value = AchievementsMoreState(
                        supported = true,
                        earned = result.value.totalEarned,
                        total = result.value.totalAvailable,
                    )
                }
                is ApiResult.Failure -> {
                    if (result.error == ApiError.NotFound) {
                        _achievements.value = AchievementsMoreState(supported = false)
                    }
                }
            }
        }
    }
}
