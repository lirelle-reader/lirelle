package app.tfdn.lirelle.core.ui

import androidx.compose.runtime.Composable

/**
 * The first download asked: the system's dialog for the permission to show notifications, unless the system
 * already gave it. The download does not wait for the answer, and the question is not asked again.
 *
 * @param onHandled called once the question is dealt with; `true` when the dialog was shown.
 */
@Composable
expect fun NotificationsQuestion(ask: Boolean, onHandled: (asked: Boolean) -> Unit)
