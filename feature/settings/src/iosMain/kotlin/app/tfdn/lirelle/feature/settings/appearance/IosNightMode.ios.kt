package app.tfdn.lirelle.feature.settings.appearance

import platform.UIKit.UIApplication
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene

/** Applies the chosen theme as an interface style override on every connected window scene. */
internal class IosNightMode : NightMode {

    override fun apply(theme: AppTheme) {
        val style = when (theme) {
            AppTheme.System -> UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
            AppTheme.Light -> UIUserInterfaceStyle.UIUserInterfaceStyleLight
            AppTheme.Dark -> UIUserInterfaceStyle.UIUserInterfaceStyleDark
        }
        UIApplication.sharedApplication.connectedScenes
            .mapNotNull { it as? UIWindowScene }
            .flatMap { it.windows }
            .mapNotNull { it as? UIWindow }
            .forEach { it.overrideUserInterfaceStyle = style }
    }
}
