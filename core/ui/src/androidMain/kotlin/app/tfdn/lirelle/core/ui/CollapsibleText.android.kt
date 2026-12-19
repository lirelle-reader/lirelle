package app.tfdn.lirelle.core.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.fromHtml

actual fun simpleTextOf(html: String): AnnotatedString =
    AnnotatedString.fromHtml(html.trim(), linkInteractionListener = LinkInteractionListener { })
