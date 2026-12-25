package tachiyomi.presentation.core.glass

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.glass.ContinuousRoundedCornerShape
import dev.chrisbanes.haze.glass.GlassStyle

val LocalHazeState = staticCompositionLocalOf<HazeState> {
    error("LocalHazeState is not provided")
}

val LocalGlassTokens = staticCompositionLocalOf<GlassTokens> {
    GlassTokens.light()
}

/**
 * Four-step elevation scale shared by every glass surface in the app.
 *
 * Each level differs in surface opacity, rim/outline strength, specular response and
 * drop elevation so foreground controls read clearly above scrolling card lists, while
 * low-level chips and icon buttons stay quiet and attached to their container.
 */
enum class GlassDepth(
    val cornerDp: Float,
    val paddingDp: Float,
    val shadowRadiusDp: Float,
    val shadowYDp: Float,
    val tintAlpha: Float,
    val glowStrength: Float,
    val surfaceAlphaLight: Float,
    val surfaceAlphaDark: Float,
    val rimLight: Float,
    val rimDark: Float,
    val outlineLight: Float,
    val outlineDark: Float,
    val specular: Float,
    val ambient: Float,
    val elevationDp: Float,
    val thickness: Float,
) {
    HERO(
        cornerDp = 28f, paddingDp = 24f, shadowRadiusDp = 22f, shadowYDp = 14f,
        tintAlpha = 0.010f, glowStrength = 1.10f,
        surfaceAlphaLight = 0.94f, surfaceAlphaDark = 0.95f,
        rimLight = 1.00f, rimDark = 0.58f,
        outlineLight = 0.18f, outlineDark = 0.50f,
        specular = 0.80f, ambient = 0.30f, elevationDp = 18f, thickness = 0.90f,
    ),
    DEEP(
        cornerDp = 24f, paddingDp = 20f, shadowRadiusDp = 18f, shadowYDp = 12f,
        tintAlpha = 0.007f, glowStrength = 0.95f,
        surfaceAlphaLight = 0.80f, surfaceAlphaDark = 0.85f,
        rimLight = 0.90f, rimDark = 0.48f,
        outlineLight = 0.14f, outlineDark = 0.42f,
        specular = 0.66f, ambient = 0.24f, elevationDp = 10f, thickness = 0.55f,
    ),
    STANDARD(
        cornerDp = 22f, paddingDp = 18f, shadowRadiusDp = 16f, shadowYDp = 10f,
        tintAlpha = 0.005f, glowStrength = 0.78f,
        surfaceAlphaLight = 0.62f, surfaceAlphaDark = 0.70f,
        rimLight = 0.74f, rimDark = 0.38f,
        outlineLight = 0.10f, outlineDark = 0.34f,
        specular = 0.54f, ambient = 0.18f, elevationDp = 0f, thickness = 0.25f,
    ),
    COMPACT(
        cornerDp = 20f, paddingDp = 16f, shadowRadiusDp = 12f, shadowYDp = 7f,
        tintAlpha = 0.003f, glowStrength = 0.55f,
        surfaceAlphaLight = 0.44f, surfaceAlphaDark = 0.52f,
        rimLight = 0.52f, rimDark = 0.26f,
        outlineLight = 0.07f, outlineDark = 0.24f,
        specular = 0.38f, ambient = 0.10f, elevationDp = 0f, thickness = 0f,
    ),
    ;

    val shape: ContinuousRoundedCornerShape
        get() = ContinuousRoundedCornerShape(cornerDp.dp)
}

data class GlassTokens(
    val isDark: Boolean,
    val background: Color,
    val auroraBlue: Color,
    val auroraMint: Color,
    val auroraAmber: Color,
    val auroraViolet: Color,
    val accent: Color,
    val accentSoft: Color,
    val mint: Color,
    val violet: Color,
    val amber: Color,
    val rose: Color,
    val ink: Color,
    val ink2: Color,
    val ink3: Color,
    val glassTint: Color,
    val inset: Color,
    val insetStrong: Color,
    val insetStroke: Color,
    val divider: Color,
    val primaryFrom: Color,
    val primaryTo: Color,
    val scrim: Color,
) {
    companion object {
        fun light(accent: Color = Color(0xFF2C63FF)) = GlassTokens(
            isDark = false,
            background = Color(0xFFEEF3FB),
            auroraBlue = Color(0xFF6B9BFF).copy(alpha = 0.34f),
            auroraMint = Color(0xFF26C4B0).copy(alpha = 0.24f),
            auroraAmber = Color(0xFFFAA85E).copy(alpha = 0.20f),
            auroraViolet = Color(0xFF8E70FF).copy(alpha = 0.22f),
            accent = accent,
            accentSoft = accent.copy(alpha = 0.12f),
            mint = Color(0xFF12A594),
            violet = Color(0xFF7A5AF8),
            amber = Color(0xFFE08A2E),
            rose = Color(0xFFE5484D),
            ink = Color(0xFF0C1424),
            ink2 = Color(0xFF3E4B62),
            // Deepened for WCAG AA (>= 4.5:1) on the light glass background (was #7D89A1 ≈ 3.15:1).
            ink3 = Color(0xFF5B6880),
            glassTint = Color.White,
            inset = Color.White.copy(alpha = 0.46f),
            insetStrong = Color.White.copy(alpha = 0.66f),
            insetStroke = Color.White.copy(alpha = 0.55f),
            divider = Color(0xFF0C1424).copy(alpha = 0.08f),
            primaryFrom = Color(0xFF6B98FF),
            primaryTo = accent,
            scrim = Color(0xFF080E1C).copy(alpha = 0.32f),
        )

        fun dark(
            accent: Color = Color(0xFF5C8BFF),
            amoled: Boolean = false,
        ) = GlassTokens(
            isDark = true,
            background = if (amoled) Color.Black else Color(0xFF0A0E17),
            auroraBlue = if (amoled) Color.Transparent else Color(0xFF2E56DC).copy(alpha = 0.45f),
            auroraMint = if (amoled) Color.Transparent else Color(0xFF10968A).copy(alpha = 0.30f),
            auroraAmber = if (amoled) Color.Transparent else Color(0xFFBE6E28).copy(alpha = 0.22f),
            auroraViolet = if (amoled) Color.Transparent else Color(0xFF6E50E6).copy(alpha = 0.30f),
            accent = accent,
            accentSoft = accent.copy(alpha = 0.18f),
            mint = Color(0xFF38C9B8),
            violet = Color(0xFFA48BFF),
            amber = Color(0xFFF0A552),
            rose = Color(0xFFFF6E73),
            ink = Color(0xFFEEF3FC),
            ink2 = Color(0xFFB4C0D6),
            ink3 = Color(0xFF8291AB),
            glassTint = Color.White,
            inset = if (amoled) Color.White.copy(alpha = 0.06f) else Color(0xFF0A1020).copy(alpha = 0.42f),
            insetStrong = if (amoled) Color.White.copy(alpha = 0.10f) else Color(0xFF080E1C).copy(alpha = 0.62f),
            insetStroke = Color.White.copy(alpha = 0.10f),
            divider = Color(0xFFDCE8FF).copy(alpha = 0.09f),
            primaryFrom = Color(0xFF7BA2FF),
            primaryTo = Color(0xFF2C63FF),
            scrim = Color.Black.copy(alpha = 0.50f),
        )
    }
}

/** Elevation-coded body color, shared by Haze glass and lightweight non-Haze surfaces. */
fun GlassTokens.surfaceColor(depth: GlassDepth, backdrop: Color? = null): Color {
    val baseSurface = if (isDark) {
        if (background == Color.Black) Color(0xFF0F1624) else Color(0xFF111A2B)
    } else {
        Color(0xFFF8FBFF)
    }
    val surfaceAlpha = if (isDark) depth.surfaceAlphaDark else depth.surfaceAlphaLight
    return backdrop ?: baseSurface.copy(alpha = surfaceAlpha)
}

fun GlassTokens.glassStyle(depth: GlassDepth, active: Boolean = false, backdrop: Color? = null): GlassStyle {
    val tintBoost = if (active) 1.35f else 1f
    val rim = if (isDark) depth.rimDark else depth.rimLight
    val outline = if (isDark) depth.outlineDark else depth.outlineLight
    return GlassStyle.regular.then {
        shape(depth.shape)
        tint(glassTint.copy(alpha = (depth.tintAlpha * tintBoost).coerceIn(0f, 1f)))
        specularIntensity((depth.specular + if (active) 0.14f else 0f).coerceAtMost(1f))
        rimHighlight((rim + if (active) 0.08f else 0f).coerceAtMost(1f), 1.2.dp, 0f)
        edgeOutline(
            if (isDark) Color.White.copy(alpha = outline * 0.55f) else Color.Black.copy(alpha = outline),
            0.8.dp,
            0.42f,
        )
        ambientResponse(depth.ambient + if (active) 0.06f else 0f)
        lightPosition(Alignment.TopCenter)
        // Elevation-coded body: higher surfaces are progressively more opaque so they
        // visually separate from scrolling content underneath without extra blur passes.
        backgroundColor(surfaceColor(depth, backdrop))
    }
}

@Composable
fun GlassAuroraBackground(
    modifier: Modifier = Modifier,
    tokens: GlassTokens = LocalGlassTokens.current,
) {
    Canvas(modifier) {
        drawRect(tokens.background)
        val w = size.width
        val h = size.height
        drawRadialBlob(Offset(w * 0.08f, h * 0.04f), w * 0.85f, tokens.auroraBlue)
        drawRadialBlob(Offset(w * 0.96f, h * 0.16f), w * 0.90f, tokens.auroraMint)
        drawRadialBlob(Offset(w * 0.14f, h * 0.96f), w * 0.88f, tokens.auroraAmber)
        drawRadialBlob(Offset(w * 0.86f, h * 0.90f), w * 0.82f, tokens.auroraViolet)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawRadialBlob(
    center: Offset,
    radius: Float,
    color: Color,
) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(color, color.copy(alpha = 0f)),
            center = center,
            radius = radius,
        ),
        center = center,
        radius = radius,
    )
}

internal val SupportsFullGlass = Build.VERSION.SDK_INT >= 31
