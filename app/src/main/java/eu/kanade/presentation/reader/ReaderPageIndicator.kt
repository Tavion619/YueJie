package eu.kanade.presentation.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.glass.ContinuousRoundedCornerShape
import eu.kanade.presentation.glass.GlassDepth
import eu.kanade.presentation.glass.softGlassGlow
import eu.kanade.presentation.theme.TachiyomiPreviewTheme
import tachiyomi.presentation.core.glass.GlassTokens
import tachiyomi.presentation.core.glass.surfaceColor

@Composable
fun ReaderPageIndicator(
    currentPage: Int,
    totalPages: Int,
    modifier: Modifier = Modifier,
) {
    if (currentPage <= 0 || totalPages <= 0) return

    // Reader overlays always sit on artwork, so they use the dark glass palette
    // independent of the app theme, with no Haze dependency.
    val darkTokens = remember { GlassTokens.dark() }
    val shape = ContinuousRoundedCornerShape(50)
    val surface = darkTokens.surfaceColor(GlassDepth.DEEP)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .padding(bottom = 10.dp)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(surface.copy(alpha = 0.80f), surface.copy(alpha = 0.74f)),
                ),
                shape,
            )
            .softGlassGlow(shape = shape, strength = 0.62f, thickness = 0f, tokens = darkTokens)
            .border(1.dp, darkTokens.insetStroke, shape)
            .padding(horizontal = 12.dp, vertical = 5.dp),
    ) {
        Text(
            text = "$currentPage / $totalPages",
            color = darkTokens.ink,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.4.sp,
        )
    }
}

@PreviewLightDark
@Composable
private fun ReaderPageIndicatorPreview() {
    TachiyomiPreviewTheme {
        Surface {
            ReaderPageIndicator(currentPage = 10, totalPages = 69)
        }
    }
}
