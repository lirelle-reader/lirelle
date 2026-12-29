package app.tfdn.lirelle.ios

import app.tfdn.lirelle.core.watch.IosWatchConnectivityHost
import app.tfdn.lirelle.core.watch.IosWatchConnectivityRegistry
import app.tfdn.lirelle.core.watch.WatchConnectivityFileSpec

/** Registers Swift's `WCSessionDelegate` adapter callbacks so [IosWatchBridge] can talk to Apple Watch. */
fun registerWatchConnectivity(
    activate: () -> Unit,
    refreshState: () -> Unit,
    sendWireMessage: (json: String, highPriority: Boolean) -> Unit,
    transferFile: (
        localPath: String,
        transferId: String,
        fileIndex: Int,
        isCover: Boolean,
        filename: String,
    ) -> Unit,
    cancelFileTransfers: (transferId: String) -> Unit,
) {
    IosWatchConnectivityRegistry.registerHost(
        object : IosWatchConnectivityHost {
            override fun activate() = activate()
            override fun refreshState() = refreshState()
            override fun sendWireMessage(json: String, highPriority: Boolean) =
                sendWireMessage(json, highPriority)

            override fun transferFile(spec: WatchConnectivityFileSpec) = transferFile(
                spec.localPath,
                spec.transferId,
                spec.fileIndex,
                spec.isCover,
                spec.filename,
            )

            override fun cancelFileTransfers(transferId: String) = cancelFileTransfers(transferId)
        },
    )
}

/** Forwards `WCSession` availability state changes from Swift to Kotlin. */
fun onWatchSessionStateChanged(
    isSupported: Boolean,
    isPaired: Boolean,
    isWatchAppInstalled: Boolean,
    isReachable: Boolean,
) {
    IosWatchConnectivityRegistry.onSessionStateChanged(
        isSupported = isSupported,
        isPaired = isPaired,
        isWatchAppInstalled = isWatchAppInstalled,
        isReachable = isReachable,
    )
}

/** Forwards an incoming JSON wire message from Apple Watch to Kotlin. */
fun onWatchWireMessageReceived(json: String) {
    IosWatchConnectivityRegistry.onWireMessageReceived(json)
}

/** Forwards outgoing `WCSession.transferFile` byte progress from Swift to Kotlin. */
fun onWatchFileTransferProgress(transferId: String, bytesSent: Long, totalBytes: Long) {
    IosWatchConnectivityRegistry.onFileTransferProgress(transferId, bytesSent, totalBytes)
}

/** Forwards an outgoing `WCSession.transferFile` failure from Swift to Kotlin. */
fun onWatchFileTransferFailed(transferId: String, error: String) {
    IosWatchConnectivityRegistry.onFileTransferFailed(transferId, error)
}
