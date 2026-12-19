@file:OptIn(ExperimentalForeignApi::class)

package app.tfdn.lirelle.core.audio.playback

import kotlinx.cinterop.ExperimentalForeignApi
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.AVAudioSessionInterruptionNotification
import platform.AVFAudio.AVAudioSessionInterruptionOptionKey
import platform.AVFAudio.AVAudioSessionInterruptionOptionShouldResume
import platform.AVFAudio.AVAudioSessionInterruptionTypeBegan
import platform.AVFAudio.AVAudioSessionInterruptionTypeEnded
import platform.AVFAudio.AVAudioSessionInterruptionTypeKey
import platform.AVFAudio.AVAudioSessionModeSpokenAudio
import platform.AVFAudio.AVAudioSessionRouteChangeNotification
import platform.AVFAudio.AVAudioSessionRouteChangeReasonKey
import platform.AVFAudio.AVAudioSessionRouteChangeReasonOldDeviceUnavailable
import platform.AVFAudio.setActive
import platform.Foundation.NSNotification
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSNumber
import platform.Foundation.NSOperationQueue
import platform.darwin.NSObjectProtocol

/** Callbacks invoked when iOS interrupts audio playback or disconnects an output route (e.g. headphones). */
data class AudioSessionCallbacks(
    val onPause: () -> Unit,
    val onResume: () -> Unit,
)

/**
 * Configures Apple's `AVAudioSession` for spoken-word audiobook playback (`Playback` + `SpokenAudio`),
 * matching Android's `AUDIO_CONTENT_TYPE_SPEECH` and `handleAudioBecomingNoisy` behaviour.
 */
class IosAudioSession(
    private val session: AVAudioSession = AVAudioSession.sharedInstance(),
    private val notificationCenter: NSNotificationCenter = NSNotificationCenter.defaultCenter,
) {
    private var interruptionObserver: NSObjectProtocol? = null
    private var routeChangeObserver: NSObjectProtocol? = null

    /** Configures the shared audio session for background spoken-word playback. Returns true on success. */
    fun configureForSpokenAudio(): Boolean =
        session.setCategory(
            category = AVAudioSessionCategoryPlayback,
            mode = AVAudioSessionModeSpokenAudio,
            options = 0uL,
            error = null,
        )

    /** Activates or deactivates the audio session. Returns true on success. */
    fun setActive(active: Boolean): Boolean =
        session.setActive(active = active, error = null)

    /** Observes system audio interruptions (calls, Siri, alarms) and headphone disconnects. */
    fun observe(callbacks: AudioSessionCallbacks) {
        stopObserving()
        interruptionObserver = notificationCenter.addObserverForName(
            name = AVAudioSessionInterruptionNotification,
            `object` = session,
            queue = NSOperationQueue.mainQueue,
        ) { notification ->
            handleInterruption(notification, callbacks)
        }
        routeChangeObserver = notificationCenter.addObserverForName(
            name = AVAudioSessionRouteChangeNotification,
            `object` = session,
            queue = NSOperationQueue.mainQueue,
        ) { notification ->
            handleRouteChange(notification, callbacks)
        }
    }

    /** Stops observing system audio notifications. */
    fun stopObserving() {
        interruptionObserver?.let(notificationCenter::removeObserver)
        interruptionObserver = null
        routeChangeObserver?.let(notificationCenter::removeObserver)
        routeChangeObserver = null
    }

    private fun handleInterruption(notification: NSNotification?, callbacks: AudioSessionCallbacks) {
        val userInfo = notification?.userInfo ?: return
        val type = (userInfo[AVAudioSessionInterruptionTypeKey] as? NSNumber)?.unsignedLongLongValue ?: return
        when (type) {
            AVAudioSessionInterruptionTypeBegan -> callbacks.onPause()
            AVAudioSessionInterruptionTypeEnded -> {
                val options = (userInfo[AVAudioSessionInterruptionOptionKey] as? NSNumber)
                    ?.unsignedLongLongValue ?: 0uL
                if ((options and AVAudioSessionInterruptionOptionShouldResume) != 0uL) {
                    callbacks.onResume()
                }
            }
        }
    }

    private fun handleRouteChange(notification: NSNotification?, callbacks: AudioSessionCallbacks) {
        val userInfo = notification?.userInfo ?: return
        val reason = (userInfo[AVAudioSessionRouteChangeReasonKey] as? NSNumber)?.unsignedLongLongValue ?: return
        if (reason == AVAudioSessionRouteChangeReasonOldDeviceUnavailable) {
            callbacks.onPause()
        }
    }
}
