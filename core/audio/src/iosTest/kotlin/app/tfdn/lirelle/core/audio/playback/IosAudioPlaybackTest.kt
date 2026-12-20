package app.tfdn.lirelle.core.audio.playback

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.cinterop.ExperimentalForeignApi
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerItemDidPlayToEndTimeNotification
import platform.AVFoundation.AVPlayerItemFailedToPlayToEndTimeNotification
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.asset
import platform.AVFoundation.currentItem
import platform.Foundation.NSFileManager
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSNumber
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import platform.MediaPlayer.MPMediaItemPropertyAlbumTitle
import platform.MediaPlayer.MPMediaItemPropertyArtist
import platform.MediaPlayer.MPMediaItemPropertyPlaybackDuration
import platform.MediaPlayer.MPMediaItemPropertyTitle
import platform.MediaPlayer.MPNowPlayingInfoCenter
import platform.MediaPlayer.MPNowPlayingInfoPropertyElapsedPlaybackTime
import platform.MediaPlayer.MPNowPlayingInfoPropertyPlaybackRate
import platform.MediaPlayer.MPRemoteCommandCenter

class IosAudioPlaybackTest {

    @Test
    fun audioSessionConfiguresSpokenAudioAndManagesObservers() {
        val session = IosAudioSession()
        assertTrue(session.configureForSpokenAudio())
        assertTrue(session.setActive(true))
        session.observe(AudioSessionCallbacks(onPause = {}, onResume = {}))
        session.stopObserving()
        session.setActive(false)
    }

    @Test
    fun nowPlayingPublishesMetadataAndBindsRemoteCommands() {
        val center = MPNowPlayingInfoCenter.defaultCenter()
        val commands = MPRemoteCommandCenter.sharedCommandCenter()
        val nowPlaying = IosNowPlaying(center, commands)

        nowPlaying.update(
            NowPlayingMetadata(
                title = "Dune",
                chapterTitle = "Chapter 1",
                artist = "Frank Herbert",
                durationMs = 120_000L,
                positionMs = 30_000L,
                playbackRate = 1.25f,
            ),
        )

        val info = center.nowPlayingInfo
        assertNotNull(info)
        assertEquals("Dune", info[MPMediaItemPropertyTitle])
        assertEquals("Chapter 1", info[MPMediaItemPropertyAlbumTitle])
        assertEquals("Frank Herbert", info[MPMediaItemPropertyArtist])
        assertEquals(120.0, (info[MPMediaItemPropertyPlaybackDuration] as? NSNumber)?.doubleValue)
        assertEquals(30.0, (info[MPNowPlayingInfoPropertyElapsedPlaybackTime] as? NSNumber)?.doubleValue)
        assertEquals(1.25, (info[MPNowPlayingInfoPropertyPlaybackRate] as? NSNumber)?.doubleValue)

        nowPlaying.bindCommands(
            RemoteCommandHandlers(
                skipBackwardSeconds = 10,
                skipForwardSeconds = 45,
                onPlay = {},
                onPause = {},
                onTogglePlayPause = {},
                onSkipBackward = {},
                onSkipForward = {},
                onSeekToMs = {},
                onNextChapter = {},
                onPreviousChapter = null,
            ),
        )
        assertEquals(10, (commands.skipBackwardCommand.preferredIntervals.firstOrNull() as? NSNumber)?.intValue)
        assertEquals(45, (commands.skipForwardCommand.preferredIntervals.firstOrNull() as? NSNumber)?.intValue)
        assertTrue(commands.nextTrackCommand.isEnabled())
        assertFalse(commands.previousTrackCommand.isEnabled())

        nowPlaying.unbindCommands()
        nowPlaying.clear()
        assertNull(center.nowPlayingInfo)
    }

    @Test
    fun audioPlayerLoadsAssetClampsRateAndResetsOnStop() {
        val player = IosAudioPlayer()
        try {
            assertFalse(player.load(""))
            assertFalse(player.load("not a valid url"))

            assertTrue(
                player.load(
                    url = "https://books.example/api/v1/audio/stream",
                    headers = mapOf("Authorization" to "Bearer test-token"),
                    startPositionMs = 5_000L,
                    autoPlay = false,
                ),
            )
            assertTrue(player.state.value.isLoaded)
            assertEquals(5_000L, player.state.value.positionMs)
            assertFalse(player.state.value.isPlaying)

            player.setRate(0.1f)
            assertEquals(0.5f, player.state.value.rate)
            player.setRate(9.0f)
            assertEquals(3.0f, player.state.value.rate)
            player.setRate(1.5f)
            assertEquals(1.5f, player.state.value.rate)

            player.seekTo(12_000L)
            assertEquals(12_000L, player.state.value.positionMs)

            player.pause()
            assertFalse(player.state.value.isPlaying)

            player.stop()
            assertFalse(player.state.value.isLoaded)
            assertFalse(player.state.value.isBuffering)
            assertFalse(player.state.value.hasFailed)
            assertEquals(0L, player.state.value.positionMs)
            assertEquals(1.5f, player.state.value.rate)
        } finally {
            player.close()
        }
    }

    @Test
    fun audioPlayerNotifiesOnItemEndedAndCleansUpObserver() {
        val avPlayer = AVPlayer()
        val center = NSNotificationCenter.defaultCenter
        val player = IosAudioPlayer(player = avPlayer, notificationCenter = center)
        var endedCount = 0
        try {
            assertTrue(
                player.load(
                    url = "https://books.example/api/v1/audio/part1",
                    autoPlay = false,
                    onItemEnded = { endedCount++ },
                ),
            )
            player.setVolume(0.5f)
            val firstItem = avPlayer.currentItem
            assertNotNull(firstItem)
            center.postNotificationName(AVPlayerItemDidPlayToEndTimeNotification, `object` = firstItem)
            assertEquals(1, endedCount)

            player.stop()
            center.postNotificationName(AVPlayerItemDidPlayToEndTimeNotification, `object` = firstItem)
            assertEquals(1, endedCount)
        } finally {
            player.close()
        }
    }

    @OptIn(ExperimentalForeignApi::class)
    @Test
    fun localDotAudioFileUsesTypedSymlinkAndCleansUpOnStop() {
        val avPlayer = AVPlayer()
        val center = NSNotificationCenter.defaultCenter
        val player = IosAudioPlayer(player = avPlayer, notificationCenter = center)
        val fileManager = NSFileManager.defaultManager
        val rawPath = NSTemporaryDirectory().trimEnd('/') + "/test-${NSUUID.UUID().UUIDString}.audio"
        fileManager.createFileAtPath(rawPath, contents = null, attributes = null)
        try {
            assertTrue(player.load(url = rawPath, fileExtensionHint = "m4b", autoPlay = false))
            val urlAsset = avPlayer.currentItem?.asset as? AVURLAsset
            assertNotNull(urlAsset)
            val linkPath = urlAsset.URL.path
            assertNotNull(linkPath)
            assertTrue(linkPath.endsWith(".m4b"), "Expected .m4b symlink, got $linkPath")
            assertTrue(fileManager.fileExistsAtPath(linkPath))

            center.postNotificationName(AVPlayerItemFailedToPlayToEndTimeNotification, `object` = avPlayer.currentItem)
            assertTrue(player.state.value.hasFailed)
            assertFalse(player.state.value.isBuffering)

            player.stop()
            assertFalse(fileManager.fileExistsAtPath(linkPath))
            assertTrue(fileManager.fileExistsAtPath(rawPath))
        } finally {
            player.close()
            fileManager.removeItemAtPath(rawPath, error = null)
        }
    }

    @Test
    fun normalizeAudioExtensionMapsFormatsAndMimeTypes() {
        assertEquals("m4b", normalizeAudioExtension("m4b"))
        assertEquals("mp3", normalizeAudioExtension(".MP3"))
        assertEquals("mp3", normalizeAudioExtension("audio/mpeg"))
        assertEquals("m4a", normalizeAudioExtension("audio/mp4"))
        assertEquals("flac", normalizeAudioExtension("flac"))
        assertEquals("m4a", normalizeAudioExtension(null))
        assertEquals("m4a", normalizeAudioExtension(""))
    }
}
