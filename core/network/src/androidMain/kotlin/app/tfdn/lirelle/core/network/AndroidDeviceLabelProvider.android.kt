package app.tfdn.lirelle.core.network

import android.content.Context
import android.os.Build
import android.provider.Settings

/** Uses the name the user gave the device in Android settings, falling back to the model. */
class AndroidDeviceLabelProvider(private val context: Context) : DeviceLabelProvider {
    override fun label(): String {
        val userGiven = Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)
        return formatDeviceLabel(userGiven?.takeIf { it.isNotBlank() } ?: Build.MODEL)
    }
}
