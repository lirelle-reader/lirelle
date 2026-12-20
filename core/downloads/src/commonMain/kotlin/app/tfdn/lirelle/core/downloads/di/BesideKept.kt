package app.tfdn.lirelle.core.downloads.di

import dev.zacsweers.metro.Qualifier

/** What works in the places of the updates, beside the kept files, and not in the kept places. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class BesideKept
