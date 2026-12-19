package app.tfdn.lirelle.feature.reader.text

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import dev.zacsweers.metro.Inject

internal class DeviceTextActions @Inject constructor(
    private val context: Context,
) : TextActions {

    override fun available(): List<TextAction> = buildList {
        if (answers(Intent(Intent.ACTION_TRANSLATE))) add(TextAction.Translate)
        if (answers(Intent(Intent.ACTION_DEFINE))) add(TextAction.Define)
        add(TextAction.Copy)
        add(TextAction.Share)
        add(TextAction.SearchWeb)
        addAll(textProcessors())
    }

    override fun perform(action: TextAction, text: String): Boolean {
        val cut = cutSelectedText(text)
        return when (action) {
            TextAction.Copy -> copy(cut)
            TextAction.Translate -> start(Intent(Intent.ACTION_TRANSLATE).putExtra(Intent.EXTRA_TEXT, cut))
            TextAction.Define -> start(Intent(Intent.ACTION_DEFINE).putExtra(Intent.EXTRA_TEXT, cut))
            TextAction.Share -> start(Intent.createChooser(send(cut), null))
            TextAction.SearchWeb -> start(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, cut))
            is TextAction.App -> start(process(action, cut))
        }
    }

    private fun send(text: String) = Intent(Intent.ACTION_SEND)
        .setType(PLAIN_TEXT)
        .putExtra(Intent.EXTRA_TEXT, text)

    private fun process(app: TextAction.App, text: String) = Intent(Intent.ACTION_PROCESS_TEXT)
        .setType(PLAIN_TEXT)
        .setClassName(app.packageName, app.activityName)
        .putExtra(Intent.EXTRA_PROCESS_TEXT, text)
        .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)

    private fun copy(text: String): Boolean {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return false
        clipboard.setPrimaryClip(ClipData.newPlainText(null, text))
        return true
    }

    private fun start(intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

    private fun query(intent: Intent): List<ResolveInfo> =
        context.packageManager.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))

    private fun answers(intent: Intent) = query(intent).isNotEmpty()

    private fun textProcessors(): List<TextAction.App> =
        query(Intent(Intent.ACTION_PROCESS_TEXT).setType(PLAIN_TEXT))
            .filter { it.activityInfo.packageName != context.packageName }
            .map {
                TextAction.App(
                    label = it.loadLabel(context.packageManager).toString(),
                    packageName = it.activityInfo.packageName,
                    activityName = it.activityInfo.name,
                )
            }
            .sortedBy { it.label.lowercase() }

    private companion object {
        const val PLAIN_TEXT = "text/plain"
    }
}
