package app.tfdn.lirelle.core.watch

import app.tfdn.lirelle.core.ids.BookId

/** Outcome of preparing a book's manifest and optional local relay bundle for watch transfer. */
sealed interface WatchPreparedBook {
    data class Ready(
        val manifest: WatchBookManifest,
        val relayBundle: WatchRelayBundle? = null,
    ) : WatchPreparedBook

    data object NoAudio : WatchPreparedBook
    data class Failed(val reason: String) : WatchPreparedBook
}

/**
 * Prepares a [WatchBookManifest] for [bookId] in the active profile, choosing the best transfer path:
 * 1. Already downloaded offline on the phone -> [WatchDownloadSourceSpec.PhoneRelay] over local files.
 * 2. Server supports direct watch tickets (BookOrbit unlocked) -> [WatchDownloadSourceSpec.DirectTicket].
 * 3. Any other audio source (Audiobookshelf, locked BookOrbit) -> [WatchDownloadSourceSpec.PhoneRelay] streaming.
 */
fun interface WatchBookPreparer {
    suspend fun prepare(
        bookId: BookId,
        kind: WatchAudioKind,
        registerRelay: (WatchRelayBundle) -> WatchRelayEndpoint,
    ): WatchPreparedBook
}

/** Operation and session IDs durably accepted by the phone and safe to prune from the watch outbox. */
data class WatchProgressAckResult(
    val acceptedOperationIds: List<String>,
    val acceptedSessionIds: List<String>,
)

/** Phone-side sink that feeds watch playback updates and listening sessions into Lirelle's audio sync pipeline. */
fun interface WatchPlaybackSink {
    suspend fun ingest(
        updates: List<WatchProgressUpdate>,
        sessions: List<WatchListeningSession>,
    ): WatchProgressAckResult
}
