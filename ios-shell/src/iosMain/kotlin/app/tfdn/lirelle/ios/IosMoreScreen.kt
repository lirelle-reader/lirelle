package app.tfdn.lirelle.ios

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import app.tfdn.lirelle.core.designsystem.SingleLineLabel
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.ReadId
import app.tfdn.lirelle.core.library.AchievementsRepository
import app.tfdn.lirelle.core.library.NoOpAchievementsRepository
import app.tfdn.lirelle.core.library.NoOpNotebookRepository
import app.tfdn.lirelle.core.library.NotebookRepository
import app.tfdn.lirelle.core.library.SourceCapabilities
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import app.tfdn.lirelle.feature.account.ProfilesRoute
import app.tfdn.lirelle.feature.comics.ComicReaderScreen
import app.tfdn.lirelle.feature.comics.ComicReaderViewModel
import app.tfdn.lirelle.feature.comics.settings.ComicSettingsRoute
import app.tfdn.lirelle.feature.downloads.settings.DownloadsSettingsRoute
import app.tfdn.lirelle.feature.history.HistoryRoute
import app.tfdn.lirelle.feature.history.ReadDetailRoute
import app.tfdn.lirelle.feature.history.achievements.AchievementsRoute
import app.tfdn.lirelle.feature.history.notebook.NotebookRoute
import app.tfdn.lirelle.feature.login.ProviderPageRoute
import app.tfdn.lirelle.feature.login.ServerRoute
import app.tfdn.lirelle.feature.login.SignInOverProfile
import app.tfdn.lirelle.feature.login.SignInPurpose
import app.tfdn.lirelle.feature.login.SignInRoute
import app.tfdn.lirelle.feature.player.PlayerScreen
import app.tfdn.lirelle.feature.player.PlayerSettingsRoute
import app.tfdn.lirelle.feature.player.PlayerViewModel
import app.tfdn.lirelle.feature.reader.EndPanelSheet
import app.tfdn.lirelle.feature.reader.ReaderScreen
import app.tfdn.lirelle.feature.reader.ReaderSheets
import app.tfdn.lirelle.feature.reader.ReaderViewModel
import app.tfdn.lirelle.feature.reader.settings.ReadingSettingsRoute
import app.tfdn.lirelle.feature.settings.SettingsHost
import app.tfdn.lirelle.feature.settings.SettingsPage
import app.tfdn.lirelle.feature.settings.about.AboutHost
import app.tfdn.lirelle.feature.settings.appearance.AppearanceRoute
import app.tfdn.lirelle.feature.settings.appearance.AppearanceViewModel
import app.tfdn.lirelle.feature.settings.watch.WatchSettingsRoute
import app.tfdn.lirelle.core.watch.IosWatchConnectivityRegistry
import app.tfdn.lirelle.ios.resources.Res
import app.tfdn.lirelle.ios.resources.more_about
import app.tfdn.lirelle.ios.resources.more_about_description
import app.tfdn.lirelle.ios.resources.more_account
import app.tfdn.lirelle.ios.resources.more_account_description
import app.tfdn.lirelle.ios.resources.more_achievements
import app.tfdn.lirelle.ios.resources.more_achievements_description
import app.tfdn.lirelle.ios.resources.more_achievements_progress
import app.tfdn.lirelle.ios.resources.more_history
import app.tfdn.lirelle.ios.resources.more_history_description
import app.tfdn.lirelle.ios.resources.more_notebook
import app.tfdn.lirelle.ios.resources.more_notebook_books
import app.tfdn.lirelle.ios.resources.more_notebook_description
import app.tfdn.lirelle.ios.resources.more_notebook_entries
import app.tfdn.lirelle.ios.resources.more_notebook_progress
import app.tfdn.lirelle.ios.resources.more_settings
import app.tfdn.lirelle.ios.resources.more_settings_description
import app.tfdn.lirelle.ios.resources.reader_coming_soon_close
import app.tfdn.lirelle.ios.resources.reader_coming_soon_message
import app.tfdn.lirelle.ios.resources.reader_coming_soon_title
import app.tfdn.lirelle.ios.resources.tab_more
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import dev.zacsweers.metrox.viewmodel.metroViewModel
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private val MoreContentMaxWidth = 600.dp
private const val PercentFactor = 100f

/** Summary shown on the Achievements row in the iOS More screen. */
internal data class IosAchievementsMoreState(
    val supported: Boolean = false,
    val earned: Int? = null,
    val total: Int? = null,
) {
    val progress: Pair<Int, Int>?
        get() = if (earned != null && total != null && total > 0) earned to total else null
}

/** Summary shown on the Notebook row in the iOS More screen. */
internal data class IosNotebookMoreState(
    val supported: Boolean = false,
    val entries: Int? = null,
    val books: Int? = null,
) {
    val summary: Pair<Int, Int>?
        get() = if (entries != null && books != null) entries to books else null
}

/** What the iOS More tab offers beside fixed actions: reading history, notebook, and achievements when supported. */
@Inject
@ViewModelKey
@ContributesIntoMap(ViewModelScope::class)
internal class IosMoreViewModel(
    capabilities: SourceCapabilities,
    private val achievementsRepository: AchievementsRepository = NoOpAchievementsRepository,
    private val notebookRepository: NotebookRepository = NoOpNotebookRepository,
) : ViewModel() {
    val history: Boolean = capabilities.history

    private val _achievements = MutableStateFlow(
        IosAchievementsMoreState(supported = achievementsRepository.supported),
    )
    val achievements: StateFlow<IosAchievementsMoreState> = _achievements.asStateFlow()

    private val _notebook = MutableStateFlow(
        IosNotebookMoreState(supported = false),
    )
    val notebook: StateFlow<IosNotebookMoreState> = _notebook.asStateFlow()

    private var achievementsRefreshGen = 0L
    private var notebookRefreshGen = 0L

    init {
        refreshAchievements()
        refreshNotebook()
    }

    fun refreshAchievements() {
        val gen = ++achievementsRefreshGen
        if (!achievementsRepository.supported) {
            _achievements.value = IosAchievementsMoreState(supported = false)
            return
        }
        viewModelScope.launch {
            when (val result = achievementsRepository.catalogue()) {
                is ApiResult.Success -> if (gen == achievementsRefreshGen && achievementsRepository.supported) {
                    _achievements.value = IosAchievementsMoreState(
                        supported = true,
                        earned = result.value.totalEarned,
                        total = result.value.totalAvailable,
                    )
                }
                is ApiResult.Failure -> if (gen == achievementsRefreshGen && result.error == ApiError.NotFound) {
                    _achievements.value = IosAchievementsMoreState(supported = false)
                }
            }
        }
    }

    fun refreshNotebook() {
        val gen = ++notebookRefreshGen
        if (!notebookRepository.supported) {
            _notebook.value = IosNotebookMoreState(supported = false)
            return
        }
        viewModelScope.launch {
            when (val result = notebookRepository.overview()) {
                is ApiResult.Success -> if (gen == notebookRefreshGen && notebookRepository.supported) {
                    _notebook.value = IosNotebookMoreState(
                        supported = true,
                        entries = result.value.total,
                        books = result.value.books,
                    )
                }
                is ApiResult.Failure -> if (gen == notebookRefreshGen && result.error == ApiError.NotFound) {
                    _notebook.value = IosNotebookMoreState(supported = false)
                }
            }
        }
    }
}

/** iOS More tab mirroring Android's More screen: profiles, history, notebook, achievements, settings, and about. */
@Composable
internal fun IosMoreRoute(
    onOpenProfiles: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenNotebook: () -> Unit,
    onOpenAchievements: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: IosMoreViewModel = metroViewModel(),
) {
    val notebook by viewModel.notebook.collectAsStateWithLifecycle()
    val achievements by viewModel.achievements.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.refreshNotebook()
        viewModel.refreshAchievements()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshNotebook()
        viewModel.refreshAchievements()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = MoreContentMaxWidth)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = stringResource(Res.string.tab_more),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 24.dp)
                    .semantics { heading() },
            )
            MoreRow(
                icon = Icons.Outlined.AccountCircle,
                name = stringResource(Res.string.more_account),
                about = stringResource(Res.string.more_account_description),
                onClick = onOpenProfiles,
            )
            if (viewModel.history) {
                MoreRow(
                    icon = Icons.Outlined.History,
                    name = stringResource(Res.string.more_history),
                    about = stringResource(Res.string.more_history_description),
                    onClick = onOpenHistory,
                )
            }
            if (notebook.supported) {
                val summary = notebook.summary
                val supporting = if (summary != null) {
                    val entries = pluralStringResource(Res.plurals.more_notebook_entries, summary.first, summary.first)
                    val books = pluralStringResource(Res.plurals.more_notebook_books, summary.second, summary.second)
                    stringResource(Res.string.more_notebook_progress, entries, books)
                } else {
                    stringResource(Res.string.more_notebook_description)
                }
                MoreRow(
                    icon = Icons.Outlined.Bookmarks,
                    name = stringResource(Res.string.more_notebook),
                    about = supporting,
                    onClick = onOpenNotebook,
                )
            }
            if (achievements.supported) {
                val progress = achievements.progress
                val supporting = if (progress != null && progress.second > 0) {
                    val (earned, total) = progress
                    val percent = ((earned.toFloat() / total.toFloat()) * PercentFactor).roundToInt()
                    stringResource(Res.string.more_achievements_progress, earned, total, percent)
                } else {
                    stringResource(Res.string.more_achievements_description)
                }
                MoreRow(
                    icon = Icons.Outlined.EmojiEvents,
                    name = stringResource(Res.string.more_achievements),
                    about = supporting,
                    onClick = onOpenAchievements,
                )
            }
            MoreRow(
                icon = Icons.Outlined.Tune,
                name = stringResource(Res.string.more_settings),
                about = stringResource(Res.string.more_settings_description),
                onClick = onOpenSettings,
            )
            MoreRow(
                icon = Icons.Outlined.Info,
                name = stringResource(Res.string.more_about),
                about = stringResource(Res.string.more_about_description),
                onClick = onOpenAbout,
            )
        }
    }
}

@Composable
private fun MoreRow(icon: ImageVector, name: String, about: String, onClick: () -> Unit) {
    ListItem(
        leadingContent = { Icon(icon, contentDescription = null) },
        headlineContent = { Text(name) },
        supportingContent = { Text(about) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
internal fun HistoryDetailHost(
    route: IosDetailRoute.HistoryArea,
    onBack: () -> Unit,
    onOpenBook: (BookId) -> Unit,
    onOpenRead: (ReadId, BookId?) -> Unit,
    onOpenAchievements: () -> Unit,
) {
    when (route) {
        IosDetailRoute.HistoryArea.History -> HistoryRoute(
            onOpenRead = onOpenRead,
            onBack = onBack,
            onOpenAchievements = onOpenAchievements,
        )
        is IosDetailRoute.HistoryArea.ReadDetail -> {
            val readOwner = remember(route) { ScopedViewModelStoreOwner() }
            DisposableEffect(readOwner) {
                onDispose { readOwner.viewModelStore.clear() }
            }
            CompositionLocalProvider(LocalViewModelStoreOwner provides readOwner) {
                ReadDetailRoute(
                    readId = route.readId,
                    bookId = route.bookId,
                    onOpenBook = onOpenBook,
                    onBack = onBack,
                )
            }
        }
        IosDetailRoute.HistoryArea.Notebook -> NotebookRoute(
            onBack = onBack,
            onOpenBook = onOpenBook,
        )
        IosDetailRoute.HistoryArea.Achievements -> AchievementsRoute(
            onBack = onBack,
            onOpenBook = onOpenBook,
        )
    }
}

@Composable
internal fun MoreDetailHost(
    route: IosDetailRoute.MoreArea,
    appVersion: String,
    onBack: () -> Unit,
    onAddProfile: () -> Unit,
    onSignInAgain: (String) -> Unit,
) {
    when (route) {
        IosDetailRoute.MoreArea.Profiles -> ProfilesRoute(
            onBack = onBack,
            onAddProfile = onAddProfile,
            onSignInAgain = onSignInAgain,
        )
        IosDetailRoute.MoreArea.Settings -> {
            val appTheme by metroViewModel<AppearanceViewModel>().theme.collectAsStateWithLifecycle()
            val watchSession by IosWatchConnectivityRegistry.sessionState.collectAsStateWithLifecycle()
            val showWatch = watchSession.isSupported && watchSession.isPaired
            SettingsHost(
                appTheme = appTheme,
                showWatch = showWatch,
                page = { page, pageBack ->
                    when (page) {
                        SettingsPage.Appearance -> AppearanceRoute(pageBack)
                        SettingsPage.Reading -> ReadingSettingsRoute(pageBack)
                        SettingsPage.Comics -> ComicSettingsRoute(pageBack)
                        SettingsPage.Player -> PlayerSettingsRoute(pageBack)
                        SettingsPage.Downloads -> DownloadsSettingsRoute(pageBack)
                        SettingsPage.Watch -> WatchSettingsRoute(pageBack)
                    }
                },
                onBack = onBack,
            )
        }
        IosDetailRoute.MoreArea.About -> AboutHost(
            appVersion = appVersion,
            onBack = onBack,
        )
    }
}

@Composable
internal fun SignInOverProfileHost(
    purpose: SignInPurpose,
    onLeave: () -> Unit,
) {
    val flowOwner = remember(purpose) { ScopedViewModelStoreOwner() }
    val signInOwner = remember(purpose) { ScopedViewModelStoreOwner() }
    DisposableEffect(flowOwner, signInOwner) {
        onDispose {
            signInOwner.viewModelStore.clear()
            flowOwner.viewModelStore.clear()
        }
    }
    val cancelAndLeave: () -> Unit = {
        signInOwner.viewModelStore.clear()
        onLeave()
    }
    CompositionLocalProvider(LocalViewModelStoreOwner provides flowOwner) {
        SignInOverProfile(
            purpose = purpose,
            onLeave = cancelAndLeave,
        ) { again, onSignedIn ->
            var step by remember(purpose) {
                mutableStateOf(if (purpose is SignInPurpose.Again) 1 else 0)
            }
            var providerCloseSignal by remember(purpose) { mutableStateOf(0) }
            when (step) {
                0 -> ServerRoute(
                    onConnected = {
                        signInOwner.viewModelStore.clear()
                        step = 1
                    },
                    purpose = purpose,
                )
                1 -> CompositionLocalProvider(LocalViewModelStoreOwner provides signInOwner) {
                    SignInRoute(
                        onChangeServer = {
                            if (purpose is SignInPurpose.Again) {
                                cancelAndLeave()
                            } else {
                                signInOwner.viewModelStore.clear()
                                step = 0
                            }
                        },
                        purpose = purpose,
                        again = again,
                        onSignedIn = onSignedIn,
                        onProviderPage = {
                            providerCloseSignal = 0
                            step = 2
                        },
                    )
                }
                else -> ProviderPageRoute(
                    signInStep = signInOwner,
                    onClose = { step = 1 },
                    purpose = purpose,
                    closeSignal = providerCloseSignal,
                )
            }
        }
    }
}

@Composable
internal fun ReaderDetailHost(
    route: IosDetailRoute.Reader,
    onBack: () -> Unit,
    onOpenBook: (BookId) -> Unit,
) {
    val readerOwner = remember(route) { ScopedViewModelStoreOwner() }
    DisposableEffect(readerOwner) {
        onDispose { readerOwner.viewModelStore.clear() }
    }
    CompositionLocalProvider(LocalViewModelStoreOwner provides readerOwner) {
        ReaderScreen(
            viewModel = assistedMetroViewModel<ReaderViewModel, ReaderViewModel.Factory>(
                key = "reader-${route.bookId}-${route.fromStart}-${route.narrate}-${route.fileId}",
            ) { create(route.bookId.value, route.fromStart, narrate = route.narrate, fileId = route.fileId?.value) },
            onLeave = onBack,
            onOpenBook = { bookId ->
                onBack()
                onOpenBook(bookId)
            },
            sheets = { state, actions -> ReaderSheets(state, actions) },
            endPanel = { state, actions ->
                state.endPanel?.let { EndPanelSheet(it, state.title, state.colours, actions) }
            },
        )
    }
}

@Composable
internal fun ComicsDetailHost(
    route: IosDetailRoute.Comics,
    onBack: () -> Unit,
    onOpenNext: (BookId) -> Unit,
) {
    val comicsOwner = remember(route) { ScopedViewModelStoreOwner() }
    DisposableEffect(comicsOwner) {
        onDispose { comicsOwner.viewModelStore.clear() }
    }
    CompositionLocalProvider(LocalViewModelStoreOwner provides comicsOwner) {
        ComicReaderScreen(
            viewModel = assistedMetroViewModel<ComicReaderViewModel, ComicReaderViewModel.Factory>(
                key = "comics-${route.bookId}-${route.fromStart}-${route.fileId}",
            ) { create(route.bookId.value, route.fromStart, fileId = route.fileId?.value) },
            onLeave = onBack,
            onOpenNext = onOpenNext,
        )
    }
}

@Composable
internal fun PlayerDetailHost(
    onBack: () -> Unit,
    onOpenBook: (BookId) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val playerOwner = remember { ScopedViewModelStoreOwner() }
    DisposableEffect(playerOwner) {
        onDispose { playerOwner.viewModelStore.clear() }
    }
    CompositionLocalProvider(LocalViewModelStoreOwner provides playerOwner) {
        PlayerScreen(
            viewModel = metroViewModel<PlayerViewModel>(),
            onMinimise = onBack,
            onOpenBook = { bookId ->
                onBack()
                onOpenBook(bookId)
            },
            onOpenSettings = onOpenSettings,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderComingSoonSheet(onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(Res.string.reader_coming_soon_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(Res.string.reader_coming_soon_message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.End),
            ) {
                SingleLineLabel(stringResource(Res.string.reader_coming_soon_close))
            }
        }
    }
}
