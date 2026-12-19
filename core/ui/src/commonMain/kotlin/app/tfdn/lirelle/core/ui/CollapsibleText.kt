package app.tfdn.lirelle.core.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import app.tfdn.lirelle.core.designsystem.SingleLineLabel
import app.tfdn.lirelle.core.ui.resources.Res
import app.tfdn.lirelle.core.ui.resources.text_less
import app.tfdn.lirelle.core.ui.resources.text_more

/**
 * Server text that may contain HTML, as simply formatted text: paragraphs and emphasis are
 * kept, nothing is executed, and links are shown but not followed.
 */
expect fun simpleTextOf(html: String): AnnotatedString

/** [html] cut to [collapsedLines] lines, with a button to open it when it is longer. */
@Composable
fun CollapsibleText(html: String, modifier: Modifier = Modifier, collapsedLines: Int = 5) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var isCut by remember { mutableStateOf(false) }
    val text = remember(html) { simpleTextOf(html) }
    Column(modifier = modifier) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = if (expanded) Int.MAX_VALUE else collapsedLines,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!expanded) isCut = it.hasVisualOverflow },
        )
        if (isCut || expanded) {
            TextButton(onClick = { expanded = !expanded }) {
                SingleLineLabel(stringResource(if (expanded) Res.string.text_less else Res.string.text_more))
            }
        }
    }
}
