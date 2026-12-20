package app.tfdn.lirelle.core.downloads.di

import app.tfdn.lirelle.core.downloads.job.DownloadJobWork
import app.tfdn.lirelle.core.downloads.job.DownloadNotices
import app.tfdn.lirelle.core.downloads.job.DownloadNotifications
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.CurrentProfile
import app.tfdn.lirelle.core.session.profile.ProfileScope
import dev.zacsweers.metro.ContributesTo

/** App-level entry for Android download services and broadcast receivers to access [CurrentProfile]. */
@ContributesTo(AppScope::class)
interface DownloadsAppEntry {
    val currentProfile: CurrentProfile
}

/** Android JobService entry points on the open profile. */
@ContributesTo(ProfileScope::class)
interface DownloadsJobProfileEntry {
    /** For the system's job, which runs for the profile open when it starts and for no other. */
    fun downloadJobWork(): DownloadJobWork

    /** What that job shows while it runs. */
    fun downloadNotices(): DownloadNotices

    /** What that job shows before it knows what it fetches. */
    fun downloadNotifications(): DownloadNotifications
}
