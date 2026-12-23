package app.tfdn.lirelle.wear

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import app.tfdn.lirelle.wear.ui.LirelleWearTheme
import app.tfdn.lirelle.wear.ui.WatchChaptersScreen
import app.tfdn.lirelle.wear.ui.WatchLibraryScreen
import app.tfdn.lirelle.wear.ui.WatchPlayerScreen
import app.tfdn.lirelle.wear.ui.WatchSettingsScreen
import app.tfdn.lirelle.wear.ui.WatchSleepTimerScreen
import app.tfdn.lirelle.wear.ui.nextPlaybackSpeed

/** Main Wear OS activity hosting Lirelle's standalone offline audiobook & read-along companion UI. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as LirelleWearApplication).container
        setContent {
            LirelleWearApp(container = container)
        }
    }
}

private object WatchRoutes {
    const val Library = "library"
    const val Player = "player"
    const val Chapters = "chapters"
    const val Sleep = "sleep"
    const val Settings = "settings"
}

@Composable
private fun LirelleWearApp(container: WatchAppContainer) {
    val navController = rememberSwipeDismissableNavController()
    val books by container.store.books.collectAsState()
    val transfers by container.syncController.activeTransfers.collectAsState()
    val phoneConnected by container.syncController.phoneConnected.collectAsState()
    val pendingSync by container.outbox.pendingCount.collectAsState()
    val playerState by container.playerController.state.collectAsState()
    var hasBtPermission by remember { mutableStateOf(container.transport.hasPermission()) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasBtPermission = granted
        if (granted) container.syncWithPhoneNow()
    }

    LirelleWearTheme {
        AppScaffold {
            SwipeDismissableNavHost(
                navController = navController,
                startDestination = WatchRoutes.Library,
            ) {
                composable(WatchRoutes.Library) {
                    WatchLibraryScreen(
                        books = books,
                        transfers = transfers,
                        nowPlayingTitle = playerState.manifest?.title,
                        needsBluetoothPermission = !hasBtPermission,
                        onRequestPermission = { permissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT) },
                        onOpenNowPlaying = { navController.navigate(WatchRoutes.Player) },
                        onOpenBook = { book ->
                            container.playerController.openBook(book.profileId, book.bookId)
                            navController.navigate(WatchRoutes.Player)
                        },
                        onCancelTransfer = { container.syncController.cancelTransfer(it) },
                        onSyncNow = { container.syncWithPhoneNow() },
                        onOpenSettings = { navController.navigate(WatchRoutes.Settings) },
                    )
                }
                composable(WatchRoutes.Player) {
                    WatchPlayerScreen(
                        state = playerState,
                        onTogglePlayPause = { container.playerController.togglePlayPause() },
                        onSkipBack = { container.playerController.skip(forward = false) },
                        onSkipForward = { container.playerController.skip(forward = true) },
                        onOpenChapters = { navController.navigate(WatchRoutes.Chapters) },
                        onCycleSpeed = {
                            container.playerController.setSpeed(nextPlaybackSpeed(playerState.playbackSpeed))
                        },
                        onOpenSleep = { navController.navigate(WatchRoutes.Sleep) },
                    )
                }
                composable(WatchRoutes.Chapters) {
                    WatchChaptersScreen(
                        chapters = playerState.manifest?.chapters.orEmpty(),
                        currentIndex = playerState.currentChapterIndex,
                        onSelectChapter = { idx ->
                            container.playerController.seekToChapter(idx)
                            navController.popBackStack()
                        },
                    )
                }
                composable(WatchRoutes.Sleep) {
                    WatchSleepTimerScreen(
                        current = playerState.sleepTimer,
                        onSelect = { timer ->
                            container.playerController.setSleepTimer(timer)
                            navController.popBackStack()
                        },
                    )
                }
                composable(WatchRoutes.Settings) {
                    WatchSettingsScreen(
                        phoneConnected = phoneConnected,
                        pendingSyncCount = pendingSync,
                        usedBytes = container.store.usedStorageBytes(),
                        freeBytes = container.freeStorageBytes(),
                        books = books,
                        onSyncNow = { container.syncWithPhoneNow() },
                        onDeleteBook = { book -> container.store.deleteBook(book.profileId, book.bookId) },
                        onDeleteAll = { container.store.deleteAll() },
                    )
                }
            }
        }
    }
}
