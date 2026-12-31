package tachiyomi.presentation.core.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

// Shared by the app and the core preference rows. No individual backdrop captures.
@Composable
fun Modifier.glassSkin(
    shape: Shape = RoundedCornerShape(18.dp),
    selected: Boolean = false,
    floating: Boolean = false,
): Modifier {
    val t = LocalGlassTokens.current
    val base = when {
        selected -> t.accent
        floating -> t.background
        else -> t.ink
    }
    val opacity = when {
        selected -> 0.19f
        floating -> if (t.isDark) 0.93f else 0.91f
        else -> 0.065f
    }
    val edge = if (selected) t.accent.copy(alpha = 0.52f) else t.insetStroke
    return clip(shape).drawWithCache {
        val tint = Brush.verticalGradient(
            listOf(base.copy(alpha = opacity), base.copy(alpha = opacity * 0.91f), base.copy(alpha = opacity)),
        )
        val sheen = Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = if (t.isDark) 0.09f else 0.29f),
                Color.Transparent,
                t.accent.copy(alpha = 0.05f),
            ),
        )
        onDrawBehind {
            drawRect(tint)
            drawRect(sheen)
        }
    }.border(1.dp, edge, shape)
}

@Composable
fun glassSliderColors(overArtwork: Boolean = false): androidx.compose.material3.SliderColors {
    val t = LocalGlassTokens.current
    val active = if (overArtwork) Color(0xFF89B6FF) else t.accent
    return SliderDefaults.colors(
        thumbColor = if (overArtwork) Color.White else active,
        activeTrackColor = active,
        inactiveTrackColor = if (overArtwork) Color.White.copy(alpha = 0.26f) else t.ink.copy(alpha = 0.16f),
        activeTickColor = Color.Transparent,
        inactiveTickColor = Color.Transparent,
    )
}

@Composable
fun GlassSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val state = androidx.compose.runtime.key(steps, valueRange) {
        androidx.compose.material3.rememberSliderState(value = value, steps = steps, trackRange = valueRange)
    }
    val input = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed = input.collectIsPressedAsState()
    val dragged = input.collectIsDraggedAsState()
    state.value = value
    androidx.compose.material3.Slider(
        state = state,
        onValueChange = onValueChange,
        modifier = modifier,
        onValueChangeFinished = onValueChangeFinished,
        colors = glassSliderColors(),
        interactionSource = input,
        thumb = {
            val scale = androidx.compose.animation.core.animateFloatAsState(
                if (pressed.value || dragged.value) 1.18f else 1f,
                androidx.compose.animation.core.spring(dampingRatio = 0.72f, stiffness = 700f),
                label = "glassThumbScale",
            )
            Box(
                Modifier.graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                },
            ) { GlassThumb() }
        },
    )
}

@Composable
fun GlassThumb(enabled: Boolean = true, overArtwork: Boolean = false) {
    val t = LocalGlassTokens.current
    val color = when {
        !enabled -> t.ink3
        overArtwork -> Color(0xFF89B6FF)
        else -> t.accent
    }
    Box(
        Modifier.size(22.dp).background(
            Brush.verticalGradient(listOf(androidx.compose.ui.graphics.lerp(color, Color.White, 0.42f), color)),
            CircleShape,
        ).border(1.dp, Color.White.copy(alpha = 0.82f), CircleShape),
    )
}
