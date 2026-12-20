package app.tfdn.lirelle.core.downloads.di

import app.tfdn.lirelle.core.downloads.job.DownloadJobScheduler
import app.tfdn.lirelle.core.session.profile.ProfileCloser
import app.tfdn.lirelle.core.session.profile.ProfileScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.IntoSet
import dev.zacsweers.metro.Provides

/** Android JobScheduler teardown when a profile closes. */
@BindingContainer
@ContributesTo(ProfileScope::class)
object DownloadsJobModule {

    /**
     * The profile closes: the system's job is taken away, running or not, so that none runs for a profile that
     * is not open; the next one to open asks for its own. Nothing is deleted here: a profile that is removed
     * loses its folders, and the downloads with them.
     */
    @Provides
    @IntoSet
    fun cancelJobAtClose(scheduler: DownloadJobScheduler): ProfileCloser = ProfileCloser { scheduler.cancel() }
}
