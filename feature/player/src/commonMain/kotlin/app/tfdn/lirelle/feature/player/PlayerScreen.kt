package app.tfdn.lirelle.feature.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tfdn.lirelle.core.designsystem.SingleLineLabel
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ui.NotOffered
import app.tfdn.lirelle.core.ui.OnShown
import app.tfdn.lirelle.core.ui.resources.Res as UiRes
import app.tfdn.lirelle.feature.player.bookmarks.BookmarkEditing
import app.tfdn.lirelle.feature.player.bookmarks.BookmarkSnackbar
import app.tfdn.lirelle.feature.player.bookmarks.PlayerBookmarks
import app.tfdn.lirelle.feature.player.bookmarks.rememberPlayerBookmarks
import app.tfdn.lirelle.feature.player.controller.PlayerUiState
import app.tfdn.lirelle.feature.player.service.CastErrorKind
import app.tfdn.lirelle.feature.player.service.CastSessionExtras
import kotlin.time.Clock
import kotlin.time.Instant
import app.tfdn.lirelle.feature.player.resources.Res
import app.tfdn.lirelle.feature.player.resources.player_cast_button
import app.tfdn.lirelle.feature.player.resources.player_cast_connected_to
import app.tfdn.lirelle.feature.player.resources.player_cast_connecting
import app.tfdn.lirelle.feature.player.resources.player_cast_error_connect_failed
import app.tfdn.lirelle.feature.player.resources.player_cast_error_disconnected
import app.tfdn.lirelle.feature.player.resources.player_cast_error_no_wifi
import app.tfdn.lirelle.feature.player.resources.player_load_failed
import app.tfdn.lirelle.feature.player.resources.player_load_retry
import app.tfdn.lirelle.feature.player.resources.player_loading
import app.tfdn.lirelle.feature.player.resources.player_menu_book
import app.tfdn.lirelle.feature.player.resources.player_menu_settings
import app.tfdn.lirelle.feature.player.resources.player_minimise
import app.tfdn.lirelle.feature.player.resources.player_more
import app.tfdn.lirelle.feature.player.resources.player_nothing
import app.tfdn.lirelle.feature.player.resources.player_now_playing
import app.tfdn.lirelle.feature.player.resources.player_offline
import app.tfdn.lirelle.feature.player.resources.player_stop_listening
import app.tfdn.lirelle.feature.player.resources.player_unreachable
import app.tfdn.lirelle.core.ui.resources.journal_add_entry

internal const val PlayerMenuTag = "player-menu"
internal const val PlayerCastButtonTag = "player-cast-button"
internal const val PlayerJournalButtonTag = "player-journal-button"
internal const val PlayerLoadingTag = "player-loading"
internal const val PlayerRetryTag = "player-retry"

/** The sheets the player opens over itself. */
internal enum class PlayerSheet { Chapters, Speed, Sleep, Cast }

/**
 * The player of the audiobook loaded, on the whole screen (spec 5). Each return to the front looks for
 * a newer position from elsewhere. A source without audiobooks has no player: reached by an old link, it goes
 * back (spec 2c).
 *
 * @param onMinimise back to where the user was, the mini-player shown.
 * @param onOpenBook the page of this book, from the menu.
 * @param onOpenSettings the player settings, from the menu.
 * @param onLeave the book was closed from the end panel.
 */
@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    onMinimise: () -> Unit,
    onOpenBook: (BookId) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onLeave: () -> Unit = onMinimise,
) {
    if (!viewModel.offered) {
        NotOffered(onMinimise, modifier)
        return
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    OnShown(viewModel::onShown)
    val leave by rememberUpdatedState(onLeave)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                PlayerEvent.Leave -> leave()
            }
        }
    }
    // The age of a newer position is told from the moment it is offered.
    val now = remember(state.newerPosition) { state.newerPosition?.let { Clock.System.now() } }
    PlayerContent(state, viewModel, onMinimise, onOpenBook, onOpenSettings, modifier, now)
}

/**
 * Everything the player shows, from its state: the top bar, a newer position or why playback waits,
 * the book being played (two panes on a wide landscape window, the chapters always shown), its
 * sheets, the end panel of a finished book, and the bookmarks' snackbars and edit dialog.
 *
 * @param now the moment it is, for the age of a newer position; null gives the place alone.
 */
@Composable
internal fun PlayerContent(
    state: PlayerUiState,
    actions: PlayerActions,
    onMinimise: () -> Unit,
    onOpenBook: (BookId) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    now: Instant? = null,
) {
    var sheet by rememberSaveable { mutableStateOf<PlayerSheet?>(null) }
    // None from a source without audio bookmarks: no button, no tab, no snackbar nor dialog (spec 2c).
    val bookmarks = rememberPlayerBookmarks(actions) { sheet = PlayerSheet.Chapters }
        .takeIf { state.capabilities.audioBookmarks }
    val panel = state.finished?.takeUnless { it.panelSeen }
    Box(modifier.fillMaxSize()) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                // While the end panel is open, a screen reader stays in it: the player behind is out of reach.
                .then(if (panel != null) Modifier.clearAndSetSemantics {} else Modifier),
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ) {
            Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing)) {
                PlayerTopBar(
                    bookId = state.bookId,
                    showCast = supportsChromecast && state.bookId != null && !state.narrating &&
                        (state.castAvailable || state.cast.isConnected || state.cast.isConnecting),
                    cast = state.cast,
                    onCast = { sheet = PlayerSheet.Cast },
                    showJournal = state.journalAvailable,
                    onJournal = actions::openJournal,
                    onMinimise = onMinimise,
                    onOpenBook = onOpenBook,
                    onOpenSettings = onOpenSettings,
                ) {
                    // The book closes; the screen leaves as minimising does.
                    actions.stopListening()
                    onMinimise()
                }
                if (state.loading && state.bookId != null) LinearProgressIndicator(Modifier.fillMaxWidth())
                state.newerPosition?.let {
                    NewerPositionBanner(it, now, actions::acceptNewerPosition, actions::ignoreNewerPosition)
                }
                PlayerStatus(state, actions::retryLoad)
                PlayerBody(state, actions, onSheet = { sheet = it }, bookmarks, Modifier.weight(1f))
            }
        }
        // The chapters sheet shows the bookmarks' snackbars over itself.
        if (bookmarks != null && sheet != PlayerSheet.Chapters) {
            val clear = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
            SnackbarHost(
                hostState = bookmarks.snackbars,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(clear),
                snackbar = { BookmarkSnackbar(it) },
            )
        }
        PlayerJournalSnackbar(
            saved = state.journalSaved,
            onShown = actions::journalSavedShown,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
        panel?.let {
            AudioEndPanel(it, state.title, state.listenedSeconds, actions, ratings = state.capabilities.ratings)
        }
    }
    PlayerSheets(sheet, state, actions, bookmarks, onDismiss = { sheet = null })
    bookmarks?.let { BookmarkEditing(state, it, actions) }
    PlayerJournalEditor(state, actions)
}

/**
 * Why playback waits, or that another book could not be loaded over the one playing: that one offers
 * to try again when the book asked for is known, and can be dismissed, so that it does not stay over
 * the book playing.
 */
@Composable
private fun PlayerStatus(state: PlayerUiState, onRetry: () -> Unit) {
    var dismissed by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.loadFailed) { if (!state.loadFailed) dismissed = false }
    var castDismissed by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.cast.error, state.cast.errorDeviceName) { castDismissed = false }
    when {
        state.bookId != null && state.loadFailed && !dismissed -> StatusMessage(
            text = stringResource(Res.string.player_load_failed),
            onRetry = onRetry.takeIf { state.canRetryLoad },
            onDismiss = { dismissed = true },
        )
        state.offline -> StatusMessage(stringResource(Res.string.player_offline))
        state.unreachable -> StatusMessage(stringResource(Res.string.player_unreachable))
        state.cast.error != null && !castDismissed -> StatusMessage(
            text = castErrorMessage(state.cast.error, state.cast.errorDeviceName.orEmpty()),
            onDismiss = { castDismissed = true },
        )
    }
}

@Composable
private fun castErrorMessage(error: CastErrorKind, deviceName: String): String = when (error) {
    CastErrorKind.NoWifi -> stringResource(Res.string.player_cast_error_no_wifi)
    CastErrorKind.ConnectFailed -> stringResource(Res.string.player_cast_error_connect_failed, deviceName)
    CastErrorKind.Disconnected -> stringResource(Res.string.player_cast_error_disconnected, deviceName)
}

/** Minimise, "Now playing" (plus active Cast device), Cast button, and the menu. */
@Composable
private fun PlayerTopBar(
    bookId: BookId?,
    showCast: Boolean,
    cast: CastSessionExtras,
    onCast: () -> Unit,
    showJournal: Boolean,
    onJournal: () -> Unit,
    onMinimise: () -> Unit,
    onOpenBook: (BookId) -> Unit,
    onOpenSettings: () -> Unit,
    onStop: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onMinimise) {
            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = stringResource(Res.string.player_minimise))
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(Res.string.player_now_playing),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val castSubtitle = when {
                cast.isConnected && !cast.deviceName.isNullOrBlank() ->
                    stringResource(Res.string.player_cast_connected_to, cast.deviceName)
                cast.isConnecting && !cast.deviceName.isNullOrBlank() ->
                    stringResource(Res.string.player_cast_connecting, cast.deviceName)
                else -> null
            }
            if (castSubtitle != null) {
                Text(
                    text = castSubtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (showCast) {
            CastTopBarButton(cast = cast, onClick = onCast)
        }
        if (showJournal) {
            IconButton(onClick = onJournal, modifier = Modifier.testTag(PlayerJournalButtonTag)) {
                Icon(Icons.Outlined.EditNote, contentDescription = stringResource(UiRes.string.journal_add_entry))
            }
        }
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.testTag(PlayerMenuTag)) {
                Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(Res.string.player_more))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                bookId?.let { id ->
                    DropdownMenuItem(
                        text = { SingleLineLabel(stringResource(Res.string.player_menu_book)) },
                        onClick = {
                            menu = false
                            onOpenBook(id)
                        },
                    )
                }
                DropdownMenuItem(
                    text = { SingleLineLabel(stringResource(Res.string.player_menu_settings)) },
                    onClick = {
                        menu = false
                        onOpenSettings()
                    },
                )
                if (bookId != null) {
                    DropdownMenuItem(
                        text = { SingleLineLabel(stringResource(Res.string.player_stop_listening)) },
                        onClick = {
                            menu = false
                            onStop()
                        },
                    )
                }
            }
        }
    }
}

/** The book, or what stands in its place: a first book being read, one that could not be, or none. */
@Composable
private fun PlayerBody(
    state: PlayerUiState,
    actions: PlayerActions,
    onSheet: (PlayerSheet) -> Unit,
    bookmarks: PlayerBookmarks?,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        when {
            state.bookId != null -> when (val layout = playerLayout(maxWidth, maxHeight)) {
                is PlayerLayout.Portrait -> PortraitPlayer(state, actions, onSheet, layout, bookmarks)
                is PlayerLayout.Landscape -> LandscapePlayer(state, actions, onSheet, layout, bookmarks)
            }
            state.loading -> {
                val loading = stringResource(Res.string.player_loading)
                CircularProgressIndicator(
                    Modifier
                        .testTag(PlayerLoadingTag)
                        .semantics { contentDescription = loading },
                )
            }
            else -> NoBook(state.loadFailed, actions::retryLoad.takeIf { state.canRetryLoad })
        }
    }
}

/** Nothing playing, or a first book that could not be loaded, which [onRetry] tries again when it is known. */
@Composable
private fun NoBook(failed: Boolean, onRetry: (() -> Unit)?) {
    Column(
        modifier = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResource(if (failed) Res.string.player_load_failed else Res.string.player_nothing),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        if (failed && onRetry != null) {
            Button(onClick = onRetry, modifier = Modifier.testTag(PlayerRetryTag)) {
                SingleLineLabel(stringResource(Res.string.player_load_retry))
            }
        }
    }
}

@Composable
private fun CastTopBarButton(cast: CastSessionExtras, onClick: () -> Unit) {
    val connectingDesc = if (cast.isConnecting) {
        val name = cast.deviceName.orEmpty()
        if (name.isNotBlank()) {
            stringResource(Res.string.player_cast_connecting, name)
        } else {
            stringResource(Res.string.player_cast_button)
        }
    } else {
        null
    }
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .testTag(PlayerCastButtonTag)
            .then(if (connectingDesc != null) Modifier.semantics { contentDescription = connectingDesc } else Modifier),
    ) {
        when {
            cast.isConnecting -> CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            cast.isConnected -> Icon(
                imageVector = Icons.Rounded.CastConnected,
                contentDescription = stringResource(Res.string.player_cast_connected_to, cast.deviceName.orEmpty()),
                tint = MaterialTheme.colorScheme.primary,
            )
            else -> Icon(
                imageVector = Icons.Rounded.Cast,
                contentDescription = stringResource(Res.string.player_cast_button),
            )
        }
    }
}

/** The sheet open, if any; choosing a chapter or a bookmark there goes to it, with "Go back". */
@Composable
private fun PlayerSheets(
    sheet: PlayerSheet?,
    state: PlayerUiState,
    actions: PlayerActions,
    bookmarks: PlayerBookmarks?,
    onDismiss: () -> Unit,
) {
    when (sheet) {
        PlayerSheet.Chapters -> ChaptersSheet(
            state = state,
            onChoose = actions::goToChapter,
            onDismiss = {
                bookmarks?.sheetClosed()
                onDismiss()
            },
            bookmarks = bookmarks,
        )
        PlayerSheet.Speed -> SpeedSheet(state, actions::setSpeed, onDismiss)
        PlayerSheet.Sleep -> SleepSheet(state, actions, actions, onDismiss)
        PlayerSheet.Cast -> CastSheet(state, actions, onDismiss)
        null -> Unit
    }
}
