package app.tfdn.lirelle.feature.reader.text

import dev.zacsweers.metro.Inject
import io.ktor.http.encodeURLParameter
import platform.Foundation.NSURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIPasteboard
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene

internal class IosTextActions @Inject constructor() : TextActions {

    override fun available(): List<TextAction> = listOf(
        TextAction.Copy,
        TextAction.Share,
        TextAction.SearchWeb,
    )

    override fun perform(action: TextAction, text: String): Boolean {
        val cut = cutSelectedText(text)
        return when (action) {
            TextAction.Copy -> {
                UIPasteboard.generalPasteboard.string = cut
                true
            }
            TextAction.Share -> presentShare(cut)
            TextAction.SearchWeb -> {
                val url = NSURL.URLWithString("https://duckduckgo.com/?q=${cut.encodeURLParameter()}")
                    ?: return false
                UIApplication.sharedApplication.openURL(url, emptyMap<Any?, Any?>(), null)
                true
            }
            TextAction.Translate, TextAction.Define, is TextAction.App -> false
        }
    }

    private fun presentShare(text: String): Boolean {
        val scene = UIApplication.sharedApplication.connectedScenes.firstOrNull() as? UIWindowScene
            ?: return false
        val root = (scene.windows.firstOrNull { (it as? UIWindow)?.isKeyWindow() == true } as? UIWindow)
            ?.rootViewController
            ?: (scene.windows.firstOrNull() as? UIWindow)?.rootViewController
            ?: return false
        var top = root
        while (top.presentedViewController != null) {
            top = top.presentedViewController!!
        }
        val controller = UIActivityViewController(activityItems = listOf(text), applicationActivities = null)
        top.presentViewController(controller, animated = true, completion = null)
        return true
    }
}
