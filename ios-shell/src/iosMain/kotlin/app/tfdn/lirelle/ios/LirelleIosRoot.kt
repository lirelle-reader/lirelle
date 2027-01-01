package app.tfdn.lirelle.ios

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalLibrary
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocalLibrary
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailDefaults
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import app.tfdn.lirelle.core.designsystem.LirelleTheme
import app.tfdn.lirelle.core.designsystem.LocalWindowWidthClass
import app.tfdn.lirelle.core.designsystem.SingleLineLabel
import app.tfdn.lirelle.core.designsystem.WindowWidthClass
import app.tfdn.lirelle.core.designsystem.currentWindowWidthClass
import app.tfdn.lirelle.core.downloads.di.DownloadsProfileEntry
import app.tfdn.lirelle.core.ids.AuthorId
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.ids.ReadId
import app.tfdn.lirelle.core.ids.SeriesId
import app.tfdn.lirelle.core.library.model.BookListSource
import app.tfdn.lirelle.core.library.model.HomeRowKind
import app.tfdn.lirelle.core.library.model.Shelf
import app.tfdn.lirelle.core.library.model.ShelfKind
import app.tfdn.lirelle.core.library.offline.DownloadMark
import app.tfdn.lirelle.core.session.SessionState
import app.tfdn.lirelle.core.ui.LocalDownloadMarks
import app.tfdn.lirelle.core.ui.LocalLirelleImageLoader
import app.tfdn.lirelle.feature.account.switcher.ProfileSwitcher
import app.tfdn.lirelle.feature.account.switcher.ProfilesHost
import app.tfdn.lirelle.feature.book.BookScreen
import app.tfdn.lirelle.feature.downloads.DownloadsRoute
import app.tfdn.lirelle.feature.home.HomeRoute
import app.tfdn.lirelle.feature.home.HomeRowScreen
import app.tfdn.lirelle.feature.library.LibraryRoute
import app.tfdn.lirelle.feature.library.authors.AuthorScreen
import app.tfdn.lirelle.feature.library.books.BookListDetailScreen
import app.tfdn.lirelle.feature.library.books.BookListScope
import app.tfdn.lirelle.feature.library.series.SeriesScreen
import app.tfdn.lirelle.feature.library.shelves.ShelfScreen
import app.tfdn.lirelle.feature.login.ProviderPageRoute
import app.tfdn.lirelle.feature.login.ServerRoute
import app.tfdn.lirelle.feature.login.SignInPurpose
import app.tfdn.lirelle.feature.login.SignInRoute
import app.tfdn.lirelle.feature.player.MiniPlayer
import app.tfdn.lirelle.feature.player.MiniPlayerViewModel
import app.tfdn.lirelle.feature.player.PlayerSettingsRoute
import app.tfdn.lirelle.feature.player.controller.PlayerController
import app.tfdn.lirelle.feature.player.di.SharedPlayerProfileEntry
import app.tfdn.lirelle.feature.search.AuthorResultsScreen
import app.tfdn.lirelle.feature.search.SearchActions
import app.tfdn.lirelle.feature.search.SearchRoute
import app.tfdn.lirelle.feature.search.SeriesResultsScreen
import app.tfdn.lirelle.feature.search.resources.Res as SearchRes
import app.tfdn.lirelle.feature.search.resources.search_books_title
import app.tfdn.lirelle.feature.settings.IosSettingsBackDispatcher
import app.tfdn.lirelle.feature.settings.LocalIosSettingsBackDispatcher
import app.tfdn.lirelle.feature.settings.appearance.AppTheme
import app.tfdn.lirelle.ios.di.IosAppProfileEntry
import app.tfdn.lirelle.ios.resources.Res
import app.tfdn.lirelle.ios.resources.tab_downloads
import app.tfdn.lirelle.ios.resources.tab_home
import app.tfdn.lirelle.ios.resources.tab_library
import app.tfdn.lirelle.ios.resources.tab_more
import app.tfdn.lirelle.ios.resources.tab_search
import dev.zacsweers.metrox.viewmodel.LocalMetroViewModelFactory
import dev.zacsweers.metrox.viewmodel.metroViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private val RailMenuGap = 24.dp

private enum class SignedOutStep {
    Server,
    SignIn,
    ProviderPage,
}

private enum class IosTab(
    val labelRes: StringResource,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    Home(Res.string.tab_home, Icons.Filled.Home, Icons.Outlined.Home),
    Library(Res.string.tab_library, Icons.Filled.LocalLibrary, Icons.Outlined.LocalLibrary),
    Search(Res.string.tab_search, Icons.Filled.Search, Icons.Outlined.Search),
    Downloads(Res.string.tab_downloads, Icons.Filled.Download, Icons.Outlined.Download),
    More(Res.string.tab_more, Icons.Filled.MoreHoriz, Icons.Outlined.MoreHoriz),
}

internal sealed interface IosDetailRoute {
    data class HomeRow(val kind: HomeRowKind) : IosDetailRoute
    data class Series(val seriesId: SeriesId) : IosDetailRoute
    data class Author(val authorId: AuthorId) : IosDetailRoute
    data class Shelf(val source: BookListSource, val name: String) : IosDetailRoute
    data class BookList(val title: String, val scope: BookListScope) : IosDetailRoute
    data class SearchBooks(val text: String) : IosDetailRoute
    data class SearchSeries(val text: String) : IosDetailRoute
    data class SearchAuthors(val text: String) : IosDetailRoute
    data class Book(val bookId: BookId) : IosDetailRoute
    data class Reader(
        val bookId: BookId,
        val fromStart: Boolean = false,
        val narrate: Boolean = false,
        val fileId: FileId? = null,
    ) : IosDetailRoute
    data class Comics(val bookId: BookId, val fromStart: Boolean = false, val fileId: FileId? = null) : IosDetailRoute
    data class Player(val bookId: BookId? = null, val fromStart: Boolean = false) : IosDetailRoute
    data object PlayerSettings : IosDetailRoute
    sealed interface HistoryArea : IosDetailRoute {
        data object History : HistoryArea
        data class ReadDetail(val readId: ReadId, val bookId: BookId?) : HistoryArea
        data object Notebook : HistoryArea
        data object Achievements : HistoryArea
    }
    sealed interface MoreArea : IosDetailRoute {
        data object Profiles : MoreArea
        data object Settings : MoreArea
        data object About : MoreArea
    }
}

internal class ScopedViewModelStoreOwner : ViewModelStoreOwner {
    override val viewModelStore: ViewModelStore = ViewModelStore()
}

private val IosDetailRoute?.allowsSwipeBack: Boolean
    get() = this != null && this !is IosDetailRoute.Reader && this !is IosDetailRoute.Comics

private val IosDetailRoute?.isFullScreen: Boolean
    get() = this is IosDetailRoute.Reader || this is IosDetailRoute.Comics || this is IosDetailRoute.Player

private fun replaceTopDetail(stack: MutableList<IosDetailRoute>, route: IosDetailRoute) {
    if (stack.isNotEmpty()) stack[stack.lastIndex] = route else stack.add(route)
}

@Composable
internal fun LirelleIosRoot(holder: IosAppHolder) {
    val graph = remember { holder.graph }
    val viewModelFactory = remember { holder.viewModelFactory }
    val widthClass = currentWindowWidthClass()
    val shown by graph.openProfiles.shown.collectAsStateWithLifecycle()
    val currentProfile by graph.openProfiles.current.collectAsStateWithLifecycle()
    val appTheme by graph.appearanceStore.theme.collectAsStateWithLifecycle(initialValue = AppTheme.System)
    val imageLoader = remember(currentProfile) {
        (currentProfile?.component as? IosAppProfileEntry)?.coverImageLoader()
    }
    val downloadMarks = remember(currentProfile) {
        (currentProfile?.component as? DownloadsProfileEntry)?.downloadMarks()
    }
    val playerController = remember(currentProfile) {
        (currentProfile?.component as? SharedPlayerProfileEntry)?.playerController()
    }
    val marksFlow = remember(downloadMarks) { MutableStateFlow<Map<BookId, DownloadMark>>(emptyMap()) }

    LaunchedEffect(downloadMarks) {
        downloadMarks?.marks?.collect { marksFlow.value = it }
    }

    LaunchedEffect(appTheme) {
        graph.nightMode.apply(appTheme)
    }

    val darkTheme = when (appTheme) {
        AppTheme.System -> isSystemInDarkTheme()
        AppTheme.Light -> false
        AppTheme.Dark -> true
    }

    LirelleTheme(darkTheme = darkTheme) {
        CompositionLocalProvider(
            LocalMetroViewModelFactory provides viewModelFactory,
            LocalWindowWidthClass provides widthClass,
            LocalLirelleImageLoader provides imageLoader,
            LocalDownloadMarks provides marksFlow.takeIf { downloadMarks != null },
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
            ) {
                when (shown.state) {
                    SessionState.Loading -> LoadingShell()
                    is SessionState.SignedOut -> SignedOutFlow()
                    is SessionState.SignedIn -> {
                        val profileId = shown.profileId
                        if (profileId != null) {
                            key(profileId) {
                                SignedInFlow(
                                    profileId = profileId,
                                    appVersion = graph.appVersion,
                                    playerController = playerController,
                                    holder = holder,
                                )
                            }
                        } else {
                            LoadingShell()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LoadingShell() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator()
    }
}

@Composable
private fun SignedOutFlow() {
    var step by remember { mutableStateOf(SignedOutStep.Server) }
    var providerCloseSignal by remember { mutableStateOf(0) }
    val signInOwner = remember { ScopedViewModelStoreOwner() }
    DisposableEffect(signInOwner) {
        onDispose { signInOwner.viewModelStore.clear() }
    }

    SwipeBackContainer(
        enabled = step != SignedOutStep.Server,
        onBack = {
            when (step) {
                SignedOutStep.Server -> Unit
                SignedOutStep.SignIn -> {
                    signInOwner.viewModelStore.clear()
                    step = SignedOutStep.Server
                }
                SignedOutStep.ProviderPage -> providerCloseSignal++
            }
        },
    ) {
        when (step) {
            SignedOutStep.Server -> {
                ServerRoute(
                    onConnected = {
                        signInOwner.viewModelStore.clear()
                        step = SignedOutStep.SignIn
                    },
                )
            }
            SignedOutStep.SignIn -> {
                CompositionLocalProvider(LocalViewModelStoreOwner provides signInOwner) {
                    SignInRoute(
                        onChangeServer = {
                            signInOwner.viewModelStore.clear()
                            step = SignedOutStep.Server
                        },
                        onProviderPage = {
                            providerCloseSignal = 0
                            step = SignedOutStep.ProviderPage
                        },
                    )
                }
            }
            SignedOutStep.ProviderPage -> {
                ProviderPageRoute(
                    signInStep = signInOwner,
                    onClose = { step = SignedOutStep.SignIn },
                    closeSignal = providerCloseSignal,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SignedInFlow(
    profileId: String,
    appVersion: String,
    playerController: PlayerController?,
    holder: IosAppHolder,
) {
    val profileOwner = remember { ScopedViewModelStoreOwner() }
    val settingsBackDispatcher = remember { IosSettingsBackDispatcher() }
    val snackbars = remember { SnackbarHostState() }
    DisposableEffect(profileOwner) {
        onDispose { profileOwner.viewModelStore.clear() }
    }

    val widthClass = LocalWindowWidthClass.current

    var selectedTab by remember { mutableStateOf(IosTab.Home) }
    val tabStateHolder = rememberSaveableStateHolder()
    val detailStack = remember { mutableStateListOf<IosDetailRoute>() }
    var signInPurpose by remember { mutableStateOf<SignInPurpose?>(null) }

    val onAddProfile: () -> Unit = { signInPurpose = SignInPurpose.Add }
    val onSignInAgain: (String) -> Unit = { targetId -> signInPurpose = SignInPurpose.Again(targetId) }
    val onOpenProfiles: () -> Unit = { detailStack.add(IosDetailRoute.MoreArea.Profiles) }
    val onOpenBook: (BookId) -> Unit = { bookId -> detailStack.add(IosDetailRoute.Book(bookId)) }
    val onOpenReader: (BookId, Boolean, FileId?) -> Unit = { bookId, fromStart, fileId ->
        detailStack.add(IosDetailRoute.Reader(bookId, fromStart, fileId = fileId))
    }
    val onNarrate: (BookId) -> Unit = { bookId ->
        detailStack.add(IosDetailRoute.Reader(bookId, fromStart = false, narrate = true))
    }
    val onOpenComics: (BookId, Boolean, FileId?) -> Unit = { bookId, fromStart, fileId ->
        detailStack.add(IosDetailRoute.Comics(bookId, fromStart, fileId = fileId))
    }
    val onReplaceComics: (BookId) -> Unit = { nextId ->
        replaceTopDetail(detailStack, IosDetailRoute.Comics(nextId, fromStart = false))
    }
    val onListen: (BookId, Boolean) -> Unit = { bookId, fromStart ->
        playerController?.load(bookId, fromStart = fromStart, play = true)
        detailStack.add(IosDetailRoute.Player(bookId, fromStart))
    }
    val onOpenPlayer: () -> Unit = { detailStack.add(IosDetailRoute.Player()) }
    val onOpenPlayerSettings: () -> Unit = { detailStack.add(IosDetailRoute.PlayerSettings) }
    val onOpenDownloads: () -> Unit = {
        detailStack.clear()
        selectedTab = IosTab.Downloads
    }

    LaunchedEffect(profileId, holder, signInPurpose) {
        if (signInPurpose != null) return@LaunchedEffect
        holder.pendingOpenDownloads.collect { targetProfileId ->
            if (targetProfileId != null) {
                holder.consumeOpenDownloads(targetProfileId)
                if (targetProfileId.isEmpty() || targetProfileId == profileId) {
                    onOpenDownloads()
                }
            }
        }
    }

    CompositionLocalProvider(
        LocalViewModelStoreOwner provides profileOwner,
        LocalIosSettingsBackDispatcher provides settingsBackDispatcher,
    ) {
        val activeSignIn = signInPurpose
        if (activeSignIn != null) {
            SignInOverProfileHost(
                purpose = activeSignIn,
                onLeave = { signInPurpose = null },
            )
            return@CompositionLocalProvider
        }

        val currentDetail = detailStack.lastOrNull()
        val showChrome = currentDetail == null

        val content: @Composable (Modifier) -> Unit = { contentModifier ->
            SwipeBackContainer(
                enabled = currentDetail.allowsSwipeBack,
                onBack = {
                    if (!settingsBackDispatcher.dispatch()) {
                        detailStack.removeLastOrNull()
                    }
                },
                modifier = contentModifier,
            ) {
                if (currentDetail != null) {
                    DetailScreenHost(
                        route = currentDetail,
                        appVersion = appVersion,
                        onBack = { detailStack.removeLastOrNull() },
                        onOpenBook = onOpenBook,
                        onOpenAuthor = { detailStack.add(IosDetailRoute.Author(it)) },
                        onOpenGenre = { genre ->
                            detailStack.add(IosDetailRoute.BookList(genre, BookListScope.genre(genre)))
                        },
                        onOpenSeries = { detailStack.add(IosDetailRoute.Series(it)) },
                        onOpenDownloads = onOpenDownloads,
                        onOpenReader = onOpenReader,
                        onNarrate = onNarrate,
                        onOpenComics = onOpenComics,
                        onReplaceComics = onReplaceComics,
                        onListen = onListen,
                        onOpenPlayerSettings = onOpenPlayerSettings,
                        onOpenRead = { readId, bookId ->
                            detailStack.add(IosDetailRoute.HistoryArea.ReadDetail(readId, bookId))
                        },
                        onOpenAchievements = { detailStack.add(IosDetailRoute.HistoryArea.Achievements) },
                        onAddProfile = onAddProfile,
                        onSignInAgain = onSignInAgain,
                    )
                } else {
                    tabStateHolder.SaveableStateProvider(selectedTab) {
                        TabContentHost(
                            tab = selectedTab,
                            profileId = profileId,
                            onOpenBook = onOpenBook,
                            onRead = { bookId -> onOpenReader(bookId, false, null) },
                            onNarrate = onNarrate,
                            onReadComic = { bookId -> onOpenComics(bookId, false, null) },
                            onListen = { bookId -> onListen(bookId, false) },
                            onSeeAll = { detailStack.add(IosDetailRoute.HomeRow(it)) },
                            onOpenSeries = { detailStack.add(IosDetailRoute.Series(it)) },
                            onOpenAuthor = { detailStack.add(IosDetailRoute.Author(it)) },
                            onOpenGenre = { genre ->
                                detailStack.add(IosDetailRoute.BookList(genre, BookListScope.genre(genre)))
                            },
                            onOpenShelf = { shelf ->
                                val source = if (shelf.kind == ShelfKind.SmartList) {
                                    BookListSource.SmartList(shelf.id)
                                } else {
                                    BookListSource.Collection(shelf.id)
                                }
                                detailStack.add(IosDetailRoute.Shelf(source, shelf.name))
                            },
                            onSeeAllSearchBooks = { detailStack.add(IosDetailRoute.SearchBooks(it)) },
                            onSeeAllSearchSeries = { detailStack.add(IosDetailRoute.SearchSeries(it)) },
                            onSeeAllSearchAuthors = { detailStack.add(IosDetailRoute.SearchAuthors(it)) },
                            onOpenProfiles = onOpenProfiles,
                            onOpenHistory = { detailStack.add(IosDetailRoute.HistoryArea.History) },
                            onOpenNotebook = { detailStack.add(IosDetailRoute.HistoryArea.Notebook) },
                            onOpenAchievements = { detailStack.add(IosDetailRoute.HistoryArea.Achievements) },
                            onOpenSettings = { detailStack.add(IosDetailRoute.MoreArea.Settings) },
                            onOpenAbout = { detailStack.add(IosDetailRoute.MoreArea.About) },
                            onAddProfile = onAddProfile,
                            onSignInAgain = onSignInAgain,
                            onOpenDownloads = onOpenDownloads,
                            onBrowseLibrary = { selectedTab = IosTab.Library },
                        )
                    }
                }
            }
        }

        if (currentDetail.isFullScreen) {
            content(Modifier.fillMaxSize())
        } else if (widthClass == WindowWidthClass.Compact) {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbars) },
                bottomBar = {
                    if (showChrome) {
                        Column {
                            MiniPlayer(
                                viewModel = metroViewModel<MiniPlayerViewModel>(),
                                onOpenPlayer = onOpenPlayer,
                                onOpenReader = { bookId, fileId -> onOpenReader(bookId, false, fileId) },
                                snackbars = snackbars,
                            )
                            IosNavigationBar(
                                selected = selectedTab,
                                onSelect = { selectedTab = it },
                            )
                        }
                    }
                },
            ) { innerPadding ->
                content(
                    Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .consumeWindowInsets(innerPadding),
                )
            }
        } else {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbars) },
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .consumeWindowInsets(innerPadding),
                ) {
                    if (showChrome) {
                        IosNavigationRail(
                            selected = selectedTab,
                            onSelect = { selectedTab = it },
                            onAddProfile = onAddProfile,
                            onManageProfiles = onOpenProfiles,
                        )
                    }
                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        content(Modifier.weight(1f).fillMaxWidth())
                        if (showChrome) {
                            MiniPlayer(
                                viewModel = metroViewModel<MiniPlayerViewModel>(),
                                onOpenPlayer = onOpenPlayer,
                                onOpenReader = { bookId, fileId -> onOpenReader(bookId, false, fileId) },
                                snackbars = snackbars,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabContentHost(
    tab: IosTab,
    profileId: String,
    onOpenBook: (BookId) -> Unit,
    onRead: (BookId) -> Unit,
    onNarrate: (BookId) -> Unit,
    onReadComic: (BookId) -> Unit,
    onListen: (BookId) -> Unit,
    onSeeAll: (HomeRowKind) -> Unit,
    onOpenSeries: (SeriesId) -> Unit,
    onOpenAuthor: (AuthorId) -> Unit,
    onOpenGenre: (String) -> Unit,
    onOpenShelf: (Shelf) -> Unit,
    onSeeAllSearchBooks: (String) -> Unit,
    onSeeAllSearchSeries: (String) -> Unit,
    onSeeAllSearchAuthors: (String) -> Unit,
    onOpenProfiles: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenNotebook: () -> Unit,
    onOpenAchievements: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit,
    onAddProfile: () -> Unit,
    onSignInAgain: (String) -> Unit,
    onOpenDownloads: () -> Unit,
    onBrowseLibrary: () -> Unit,
) {
    val compact = LocalWindowWidthClass.current == WindowWidthClass.Compact
    val profileButtonAction: @Composable () -> Unit = {
        if (compact) {
            ProfileSwitcher(
                host = ProfilesHost.Sheet,
                onAddProfile = onAddProfile,
                onManageProfiles = onOpenProfiles,
            )
        }
    }
    when (tab) {
        IosTab.Home -> HomeRoute(
            onOpenBook = onOpenBook,
            onRead = onRead,
            onListen = onListen,
            onNarrate = onNarrate,
            onReadComic = onReadComic,
            onSeeAll = onSeeAll,
            onSignInAgain = { onSignInAgain(profileId) },
            onOpenDownloads = onOpenDownloads,
            titleAction = profileButtonAction,
        )
        IosTab.Library -> LibraryRoute(
            onOpenBook = onOpenBook,
            onOpenSeries = onOpenSeries,
            onOpenAuthor = onOpenAuthor,
            onOpenShelf = onOpenShelf,
            titleAction = profileButtonAction,
        )
        IosTab.Search -> SearchRoute(
            actions = SearchActions(
                onOpenBook = onOpenBook,
                onOpenSeries = onOpenSeries,
                onOpenAuthor = onOpenAuthor,
                onOpenGenre = onOpenGenre,
                onSeeAllBooks = onSeeAllSearchBooks,
                onSeeAllSeries = onSeeAllSearchSeries,
                onSeeAllAuthors = onSeeAllSearchAuthors,
            ),
        )
        IosTab.Downloads -> DownloadsRoute(
            onOpenBook = onOpenBook,
            onBrowseLibrary = onBrowseLibrary,
        )
        IosTab.More -> IosMoreRoute(
            onOpenProfiles = onOpenProfiles,
            onOpenHistory = onOpenHistory,
            onOpenNotebook = onOpenNotebook,
            onOpenAchievements = onOpenAchievements,
            onOpenSettings = onOpenSettings,
            onOpenAbout = onOpenAbout,
        )
    }
}

@Composable
private fun DetailScreenHost(
    route: IosDetailRoute,
    appVersion: String,
    onBack: () -> Unit,
    onOpenBook: (BookId) -> Unit,
    onOpenAuthor: (AuthorId) -> Unit,
    onOpenGenre: (String) -> Unit,
    onOpenSeries: (SeriesId) -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenReader: (BookId, Boolean, FileId?) -> Unit,
    onNarrate: (BookId) -> Unit,
    onOpenComics: (BookId, Boolean, FileId?) -> Unit,
    onReplaceComics: (BookId) -> Unit,
    onListen: (BookId, Boolean) -> Unit,
    onOpenPlayerSettings: () -> Unit,
    onOpenRead: (ReadId, BookId?) -> Unit,
    onOpenAchievements: () -> Unit,
    onAddProfile: () -> Unit,
    onSignInAgain: (String) -> Unit,
) {
    when (route) {
        is IosDetailRoute.HomeRow -> HomeRowScreen(
            kind = route.kind,
            onBack = onBack,
            onOpenBook = onOpenBook,
        )
        is IosDetailRoute.Series -> SeriesScreen(
            seriesId = route.seriesId,
            onBack = onBack,
            onOpenBook = onOpenBook,
        )
        is IosDetailRoute.Author -> AuthorScreen(
            authorId = route.authorId,
            onBack = onBack,
            onOpenBook = onOpenBook,
        )
        is IosDetailRoute.Shelf -> ShelfScreen(
            source = route.source,
            name = route.name,
            onBack = onBack,
            onOpenBook = onOpenBook,
        )
        is IosDetailRoute.BookList -> BookListDetailScreen(
            title = route.title,
            scope = route.scope,
            onBack = onBack,
            onOpenBook = onOpenBook,
        )
        is IosDetailRoute.SearchBooks,
        is IosDetailRoute.SearchSeries,
        is IosDetailRoute.SearchAuthors,
        -> SearchDetailHost(
            route = route,
            onBack = onBack,
            onOpenBook = onOpenBook,
            onOpenSeries = onOpenSeries,
            onOpenAuthor = onOpenAuthor,
        )
        is IosDetailRoute.Book -> BookScreen(
            bookId = route.bookId,
            onBack = onBack,
            onOpenBook = onOpenBook,
            onOpenAuthor = onOpenAuthor,
            onOpenGenre = onOpenGenre,
            onOpenSeries = onOpenSeries,
            onRead = { bookId, fromStart, fileId -> onOpenReader(bookId, fromStart, fileId) },
            onListen = { bookId, fromStart -> onListen(bookId, fromStart) },
            onNarrate = onNarrate,
            onOpenDownloads = onOpenDownloads,
            onReadComic = { bookId, fromStart, fileId -> onOpenComics(bookId, fromStart, fileId) },
        )
        is IosDetailRoute.Reader -> ReaderDetailHost(
            route = route,
            onBack = onBack,
            onOpenBook = onOpenBook,
        )
        is IosDetailRoute.Comics -> ComicsDetailHost(
            route = route,
            onBack = onBack,
            onOpenNext = onReplaceComics,
        )
        is IosDetailRoute.Player -> PlayerDetailHost(
            onBack = onBack,
            onOpenBook = onOpenBook,
            onOpenSettings = onOpenPlayerSettings,
        )
        IosDetailRoute.PlayerSettings -> PlayerSettingsRoute(onBack = onBack)
        is IosDetailRoute.HistoryArea -> HistoryDetailHost(
            route = route,
            onBack = onBack,
            onOpenBook = onOpenBook,
            onOpenRead = onOpenRead,
            onOpenAchievements = onOpenAchievements,
        )
        is IosDetailRoute.MoreArea -> MoreDetailHost(
            route = route,
            appVersion = appVersion,
            onBack = onBack,
            onAddProfile = onAddProfile,
            onSignInAgain = onSignInAgain,
        )
    }
}

@Composable
private fun SearchDetailHost(
    route: IosDetailRoute,
    onBack: () -> Unit,
    onOpenBook: (BookId) -> Unit,
    onOpenSeries: (SeriesId) -> Unit,
    onOpenAuthor: (AuthorId) -> Unit,
) {
    when (route) {
        is IosDetailRoute.SearchBooks -> BookListDetailScreen(
            title = stringResource(SearchRes.string.search_books_title, route.text),
            scope = BookListScope.search(route.text),
            onBack = onBack,
            onOpenBook = onOpenBook,
        )
        is IosDetailRoute.SearchSeries -> SeriesResultsScreen(
            text = route.text,
            onBack = onBack,
            onOpenSeries = onOpenSeries,
        )
        is IosDetailRoute.SearchAuthors -> AuthorResultsScreen(
            text = route.text,
            onBack = onBack,
            onOpenAuthor = onOpenAuthor,
        )
        else -> Unit
    }
}

@Composable
private fun IosNavigationBar(
    selected: IosTab,
    onSelect: (IosTab) -> Unit,
) {
    NavigationBar {
        IosTab.entries.forEach { tab ->
            val isSelected = tab == selected
            val label = stringResource(tab.labelRes)
            NavigationBarItem(
                selected = isSelected,
                onClick = { onSelect(tab) },
                icon = {
                    Icon(
                        imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                        contentDescription = label,
                    )
                },
                label = { SingleLineLabel(label) },
            )
        }
    }
}

@Composable
private fun IosNavigationRail(
    selected: IosTab,
    onSelect: (IosTab) -> Unit,
    onAddProfile: () -> Unit,
    onManageProfiles: () -> Unit,
) {
    NavigationRail {
        IosTab.entries.forEach { tab ->
            val isSelected = tab == selected
            val label = stringResource(tab.labelRes)
            NavigationRailItem(
                selected = isSelected,
                onClick = { onSelect(tab) },
                icon = {
                    Icon(
                        imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                        contentDescription = label,
                    )
                },
                label = { SingleLineLabel(label) },
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        ProfileSwitcher(
            host = ProfilesHost.Menu(RailMenuGap),
            onAddProfile = onAddProfile,
            onManageProfiles = onManageProfiles,
            ringColor = NavigationRailDefaults.ContainerColor,
        )
    }
}
