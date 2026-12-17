package app.tfdn.lirelle.ios

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.ios.resources.Res
import app.tfdn.lirelle.ios.resources.app_name
import app.tfdn.lirelle.ios.resources.poc_badge
import app.tfdn.lirelle.ios.resources.poc_subtitle
import org.jetbrains.compose.resources.stringResource

private val LirelleGround = Color(0xFFFBF8F1)
private val LirelleInk = Color(0xFF1B1E2E)
private val LirellePrimary = Color(0xFF1F2A55)
private val LirelleAccent = Color(0xFFF2B544)

private val ScreenPadding = 24.dp
private val SectionGap = 16.dp
private val BadgeRadius = 12.dp
private val BadgeHorizontalPadding = 14.dp
private val BadgeVerticalPadding = 8.dp

private val LirelleLightColors = lightColorScheme(
    primary = LirellePrimary,
    secondary = LirelleAccent,
    background = LirelleGround,
    surface = LirelleGround,
    onBackground = LirelleInk,
    onSurface = LirelleInk,
)

@Composable
fun LirelleIosApp() {
    MaterialTheme(colorScheme = LirelleLightColors) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = LirelleGround,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(ScreenPadding),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(SectionGap),
                ) {
                    Text(
                        text = stringResource(Res.string.app_name),
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.Bold,
                        color = LirellePrimary,
                    )
                    Text(
                        text = stringResource(Res.string.poc_subtitle),
                        style = MaterialTheme.typography.bodyLarge,
                        color = LirelleInk,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = stringResource(Res.string.poc_badge),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = LirellePrimary,
                        modifier = Modifier
                            .background(LirelleAccent, RoundedCornerShape(BadgeRadius))
                            .padding(
                                horizontal = BadgeHorizontalPadding,
                                vertical = BadgeVerticalPadding,
                            ),
                    )
                }
            }
        }
    }
}
