package app.tfdn.lirelle.feature.reader

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * The reader's slider: a thin track and a round thumb, without the gap and the end dot of the stock one,
 * which weigh too much under a page of text. The touch target stays that of the stock slider.
 */
@Composable
internal expect fun SlimSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    onValueChangeFinished: (() -> Unit)? = null,
)
