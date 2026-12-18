package app.tfdn.lirelle.core.session.profile

import android.content.Context

/** Returns the [AppScope] entry interface [T] contributed to the application graph. */
inline fun <reified T : Any> Context.appEntry(): T =
    (applicationContext as AppGraphProvider).appGraph as T

/** JVM/Android compatibility overload accepting [Class] directly. */
fun <T : Any> CurrentProfile.entry(type: Class<T>): T = entry(type.kotlin)
