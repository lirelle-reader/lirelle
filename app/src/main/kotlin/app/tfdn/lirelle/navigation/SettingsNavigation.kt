package app.tfdn.lirelle.navigation

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import app.tfdn.lirelle.core.watch.WatchConnectionState
import app.tfdn.lirelle.feature.comics.settings.ComicSettingsRoute
import app.tfdn.lirelle.feature.downloads.settings.DownloadsSettingsRoute
import app.tfdn.lirelle.feature.player.PlayerSettingsRoute
import app.tfdn.lirelle.feature.reader.settings.ReadingSettingsRoute
import app.tfdn.lirelle.feature.settings.SettingsHost
import app.tfdn.lirelle.feature.settings.SettingsPage
import app.tfdn.lirelle.feature.settings.about.AboutHost
import app.tfdn.lirelle.feature.settings.appearance.AppearanceRoute
import app.tfdn.lirelle.feature.settings.appearance.AppearanceViewModel
import app.tfdn.lirelle.feature.settings.watch.WatchSettingsRoute
import app.tfdn.lirelle.feature.settings.watch.WatchSettingsViewModel
import app.tfdn.lirelle.watch.PhoneWatchModule
import dev.zacsweers.metrox.viewmodel.metroViewModel

/**
 * The settings and About, each one destination of More's graph: the page chosen in the settings and the licence
 * read in About are held by their screens, so Back goes through them before it returns to More.
 *
 * The view model of a page belongs to the settings' destination: the pages hold no state of their own.
 *
 * @param appVersion the version's name, as About shows it.
 */
fun NavGraphBuilder.settingsDestinations(navController: NavHostController, appVersion: String) {
    composable<SettingsDestination> { entry ->
        // The row of Appearance tells the theme chosen.
        val appTheme by metroViewModel<AppearanceViewModel>().theme.collectAsStateWithLifecycle()
        val watchSettingsViewModel = metroViewModel<WatchSettingsViewModel>()
        val watchConnection by watchSettingsViewModel.connectionState.collectAsStateWithLifecycle()
        val context = LocalContext.current
        var hasBtPermission by remember(context) {
            mutableStateOf(
                context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED,
            )
        }
        var hasWearCompanion by remember(context) {
            mutableStateOf(PhoneWatchModule.hasWearCompanionInstalled(context))
        }
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
            hasBtPermission = context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
            hasWearCompanion = PhoneWatchModule.hasWearCompanionInstalled(context)
            watchSettingsViewModel.refreshDiscovery()
        }
        val showWatch = watchConnection !is WatchConnectionState.NoPairedWatch ||
            (!hasBtPermission && hasWearCompanion)
        SettingsHost(
            appTheme = appTheme,
            showWatch = showWatch,
            page = { page, onBack ->
                when (page) {
                    SettingsPage.Appearance -> AppearanceRoute(onBack)
                    SettingsPage.Reading -> ReadingSettingsRoute(onBack)
                    SettingsPage.Comics -> ComicSettingsRoute(onBack)
                    SettingsPage.Player -> PlayerSettingsRoute(onBack)
                    SettingsPage.Downloads -> DownloadsSettingsRoute(onBack)
                    SettingsPage.Watch -> WatchSettingsRoute(onBack)
                }
            },
            onBack = entry.ifResumed { navController.popBackStack() },
        )
    }
    composable<AboutDestination> { entry ->
        AboutHost(appVersion = appVersion, onBack = entry.ifResumed { navController.popBackStack() })
    }
}
