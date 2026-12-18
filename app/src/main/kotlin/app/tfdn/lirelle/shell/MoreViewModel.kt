package app.tfdn.lirelle.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tfdn.lirelle.core.library.AchievementsRepository
import app.tfdn.lirelle.core.library.NoOpAchievementsRepository
import app.tfdn.lirelle.core.library.NoOpNotebookRepository
import app.tfdn.lirelle.core.library.NotebookRepository
import app.tfdn.lirelle.core.library.SourceCapabilities
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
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

/** Summary shown on the Notebook row in the More screen. */
data class NotebookMoreState(
    val supported: Boolean = false,
    val entries: Int? = null,
    val books: Int? = null,
) {
    val summary: Pair<Int, Int>?
        get() = if (entries != null && books != null) entries to books else null
}

/** What More offers beside its fixed rows: reading history, notebook, and achievements when supported. */
@ViewModelKey(MoreViewModel::class)
@ContributesIntoMap(ViewModelScope::class)
class MoreViewModel @Inject constructor(
    capabilities: SourceCapabilities,
    private val achievementsRepository: AchievementsRepository = NoOpAchievementsRepository,
    private val notebookRepository: NotebookRepository = NoOpNotebookRepository,
) : ViewModel() {
    val history: Boolean = capabilities.history

    private val _achievements = MutableStateFlow(
        AchievementsMoreState(supported = achievementsRepository.supported),
    )
    val achievements: StateFlow<AchievementsMoreState> = _achievements.asStateFlow()

    private val _notebook = MutableStateFlow(
        NotebookMoreState(supported = false),
    )
    val notebook: StateFlow<NotebookMoreState> = _notebook.asStateFlow()

    private var notebookRefreshGen = 0L

    init {
        refreshAchievements()
        refreshNotebook()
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

    /** Refreshes the Notebook entry count shown on the More row (hidden silently when locked or 404). */
    fun refreshNotebook() {
        val gen = ++notebookRefreshGen
        if (!notebookRepository.supported) {
            _notebook.value = NotebookMoreState(supported = false)
            return
        }
        viewModelScope.launch {
            when (val result = notebookRepository.overview()) {
                is ApiResult.Success -> if (gen == notebookRefreshGen && notebookRepository.supported) {
                    _notebook.value = NotebookMoreState(
                        supported = true,
                        entries = result.value.total,
                        books = result.value.books,
                    )
                }
                is ApiResult.Failure -> if (gen == notebookRefreshGen && result.error == ApiError.NotFound) {
                    _notebook.value = NotebookMoreState(supported = false)
                }
            }
        }
    }
}
