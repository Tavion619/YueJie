package eu.kanade.presentation.glass

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import tachiyomi.presentation.core.glass.GlassAuroraBackground as CoreGlassAuroraBackground
import tachiyomi.presentation.core.glass.GlassTokens as CoreGlassTokens
import tachiyomi.presentation.core.glass.LocalGlassTokens as CoreLocalGlassTokens
import tachiyomi.presentation.core.glass.LocalHazeState as CoreLocalHazeState
import tachiyomi.presentation.core.glass.glassStyle as coreGlassStyle
import tachiyomi.presentation.core.glass.surfaceColor as coreSurfaceColor

typealias GlassTokens = CoreGlassTokens
typealias GlassDepth = tachiyomi.presentation.core.glass.GlassDepth

val LocalHazeState: androidx.compose.runtime.ProvidableCompositionLocal<dev.chrisbanes.haze.HazeState>
    get() = CoreLocalHazeState

val LocalGlassTokens: androidx.compose.runtime.ProvidableCompositionLocal<GlassTokens>
    get() = CoreLocalGlassTokens

@Composable
fun GlassAuroraBackground(modifier: Modifier = Modifier, tokens: GlassTokens = LocalGlassTokens.current) {
    CoreGlassAuroraBackground(modifier = modifier, tokens = tokens)
}

fun GlassTokens.glassStyle(
    depth: GlassDepth,
    active: Boolean = false,
    backdrop: androidx.compose.ui.graphics.Color? = null,
): dev.chrisbanes.haze.glass.GlassStyle = coreGlassStyle(depth, active, backdrop)

fun GlassTokens.surfaceColor(
    depth: GlassDepth,
    backdrop: androidx.compose.ui.graphics.Color? = null,
): androidx.compose.ui.graphics.Color = coreSurfaceColor(depth, backdrop)
