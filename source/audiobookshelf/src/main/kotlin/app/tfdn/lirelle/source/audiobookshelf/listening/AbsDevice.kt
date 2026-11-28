package app.tfdn.lirelle.source.audiobookshelf.listening

import app.tfdn.lirelle.source.audiobookshelf.listening.dto.AbsDeviceInfoDto

/** How Lirelle names itself to Audiobookshelf: the sessions' player and the device's client. */
internal const val ClientName = "Lirelle"

/**
 * What the server is told of the device a sitting was heard on: Lirelle and its version, the phone's maker, model
 * and Android version, and an id Lirelle drew at random (the profile's, as Komga's device id), never the Android ID,
 * which would name the phone to every server. The server keeps no `osName` nor `osVersion`: they are not sent.
 */
internal data class AbsDevice(
    val deviceId: String,
    val clientVersion: String,
    val manufacturer: String,
    val model: String,
    val sdkVersion: Int,
) {
    fun info(): AbsDeviceInfoDto = AbsDeviceInfoDto(
        deviceId = deviceId,
        clientName = ClientName,
        clientVersion = clientVersion,
        manufacturer = manufacturer,
        model = model,
        sdkVersion = sdkVersion,
    )
}
