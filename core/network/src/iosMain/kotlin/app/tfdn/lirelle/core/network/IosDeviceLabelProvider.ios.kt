package app.tfdn.lirelle.core.network

import platform.UIKit.UIDevice

/** Uses the name the user gave the device in iOS Settings, falling back to the model. */
class IosDeviceLabelProvider : DeviceLabelProvider {
    override fun label(): String {
        val device = UIDevice.currentDevice
        val name = device.name.takeIf { it.isNotBlank() } ?: device.model
        return formatDeviceLabel(name)
    }
}
