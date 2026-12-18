package app.tfdn.lirelle.feature.history.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tfdn.lirelle.core.history.ReadingStatsRepository
import app.tfdn.lirelle.core.library.AchievementsRepository
import app.tfdn.lirelle.core.library.NoOpAchievementsRepository
import app.tfdn.lirelle.core.library.model.AchievementCatalogue
import app.tfdn.lirelle.core.history.model.ActivityCalendar
import app.tfdn.lirelle.core.history.model.ActivityDayDetail
import app.tfdn.lirelle.core.history.model.ActivityOverview
import app.tfdn.lirelle.core.history.model.GenreTimeBreakdown
import app.tfdn.lirelle.core.history.model.YearReview
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlin.time.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val MinReviewYear = 2000

/** Top-level tab of the History screen when detailed statistics are supported. */
enum class HistoryTab { Log, Stats, YearReview }

/** Modal state when a user taps a calendar day to inspect its sessions. */
data class DayDetailModalState(
    val day: LocalDate,
    val loading: Boolean = true,
    val error: Boolean = false,
    val detail: ActivityDayDetail? = null,
)

/** UI state for the BookOrbit Statistics tab in the History screen. */
data class ReadingStatsUiState(
    val supported: Boolean = false,
    val activeTab: HistoryTab = HistoryTab.Log,
    val loading: Boolean = false,
    val loadError: Boolean = false,
    val overview: ActivityOverview? = null,
    val calendar: ActivityCalendar? = null,
    val calendarLoading: Boolean = false,
    val genres: GenreTimeBreakdown? = null,
    val genresError: Boolean = false,
    val dayModal: DayDetailModalState? = null,
    val reviewYear: Int = Clock.System.todayIn(TimeZone.currentSystemDefault()).year,
    val reviewAvailableYears: List<Int> = listOf(Clock.System.todayIn(TimeZone.currentSystemDefault()).year),
    val reviewLoading: Boolean = false,
    val reviewError: Boolean = false,
    val yearReview: YearReview? = null,
    val achievements: AchievementCatalogue? = null,
)

@Inject
@ViewModelKey(ReadingStatsViewModel::class)
@ContributesIntoMap(ViewModelScope::class)
class ReadingStatsViewModel(
    private val repository: ReadingStatsRepository,
    private val achievementsRepository: AchievementsRepository = NoOpAchievementsRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(ReadingStatsUiState())
    val state: StateFlow<ReadingStatsUiState> = _state.asStateFlow()

    private var statsLoaded = false
    private var reviewLoaded = false
    private var loadGeneration = 0L
    private var calendarGeneration = 0L
    private var dayGeneration = 0L
    private var reviewGeneration = 0L

    init {
        reprobeSupport()
    }

    /** Re-checks capability support when not yet confirmed (no-op once cached as locked or unlocked). */
    fun reprobeSupport() {
        if (_state.value.supported) return
        viewModelScope.launch {
            val supported = repository.supportsStats()
            if (supported) _state.update { it.copy(supported = true) }
        }
    }

    fun selectTab(tab: HistoryTab) {
        _state.update { it.copy(activeTab = tab) }
        if (tab == HistoryTab.Stats && !statsLoaded) {
            statsLoaded = true
            refresh()
        } else if (tab == HistoryTab.YearReview && !reviewLoaded) {
            reviewLoaded = true
            loadYearReview(_state.value.reviewYear)
        }
    }

    fun selectReviewYear(year: Int) {
        val currentYear = Clock.System.todayIn(TimeZone.currentSystemDefault()).year
        if (year !in MinReviewYear..currentYear) return
        if (_state.value.reviewYear == year && _state.value.yearReview?.year == year) return
        _state.update { it.copy(reviewYear = year) }
        loadYearReview(year)
    }

    fun retryYearReview() {
        loadYearReview(_state.value.reviewYear)
    }

    private fun loadYearReview(year: Int) {
        val myGen = ++reviewGeneration
        viewModelScope.launch {
            if (!repository.supportsStats()) {
                _state.update { ReadingStatsUiState(supported = false) }
                return@launch
            }
            _state.update { cur ->
                cur.copy(
                    reviewLoading = true,
                    reviewError = false,
                    yearReview = cur.yearReview?.takeIf { it.year == year },
                )
            }
            val reviewDeferred = async { repository.yearReview(year) }
            val yearsDeferred = if (_state.value.overview == null) async { repository.activityCalendar(year) } else null
            val result = reviewDeferred.await()
            val extraYears = (yearsDeferred?.await() as? ApiResult.Success)?.value?.availableYears.orEmpty()
            if (myGen != reviewGeneration) return@launch
            if (!repository.supportsStats()) {
                _state.update { ReadingStatsUiState(supported = false) }
                return@launch
            }
            when (result) {
                is ApiResult.Success -> {
                    val review = result.value
                    _state.update { cur ->
                        val extra = extraYears + listOfNotNull(review.year, review.previousYear?.year)
                        val years = (cur.reviewAvailableYears + extra).distinct().sortedDescending()
                        cur.copy(
                            supported = true,
                            reviewYear = review.year,
                            reviewAvailableYears = years,
                            reviewLoading = false,
                            reviewError = false,
                            yearReview = review,
                        )
                    }
                }

                is ApiResult.Failure -> _state.update { cur ->
                    val years = (cur.reviewAvailableYears + extraYears).distinct().sortedDescending()
                    cur.copy(
                        reviewAvailableYears = years,
                        reviewLoading = false,
                        reviewError = true,
                        yearReview = null,
                    )
                }
            }
        }
    }

    fun refresh() {
        val myGen = ++loadGeneration
        viewModelScope.launch {
            if (!repository.supportsStats()) {
                _state.update { ReadingStatsUiState(supported = false) }
                return@launch
            }
            _state.update { it.copy(loading = true, loadError = false) }
            val overviewDeferred = async { repository.activityOverview() }
            val genresDeferred = async { repository.genreTime() }
            val achievementsDeferred = if (achievementsRepository.supported) {
                async { achievementsRepository.catalogue() }
            } else {
                null
            }
            val overviewResult = overviewDeferred.await()
            val genresResult = genresDeferred.await()
            val achievementsResult = achievementsDeferred?.await()
            if (myGen != loadGeneration) return@launch
            if (!repository.supportsStats()) {
                _state.update { ReadingStatsUiState(supported = false) }
                return@launch
            }
            if (overviewResult is ApiResult.Success) {
                val genres = (genresResult as? ApiResult.Success)?.value ?: _state.value.genres
                val genresFailed = genresResult is ApiResult.Failure && genres == null
                val achievements = when {
                    !achievementsRepository.supported -> null
                    achievementsResult is ApiResult.Success -> achievementsResult.value
                    achievementsResult is ApiResult.Failure && achievementsResult.error == ApiError.NotFound -> null
                    else -> _state.value.achievements
                }
                _state.update {
                    val years = buildSet {
                        addAll(it.reviewAvailableYears)
                        addAll(overviewResult.value.calendar.availableYears)
                    }.sortedDescending()
                    it.copy(
                        supported = true,
                        loading = false,
                        loadError = false,
                        overview = overviewResult.value,
                        calendar = overviewResult.value.calendar,
                        genres = genres,
                        genresError = genresFailed,
                        reviewAvailableYears = years,
                        achievements = achievements,
                    )
                }
            } else {
                _state.update { it.copy(loading = false, loadError = true) }
            }
        }
    }

    fun retryGenres() {
        viewModelScope.launch {
            when (val result = repository.genreTime()) {
                is ApiResult.Success -> _state.update { it.copy(genres = result.value, genresError = false) }
                is ApiResult.Failure -> {
                    if (!repository.supportsStats()) {
                        _state.update { ReadingStatsUiState(supported = false) }
                    } else {
                        _state.update { it.copy(genresError = it.genres == null) }
                    }
                }
            }
        }
    }

    fun selectCalendarYear(year: Int) {
        if (_state.value.calendar?.year == year) return
        val myGen = ++calendarGeneration
        _state.update { it.copy(calendarLoading = true) }
        viewModelScope.launch {
            when (val result = repository.activityCalendar(year)) {
                is ApiResult.Success -> if (myGen == calendarGeneration) {
                    _state.update { it.copy(calendar = result.value, calendarLoading = false) }
                }

                is ApiResult.Failure -> if (myGen == calendarGeneration) {
                    if (!repository.supportsStats()) {
                        _state.update { ReadingStatsUiState(supported = false) }
                    } else {
                        _state.update { it.copy(calendarLoading = false) }
                    }
                }
            }
        }
    }

    fun openDay(day: LocalDate) {
        val myGen = ++dayGeneration
        _state.update { it.copy(dayModal = DayDetailModalState(day = day, loading = true)) }
        viewModelScope.launch {
            when (val result = repository.activityDay(day)) {
                is ApiResult.Success -> if (myGen == dayGeneration) {
                    _state.update {
                        it.copy(dayModal = DayDetailModalState(day = day, loading = false, detail = result.value))
                    }
                }

                is ApiResult.Failure -> if (myGen == dayGeneration) {
                    if (!repository.supportsStats()) {
                        _state.update { ReadingStatsUiState(supported = false) }
                    } else {
                        _state.update {
                            it.copy(dayModal = DayDetailModalState(day = day, loading = false, error = true))
                        }
                    }
                }
            }
        }
    }

    fun closeDay() {
        dayGeneration++
        _state.update { it.copy(dayModal = null) }
    }
}
