package app.tfdn.lirelle.core.network

private const val Suffix = " (Lirelle)"
private const val ServerLimit = 100

/** Label shown in BookOrbit's session list, for example "Galaxy Tab S10+ (Lirelle)". */
fun formatDeviceLabel(deviceName: String): String {
    val name = deviceName.trim().take(ServerLimit - Suffix.length)
    // Cutting between the two halves of an emoji would leave an unpaired surrogate.
    val whole = if (name.lastOrNull()?.isHighSurrogate() == true) name.dropLast(1) else name
    return whole + Suffix
}

fun interface DeviceLabelProvider {
    fun label(): String
}

/** The device's own name, without the app's name that [DeviceLabelProvider.label] adds: "Galaxy Tab S10+". */
fun DeviceLabelProvider.deviceName(): String = label().removeSuffix(Suffix)
