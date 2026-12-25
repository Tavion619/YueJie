package eu.kanade.presentation.theme

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.LocalHazePerformanceMode
import dev.chrisbanes.haze.glass.hazeGlassContainer
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import eu.kanade.domain.ui.model.AppTheme
import eu.kanade.presentation.glass.GlassAuroraBackground
import eu.kanade.presentation.glass.GlassTokens
import eu.kanade.presentation.glass.LocalGlassTokens
import eu.kanade.presentation.glass.LocalHazeState
import eu.kanade.presentation.theme.colorscheme.BaseColorScheme
import eu.kanade.presentation.theme.colorscheme.CatppuccinColorScheme
import eu.kanade.presentation.theme.colorscheme.GreenAppleColorScheme
import eu.kanade.presentation.theme.colorscheme.LavenderColorScheme
import eu.kanade.presentation.theme.colorscheme.MidnightDuskColorScheme
import eu.kanade.presentation.theme.colorscheme.MonetColorScheme
import eu.kanade.presentation.theme.colorscheme.MonochromeColorScheme
import eu.kanade.presentation.theme.colorscheme.NordColorScheme
import eu.kanade.presentation.theme.colorscheme.StrawberryColorScheme
import eu.kanade.presentation.theme.colorscheme.TachiyomiColorScheme
import eu.kanade.presentation.theme.colorscheme.TakoColorScheme
import eu.kanade.presentation.theme.colorscheme.TealTurqoiseColorScheme
import eu.kanade.presentation.theme.colorscheme.TidalWaveColorScheme
import eu.kanade.presentation.theme.colorscheme.TokyoNightColorScheme
import eu.kanade.presentation.theme.colorscheme.YinYangColorScheme
import eu.kanade.presentation.theme.colorscheme.YotsubaColorScheme
import mihon.app.di.appGraph

@Composable
fun TachiyomiTheme(
    appTheme: AppTheme? = null,
    amoled: Boolean? = null,
    aurora: Boolean = true,
    glassContainer: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val uiPreferences = remember { context.appGraph.uiPreferences }
    BaseTachiyomiTheme(
        appTheme = appTheme ?: uiPreferences.appTheme.get(),
        isAmoled = amoled ?: uiPreferences.themeDarkAmoled.get(),
        aurora = aurora,
        glassContainer = glassContainer,
        content = content,
    )
}

@Composable
fun TachiyomiPreviewTheme(
    appTheme: AppTheme = AppTheme.DEFAULT,
    isAmoled: Boolean = false,
    content: @Composable () -> Unit,
) = BaseTachiyomiTheme(appTheme, isAmoled, aurora = true, glassContainer = true, content = content)

@Composable
private fun BaseTachiyomiTheme(
    appTheme: AppTheme,
    isAmoled: Boolean,
    aurora: Boolean,
    glassContainer: Boolean,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val isDark = isSystemInDarkTheme()
    val hazeState = rememberHazeState()
    val glassTokens = remember(appTheme, isDark, isAmoled) {
        val scheme = getThemeColorScheme(context, appTheme, isDark, isAmoled)
        val dark = scheme.surface.luminance() < 0.5f
        // The liquid-glass design is anchored on the Tachiyomi blue accent regardless of theme presets.
        val accent = if (dark) Color(0xFF5C8BFF) else Color(0xFF2C63FF)
        if (dark) GlassTokens.dark(accent, amoled = isAmoled) else GlassTokens.light(accent)
    }
    val baseTypography = MaterialTheme.typography
    val glassTypography = remember(baseTypography) {
        baseTypography.copy(
            headlineSmall = baseTypography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
            titleLarge = baseTypography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
            titleMedium = baseTypography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        )
    }
    val amoledAurora = aurora && !(glassTokens.isDark && isAmoled)
    MaterialExpressiveTheme(
        colorScheme = remember(appTheme, isDark, isAmoled, glassTokens) {
            val base = getThemeColorScheme(
                context = context,
                appTheme = appTheme,
                isDark = isDark,
                isAmoled = isAmoled,
            )
            val t = glassTokens
            base.copy(
                primary = t.accent,
                onPrimary = Color.White,
                primaryContainer = t.accent,
                onPrimaryContainer = Color.White,
                secondary = t.mint,
                onSecondary = Color.White,
                secondaryContainer = t.mint.copy(alpha = 0.18f),
                onSecondaryContainer = t.mint,
                tertiary = t.violet,
                onTertiary = Color.White,
                background = Color.Transparent,
                onBackground = t.ink,
                surface = t.insetStrong.copy(alpha = if (t.isDark) 0.80f else 0.72f),
                onSurface = t.ink,
                surfaceVariant = t.insetStrong,
                onSurfaceVariant = t.ink2,
                outline = t.ink3.copy(alpha = 0.5f),
                outlineVariant = t.divider,
                error = t.rose,
                onError = Color.White,
            )
        },
        shapes = GlassShapes,
        typography = glassTypography,
    ) {
        CompositionLocalProvider(
            LocalHazeState provides hazeState,
            LocalGlassTokens provides glassTokens,
            // Fixed glass quality: Adaptive switches Haze's sampling resolution during
            // screen transitions, rebuilding glass layers mid-slide and leaving a one-frame
            // empty glass-card outline before the card content lands.
            LocalHazePerformanceMode provides HazePerformanceMode.Balanced,
        ) {
            Box(Modifier.fillMaxSize()) {
                if (amoledAurora) {
                    GlassAuroraBackground(
                        modifier = Modifier
                            .fillMaxSize()
                            .hazeSource(hazeState),
                        tokens = glassTokens,
                    )
                }
                // Nested themes (theme previews, reader overlays) opt out of the Haze
                // container: a second container inside the main one renders a black
                // backdrop over the embedded content instead of a blurred backdrop.
                if (glassContainer) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .hazeGlassContainer(),
                    ) { content() }
                } else {
                    content()
                }
            }
        }
    }
}

/** Unified corner scale so legacy Material3 surfaces match the liquid-glass language. */
private val GlassShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private fun getThemeColorScheme(
    context: Context,
    appTheme: AppTheme,
    isDark: Boolean,
    isAmoled: Boolean,
): ColorScheme {
    val colorScheme = if (appTheme == AppTheme.MONET) {
        MonetColorScheme(context)
    } else {
        colorSchemes.getOrDefault(appTheme, TachiyomiColorScheme)
    }
    return colorScheme.getColorScheme(
        isDark = isDark,
        isAmoled = isAmoled,
        overrideDarkSurfaceContainers = appTheme != AppTheme.MONET,
    )
}

private val colorSchemes: Map<AppTheme, BaseColorScheme> = mapOf(
    AppTheme.DEFAULT to TachiyomiColorScheme,
    AppTheme.CATPPUCCIN to CatppuccinColorScheme,
    AppTheme.TOKYONIGHT to TokyoNightColorScheme,
    AppTheme.GREEN_APPLE to GreenAppleColorScheme,
    AppTheme.LAVENDER to LavenderColorScheme,
    AppTheme.MIDNIGHT_DUSK to MidnightDuskColorScheme,
    AppTheme.MONOCHROME to MonochromeColorScheme,
    AppTheme.NORD to NordColorScheme,
    AppTheme.STRAWBERRY_DAIQUIRI to StrawberryColorScheme,
    AppTheme.TAKO to TakoColorScheme,
    AppTheme.TEALTURQUOISE to TealTurqoiseColorScheme,
    AppTheme.TIDAL_WAVE to TidalWaveColorScheme,
    AppTheme.YINYANG to YinYangColorScheme,
    AppTheme.YOTSUBA to YotsubaColorScheme,
)
