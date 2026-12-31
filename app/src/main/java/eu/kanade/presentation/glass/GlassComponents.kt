package eu.kanade.presentation.glass

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.glass.ContinuousRoundedCornerShape
import dev.chrisbanes.haze.glass.GlassMemberTransition
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.hazeGlass
import dev.chrisbanes.haze.glass.hazeGlassContainer
import kotlin.math.roundToInt

private val GlassPressSpring = spring<Float>(stiffness = 620f, dampingRatio = 0.72f)
private val GlassLensSpring = spring<Float>(stiffness = 620f, dampingRatio = 0.40f)
private val GlassThumbSizeSpring = spring<Dp>(stiffness = 680f, dampingRatio = 0.42f)

/**
 * Soft fade drawn behind the floating app bars. Scrolled list content dissolves under the
 * transparent header instead of colliding with the title and action buttons. Apply before
 * `statusBarsPadding()` so the scrim covers the status bar area as well.
 */
@Composable
fun Modifier.topHeaderScrim(tokens: GlassTokens = LocalGlassTokens.current): Modifier {
    val background = tokens.background
    // Smoothstep alpha curve: the fade starts gently and reaches zero with zero slope,
    // avoiding the visible horizontal seam created by a short linear tail.
    val fadeStart = 0.28f
    val colors = listOf(0f, 0.20f, 0.28f, 0.36f, 0.46f, 0.56f, 0.66f, 0.76f, 0.86f, 0.94f, 1f)
        .map { fraction ->
            val t = ((fraction - fadeStart) / (1f - fadeStart)).coerceIn(0f, 1f)
            val smooth = t * t * (3f - 2f * t)
            background.copy(alpha = 1f - smooth)
        }
    return drawWithCache {
        val brush = Brush.verticalGradient(colors, endY = size.height)
        onDrawBehind { if (size.height > 0f) drawRect(brush) }
    }
}

/**
 * Soft diffused-light overlay ("柔光") that gives glass surfaces their luminous material feel:
 * a gentle top light wash, a soft corner bloom and a fine gradient rim stroke.
 */
@Composable
fun Modifier.softGlassGlow(
    shape: Shape,
    strength: Float = 1f,
    thickness: Float = 0f,
    tokens: GlassTokens = LocalGlassTokens.current,
): Modifier {
    val dark = tokens.isDark
    return drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val w = size.width
        val h = size.height
        val highlight = strength.coerceIn(0f, 1.1f)
        // Elevation is painted directly inside the cached draw block (two offset outline
        // passes + lower-edge shading) instead of Modifier.shadow, so sliding glass cards
        // never allocate or invalidate RenderNode shadow masks mid-transition.
        val shadowInset = 3f * thickness * density
        val shadowOutline = if (thickness > 0f && w > shadowInset * 2 && h > shadowInset * 2) {
            shape.createOutline(
                androidx.compose.ui.geometry.Size(w - shadowInset * 2, h - shadowInset * 2),
                layoutDirection,
                this,
            )
        } else {
            null
        }
        // Fade the simulated elevation to transparent at the outline's bottom edge;
        // two flat offset outlines left a 1px hard shadow line just below every card.
        val shadowBrush = if (thickness > 0f) {
            val shadowColor = if (dark) Color.Black else Color(0xFF1B2B4B)
            Brush.verticalGradient(
                0f to shadowColor.copy(alpha = (if (dark) 0.30f else 0.14f) * thickness),
                0.72f to shadowColor.copy(alpha = (if (dark) 0.16f else 0.07f) * thickness),
                1f to Color.Transparent,
                startY = 0f,
                endY = h,
            )
        } else {
            null
        }
        // Smoothstep both the lower shading and the top wash so neither has a slope
        // discontinuity at the middle of a glass card (which reads as a faint band).
        val shade = if (thickness > 0f) {
            val shadeAlpha = (if (dark) 0.28f else 0.10f) * highlight * thickness
            val shadeStops = (0..6).map { step ->
                val p = step / 6f
                val smooth = p * p * (3f - 2f * p)
                (0.55f + 0.45f * p) to Color.Black.copy(alpha = shadeAlpha * smooth)
            }
            Brush.verticalGradient(*shadeStops.toTypedArray(), startY = 0f, endY = h)
        } else {
            null
        }
        val wash = Brush.verticalGradient(
            0f to Color.White.copy(alpha = (if (dark) 0.26f else 0.56f) * highlight),
            0.26f to Color.White.copy(alpha = (if (dark) 0.09f else 0.20f) * highlight),
            0.60f to Color.White.copy(alpha = (if (dark) 0.02f else 0.04f) * highlight),
            0.82f to Color.Transparent,
            1f to Color.Transparent,
            startY = 0f,
            endY = h,
        )
        val bloom = Brush.radialGradient(
            0f to Color.White.copy(alpha = (if (dark) 0.20f else 0.40f) * highlight),
            1f to Color.Transparent,
            center = Offset(w * 0.14f, h * 0.02f),
            radius = w * 0.92f,
        )
        val rim = Brush.verticalGradient(
            0f to Color.White.copy(alpha = ((if (dark) 0.50f else 0.92f) * strength).coerceAtMost(1f)),
            0.42f to Color.White.copy(alpha = ((if (dark) 0.08f else 0.24f) * strength).coerceAtMost(1f)),
            1f to Color.White.copy(alpha = ((if (dark) 0.16f else 0.36f) * strength).coerceAtMost(1f)),
            startY = 0f,
            endY = h,
        )
        val rimStroke = Stroke(width = 1.dp.toPx())
        onDrawBehind {
            if (shadowOutline != null && shadowBrush != null) {
                translate(0f, 5f * thickness * density) {
                    drawOutline(shadowOutline, shadowBrush)
                }
            }
            if (shade != null) drawOutline(outline, shade)
            drawOutline(outline, wash)
            drawOutline(outline, bloom)
            drawOutline(outline, rim, style = rimStroke)
        }
    }
}

/**
 * Solid frosted panel used inside separate windows (dialogs/sheets) where Haze cannot sample the page behind.
 */
@Composable
fun Modifier.glassPanel(
    shape: Shape = ContinuousRoundedCornerShape(28.dp),
    depth: GlassDepth = GlassDepth.HERO,
    alpha: Float = 1f,
): Modifier {
    val tokens = LocalGlassTokens.current
    val base = if (tokens.isDark) Color(0xFF141C2C) else Color(0xFFF3F6FC)
    val borderColor = if (tokens.isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.85f)
    return this
        .shadow(
            elevation = depth.shadowRadiusDp.dp,
            shape = shape,
            ambientColor = Color.Black.copy(alpha = 0.12f),
            spotColor = Color.Black.copy(alpha = 0.14f),
        )
        .clip(shape)
        .background(
            Brush.verticalGradient(
                listOf(base.copy(alpha = 0.94f * alpha), base.copy(alpha = 0.88f * alpha)),
            ),
            shape,
        )
        .softGlassGlow(shape, strength = 0.52f)
        .border(1.dp, borderColor, shape)
}

// Reader overlays are always dark glass over the artwork, independent of the app theme.
private fun darkReaderGlassStyle(shape: ContinuousRoundedCornerShape, active: Boolean = false): GlassStyle =
    GlassStyle.regular.then {
        shape(shape)
        tint(Color.White.copy(alpha = if (active) 0.02f else 0.002f))
        specularIntensity(if (active) 0.5f else 0.38f)
        rimHighlight(0.42f, 1.dp, 0f)
        edgeOutline(Color.White.copy(alpha = if (active) 0.34f else 0.22f), 1.dp, 0.5f)
        ambientResponse(0.18f)
        backgroundColor(Color(0xFF25324B).copy(alpha = if (active) 0.96f else 0.90f))
        lightPosition(Alignment.TopCenter)
    }

@Composable
fun DarkGlassSurface(
    modifier: Modifier = Modifier,
    shape: ContinuousRoundedCornerShape = ContinuousRoundedCornerShape(22.dp),
    active: Boolean = false,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit,
) {
    val hazeState = LocalHazeState.current
    val style = remember(shape, active) { darkReaderGlassStyle(shape, active) }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, GlassPressSpring, label = "darkGlassPress")
    val clickModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            role = Role.Button,
            onClick = onClick,
        )
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(if (!enabled) Modifier.graphicsLayer { alpha = 0.45f } else Modifier)
            .clip(shape)
            .background(Color(0xFF1C273C).copy(alpha = if (active) 0.95f else 0.88f))
            // Do not let Haze animate the glass member independently while the page slides:
            // the glass must travel with its content, otherwise the first transition frame
            // shows a material-only shape detached from the card/button.
            .hazeGlass(
                input = HazeInput.Sources(hazeState),
                style = style,
                memberTransition = GlassMemberTransition.None,
            )
            .softGlassGlow(shape = shape, strength = if (active) 0.85f else 0.7f)
            .then(clickModifier),
        contentAlignment = contentAlignment,
        content = content,
    )
}

@Composable
fun DarkGlassIconButton(
    icon: ImageVector,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    active: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val shape = remember { ContinuousRoundedCornerShape(50) }
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            // The clickable lives on the 48dp container so the touch target meets the
            // minimum size while the visual surface stays at `size`.
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        DarkGlassSurface(
            modifier = Modifier.size(size),
            shape = shape,
            active = active,
            enabled = enabled,
            onClick = null,
            interactionSource = interactionSource,
        ) {
            Icon(
                icon,
                contentDescription,
                tint = Color.White,
                modifier = Modifier.size(size * 0.46f),
            )
        }
    }
}

@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    depth: GlassDepth = GlassDepth.STANDARD,
    active: Boolean = false,
    shape: ContinuousRoundedCornerShape = depth.shape,
    backdrop: Color? = null,
    // Opaque-ish base drawn under the glass, for surfaces floating over scrollable content.
    fill: Color? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable BoxScope.() -> Unit,
) {
    val hazeState = LocalHazeState.current
    val tokens = LocalGlassTokens.current
    val pressed by interactionSource.collectIsPressedAsState()
    // Press is an optical state as well as a geometric one: the existing rim, tint and
    // specular response brighten in place, without changing the surface's measured size.
    val style = remember(depth, active || pressed, tokens, shape, backdrop) {
        tokens.glassStyle(depth, active || pressed, backdrop).then { this.shape(shape) }
    }
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, GlassPressSpring, label = "glassPress")
    val glowStrength by animateFloatAsState(
        targetValue = depth.glowStrength + if (pressed) 0.12f else 0f,
        animationSpec = GlassPressSpring,
        label = "glassPressGlow",
    )
    val interaction = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            role = Role.Button,
            onClick = onClick,
        )
    } else {
        Modifier
    }
    // Only elevated DEEP/HERO surfaces participate in Haze refraction. Low-level chips,
    // icon buttons and inline controls keep the same elevation-coded body + soft glass
    // glow without registering a separate Haze layer, cutting per-frame glass
    // reclustering across the three always-composed home tabs.
    val useHaze = depth == GlassDepth.DEEP || depth == GlassDepth.HERO || active || backdrop != null
    val body = if (useHaze) {
        // Glass members always travel with their own page content. Leaving the Haze
        // default (`MatchedGeometry`) in place made the material shapes run their own
        // enter/exit animation, detached from the screen slide, which is what showed up
        // as empty glass-card outlines and flickering cards/buttons during transitions.
        Modifier.hazeGlass(
            input = HazeInput.Sources(hazeState),
            style = style,
            memberTransition = GlassMemberTransition.None,
        )
    } else {
        Modifier.background(tokens.surfaceColor(depth, fill), shape)
    }
    Box(
        modifier = modifier
            // Only interactive surfaces need a press-scale RenderNode; static cards skip it.
            .then(
                if (onClick != null) {
                    Modifier.graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                } else {
                    Modifier
                },
            )
            .then(if (!enabled) Modifier.graphicsLayer { alpha = 0.45f } else Modifier)
            .then(if (fill != null && useHaze) Modifier.background(fill, shape) else Modifier)
            .then(body)
            .softGlassGlow(
                shape = shape,
                strength = glowStrength,
                thickness = depth.thickness,
            )
            .then(interaction),
        content = content,
    )
}

@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    accent: Boolean = false,
    active: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val tokens = LocalGlassTokens.current
    val shape = remember { ContinuousRoundedCornerShape(50) }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, GlassPressSpring, label = "glassIconPress")
    Box(
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            // The clickable lives on the 48dp container so the touch target meets the
            // minimum size while the visual surface stays at `size`.
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.45f
            },
        contentAlignment = Alignment.Center,
    ) {
        if (accent) {
            Box(
                modifier = Modifier
                    .size(size)
                    .shadow(
                        10.dp,
                        shape,
                        ambientColor = tokens.accent.copy(alpha = 0.45f),
                        spotColor = tokens.accent.copy(alpha = 0.35f),
                    )
                    .clip(shape)
                    .background(Brush.verticalGradient(listOf(tokens.primaryFrom, tokens.primaryTo))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription, tint = Color.White, modifier = Modifier.size(size * 0.48f))
            }
        } else {
            GlassSurface(
                modifier = Modifier.size(size),
                depth = GlassDepth.COMPACT,
                active = active,
                shape = shape,
                fill = tokens.background.copy(alpha = 0.72f),
                enabled = enabled,
                onClick = null,
                interactionSource = interactionSource,
            ) {
                Icon(
                    icon,
                    contentDescription,
                    tint = if (active) tokens.accent else tokens.ink,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(size * 0.48f),
                )
            }
        }
    }
}

@Composable
fun GlassButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    variant: GlassButtonVariant = GlassButtonVariant.PRIMARY,
    enabled: Boolean = true,
    fillWidth: Boolean = false,
    onClick: () -> Unit,
) {
    val tokens = LocalGlassTokens.current
    val shape = remember { ContinuousRoundedCornerShape(18.dp) }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, GlassPressSpring, label = "glassBtnPress")
    val modifierBase = modifier
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            alpha = if (enabled) 1f else 0.45f
        }
        .height(48.dp)
        .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
        .clip(shape)
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            role = Role.Button,
            onClick = onClick,
        )
    val background = when (variant) {
        GlassButtonVariant.PRIMARY -> Brush.verticalGradient(listOf(tokens.primaryFrom, tokens.primaryTo))
        GlassButtonVariant.GLASS -> Brush.verticalGradient(
            listOf(tokens.glassTint.copy(alpha = 0.60f), tokens.glassTint.copy(alpha = 0.28f)),
        )
        GlassButtonVariant.DANGER -> Brush.verticalGradient(
            listOf(tokens.rose.copy(alpha = 0.20f), tokens.rose.copy(alpha = 0.10f)),
        )
    }
    val foreground = when (variant) {
        GlassButtonVariant.PRIMARY -> Color.White
        GlassButtonVariant.GLASS -> tokens.ink
        GlassButtonVariant.DANGER -> tokens.rose
    }
    Box(
        modifier = modifierBase
            .shadow(
                if (variant == GlassButtonVariant.PRIMARY) 12.dp else 4.dp,
                shape,
                ambientColor = if (variant ==
                    GlassButtonVariant.PRIMARY
                ) {
                    tokens.accent.copy(alpha = 0.35f)
                } else {
                    Color.Transparent
                },
                spotColor = if (variant ==
                    GlassButtonVariant.PRIMARY
                ) {
                    tokens.accent.copy(alpha = 0.25f)
                } else {
                    Color.Transparent
                },
            )
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (icon != null) Icon(icon, null, tint = foreground, modifier = Modifier.size(19.dp))
            Text(text, color = foreground, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

enum class GlassButtonVariant { PRIMARY, GLASS, DANGER }

@Composable
fun GlassChip(
    text: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    color: Color? = null,
    onClick: (() -> Unit)? = null,
) {
    val tokens = LocalGlassTokens.current
    val shape = remember { ContinuousRoundedCornerShape(50) }
    val bg = when {
        selected -> Brush.verticalGradient(listOf(tokens.primaryFrom, tokens.primaryTo))
        color != null -> Brush.verticalGradient(listOf(color.copy(alpha = 0.16f), color.copy(alpha = 0.10f)))
        else -> Brush.verticalGradient(listOf(tokens.insetStrong, tokens.inset))
    }
    val fg = when {
        selected -> Color.White
        color != null -> color
        else -> tokens.ink2
    }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f, GlassPressSpring, label = "glassChipPress")
    val containerModifier = if (onClick != null) {
        modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
    } else {
        modifier
    }
    Box(
        modifier = containerModifier,
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .sizeIn(minHeight = 30.dp)
                .clip(shape)
                .background(bg)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(text, color = fg, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
fun GlassBadge(
    text: String,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalGlassTokens.current
    Box(
        modifier = modifier
            .height(24.dp)
            .clip(ContinuousRoundedCornerShape(50))
            .background(Brush.verticalGradient(listOf(tokens.primaryFrom, tokens.primaryTo)))
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
fun GlassSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalGlassTokens.current
    val shape = remember { ContinuousRoundedCornerShape(50) }
    var dragging by remember { mutableStateOf(false) }
    val layoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
    val currentChecked by rememberUpdatedState(checked)
    val currentOnCheckedChange by rememberUpdatedState(onCheckedChange)
    val interactionSource = remember { MutableInteractionSource() }
    val thumbOffset by animateFloatAsState(
        targetValue = if (checked) 20f else 0f,
        GlassPressSpring,
        label = "glassSwitchThumb",
    )
    val thumbSize by animateDpAsState(
        targetValue = if (dragging) 27.dp else 24.dp,
        animationSpec = GlassThumbSizeSpring,
        label = "glassSwitchThumbSize",
    )
    val track by animateColorAsState(
        targetValue = if (checked) tokens.primaryTo else tokens.inset,
        label = "glassSwitchTrack",
    )
    Box(
        modifier = modifier
            .sizeIn(minWidth = 50.dp, minHeight = 48.dp)
            .toggleable(
                value = checked,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(50.dp, 30.dp)
                .clip(shape)
                .background(track)
                .pointerInput(layoutDirection) {
                    var distance = 0f
                    detectHorizontalDragGestures(
                        onDragStart = {
                            distance = 0f
                            dragging = true
                        },
                        onHorizontalDrag = { _, delta -> distance += delta },
                        onDragEnd = {
                            dragging = false
                            val rtl = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl
                            val target = if (rtl) distance < 0f else distance > 0f
                            if (kotlin.math.abs(distance) >= 2.dp.toPx() && target != currentChecked) {
                                currentOnCheckedChange(target)
                            }
                        },
                        onDragCancel = { dragging = false },
                    )
                },
        ) {
            Box(
                modifier = Modifier
                    .size(thumbSize)
                    .offset {
                        val inset = (30.dp - thumbSize) / 2
                        androidx.compose.ui.unit.IntOffset((thumbOffset.dp + inset).roundToPx(), inset.roundToPx())
                    }
                    .clip(CircleShape)
                    .background(Color.White)
                    .shadow(4.dp, CircleShape),
            )
        }
    }
}

private fun Modifier.softSelectionLens(lensShape: Shape, tokens: GlassTokens): Modifier = this
    .shadow(
        4.dp,
        lensShape,
        ambientColor = Color.Black.copy(alpha = 0.10f),
        spotColor = Color.Black.copy(alpha = 0.12f),
    )
    .clip(lensShape)
    .background(
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = if (tokens.isDark) 0.19f else 0.78f),
                Color.White.copy(alpha = if (tokens.isDark) 0.07f else 0.40f),
                tokens.primaryFrom.copy(alpha = if (tokens.isDark) 0.18f else 0.10f),
            ),
        ),
    )
    .border(
        1.dp,
        Color.White.copy(alpha = if (tokens.isDark) 0.18f else 0.60f),
        lensShape,
    )

@Composable
fun GlassSegmented(
    items: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    counts: List<String>? = null,
    dragEnabled: Boolean = false,
) {
    val tokens = LocalGlassTokens.current
    val media = counts != null
    val trackShape = remember(media) { ContinuousRoundedCornerShape(if (media) 24.dp else 18.dp) }
    val lensShape = remember(media) { ContinuousRoundedCornerShape(if (media) 20.dp else 14.dp) }
    if (items.isEmpty()) return
    val target = selectedIndex.coerceIn(items.indices)
    val drag = remember(items, target, dragEnabled) { androidx.compose.runtime.mutableStateOf<Float?>(null) }
    val choose = androidx.compose.runtime.rememberUpdatedState(onSelected)
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    val lensIndex = animateFloatAsState(
        drag.value ?: target.toFloat(),
        if (drag.value != null) androidx.compose.animation.core.snap() else GlassLensSpring,
        label = "glassSegLens",
    )
    val gesture = if (dragEnabled && items.size > 1) {
        Modifier.pointerInput(drag, rtl) {
            fun position(x: Float): Float {
                val px = if (rtl) size.width - x else x
                val step = (size.width - 8.dp.toPx()).coerceAtLeast(1f) / items.size
                return ((px - 4.dp.toPx()) / step - 0.5f).coerceIn(0f, items.lastIndex.toFloat())
            }
            try {
                detectHorizontalDragGestures(
                    onDragStart = { drag.value = position(it.x) },
                    onDragCancel = { drag.value = null },
                    onDragEnd = {
                        val result = drag.value?.roundToInt()
                        drag.value = null
                        if (result != null && result != target) choose.value(result)
                    },
                ) { change, _ ->
                    change.consume()
                    drag.value = position(change.position.x)
                }
            } finally {
                drag.value = null
            }
        }
    } else {
        Modifier
    }
    BoxWithConstraints(modifier = modifier.fillMaxWidth().then(gesture)) {
        val itemWidth = (maxWidth - 8.dp) / items.size.coerceAtLeast(1)
        GlassSurface(
            modifier = Modifier.fillMaxWidth().height(if (media) 48.dp else 44.dp),
            depth = GlassDepth.COMPACT,
            shape = trackShape,
        ) {
            Box(
                modifier = Modifier
                    .offset {
                        val position = (drag.value ?: lensIndex.value).coerceIn(0f, items.lastIndex.toFloat())
                        androidx.compose.ui.unit.IntOffset((itemWidth * position + 4.dp).roundToPx(), 4.dp.roundToPx())
                    }
                    .width(itemWidth)
                    .height(if (media) 40.dp else 36.dp)
                    .graphicsLayer {
                        val x = drag.value ?: lensIndex.value
                        val stretch = if (media) kotlin.math.abs(x - x.roundToInt()) * 0.12f else 0f
                        scaleX = 1f + stretch
                        scaleY = 1f - stretch / 2f
                    }
                    .then(
                        if (media) {
                            Modifier.softSelectionLens(lensShape, tokens)
                        } else {
                            Modifier.clip(lensShape).background(
                                Brush.verticalGradient(
                                    listOf(tokens.glassTint.copy(alpha = 0.90f), tokens.glassTint.copy(alpha = 0.55f)),
                                ),
                            )
                        },
                    ),
            )
            Row(modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = if (media) 0.dp else 4.dp)) {
                items.forEachIndexed { index, label ->
                    val interaction = remember(label) { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val press = animateFloatAsState(if (pressed) 0.95f else 1f, GlassPressSpring, label = "tabPress")
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = press.value
                                scaleY = press.value
                            }.clip(lensShape)
                            .selectable(
                                selected = target == index,
                                interactionSource = interaction,
                                indication = null,
                                role = Role.Tab,
                                onClick = { onSelected(index) },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        val active = target == index
                        val count = counts?.getOrNull(index)
                        val ink = when {
                            !active -> tokens.ink2
                            media && !tokens.isDark -> tokens.accent
                            else -> tokens.ink
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Text(
                                label,
                                modifier = Modifier.weight(1f, fill = false),
                                color = ink,
                                fontSize = if (media) 13.sp else 12.sp,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                            )
                            if (count != null) {
                                val tint = if (active) tokens.accent else tokens.ink
                                Text(
                                    count,
                                    modifier = Modifier
                                        .background(tint.copy(alpha = if (active) 0.15f else 0.06f), CircleShape)
                                        .padding(horizontal = 6.dp, vertical = 1.dp),
                                    color = if (active) tokens.ink else tokens.ink2,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GlassTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    trailingIconOnClick: (() -> Unit)? = null,
    password: Boolean = false,
    passwordVisible: Boolean = false,
    error: Boolean = false,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val tokens = LocalGlassTokens.current
    val shape = remember { ContinuousRoundedCornerShape(14.dp) }
    var focused by remember { mutableStateOf(false) }
    val ringColor by animateColorAsState(
        targetValue = when {
            error -> tokens.rose
            focused -> tokens.accent
            else -> tokens.insetStroke
        },
        animationSpec = tween(durationMillis = 140),
        label = "glassFieldRingColor",
    )
    val fillColor by animateColorAsState(
        targetValue = if (focused) tokens.insetStrong else tokens.inset,
        animationSpec = tween(durationMillis = 140),
        label = "glassFieldFill",
    )
    val ringWidth by animateDpAsState(
        targetValue = if (error || focused) 1.5.dp else 1.dp,
        animationSpec = tween(durationMillis = 140),
        label = "glassFieldRingWidth",
    )
    Column(modifier.fillMaxWidth()) {
        Text(
            label,
            color = tokens.ink2,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 3.dp, bottom = 5.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(shape)
                .background(fillColor)
                .then(
                    Modifier.border(
                        ringWidth,
                        ringColor,
                        shape,
                    ),
                )
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIcon != null) {
                Icon(leadingIcon, null, tint = if (error) tokens.rose else tokens.ink3, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                keyboardActions = keyboardActions,
                visualTransformation = if (password && !passwordVisible) {
                    PasswordVisualTransformation()
                } else {
                    VisualTransformation.None
                },
                textStyle = TextStyle(color = tokens.ink, fontSize = 13.5.sp),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    if (value.isEmpty()) {
                        Text(label, color = tokens.ink3, fontSize = 13.sp)
                    }
                    inner()
                },
            )
            if (trailingIcon != null) {
                if (trailingIconOnClick != null) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClick = trailingIconOnClick),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(trailingIcon, null, tint = tokens.ink3, modifier = Modifier.size(20.dp))
                    }
                } else {
                    Icon(
                        trailingIcon,
                        null,
                        tint = tokens.ink3,
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun GlassSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
) {
    val tokens = LocalGlassTokens.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title.uppercase(),
            color = tokens.ink2,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 1.3.sp,
        )
        if (trailing != null) {
            Spacer(Modifier.weight(1f))
            trailing()
        }
    }
}

@Composable
fun GlassGroupCard(
    modifier: Modifier = Modifier,
    depth: GlassDepth = GlassDepth.DEEP,
    content: @Composable ColumnScope.() -> Unit,
) {
    GlassSurface(modifier = modifier.fillMaxWidth(), depth = depth) {
        Column(content = content)
    }
}

@Composable
internal fun SoftLightDock(
    modifier: Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val tokens = LocalGlassTokens.current
    val dark = tokens.isDark
    val shape = remember { ContinuousRoundedCornerShape(26.dp) }
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed) 0.97f else 1f, GlassPressSpring, label = "dockPress")
    val click = if (onClick == null) {
        Modifier
    } else {
        Modifier.clickable(source, null, role = Role.Button, onClick = onClick)
    }
    Box(
        modifier = modifier.graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        }.shadow(
            7.dp,
            shape,
            clip = false,
            ambientColor = tokens.accent.copy(alpha = 0.18f),
            spotColor = Color.Black.copy(alpha = 0.17f),
        ).clip(shape).drawWithCache {
            // Keep the center readable over artwork; let the edges pick up the page color.
            val base = tokens.background
            val body = Brush.verticalGradient(
                0f to base.copy(alpha = if (dark) 0.68f else 0.61f),
                0.45f to base.copy(alpha = if (dark) 0.87f else 0.82f),
                1f to base.copy(alpha = if (dark) 0.74f else 0.68f),
            )
            val light = Brush.radialGradient(
                listOf(Color.White.copy(alpha = if (dark) 0.13f else 0.46f), Color.Transparent),
                center = Offset(size.width * 0.23f, -size.height * 0.32f),
                radius = size.width.coerceAtLeast(1f) * 0.52f,
            )
            val bounce = Brush.linearGradient(
                listOf(Color.Transparent, tokens.primaryTo.copy(alpha = if (dark) 0.14f else 0.09f)),
                start = Offset(size.width * 0.48f, 0f),
                end = Offset(size.width, size.height),
            )
            onDrawBehind {
                drawRect(body)
                drawRect(light)
                drawRect(bounce)
            }
        }.border(
            0.8.dp,
            Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = if (dark) 0.36f else 0.88f),
                    Color.White.copy(alpha = if (dark) 0.07f else 0.21f),
                    tokens.primaryFrom.copy(alpha = 0.16f),
                ),
            ),
            shape,
        ).then(click),
        content = content,
    )
}

@Composable
fun GlassDock(
    items: List<GlassDockItem>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalGlassTokens.current
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    val dockHeight = 52.dp + 12.dp * (fontScale - 1f).coerceIn(0f, 1f)
    val lensShape = remember { ContinuousRoundedCornerShape(22.dp) }
    if (items.isEmpty()) return
    val target = selectedIndex.coerceIn(items.indices)
    val lensIndex = animateFloatAsState(target.toFloat(), GlassLensSpring, label = "glassDockLens")
    val dockWidth = 88.dp * items.size + 10.dp
    SoftLightDock(modifier = modifier.width(dockWidth).height(dockHeight)) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val itemWidth = (maxWidth - 10.dp).coerceAtLeast(0.dp) / items.size
            Box(
                modifier = Modifier
                    .padding(start = 5.dp, top = 4.dp)
                    .offset {
                        androidx.compose.ui.unit.IntOffset(
                            (
                                itemWidth *
                                    lensIndex.value.coerceIn(0f, items.lastIndex.toFloat())
                                ).roundToPx(),
                            0,
                        )
                    }
                    .width(itemWidth)
                    .height(dockHeight - 8.dp)
                    .softSelectionLens(lensShape, tokens),
            )
            Row(modifier = Modifier.fillMaxSize().padding(horizontal = 5.dp, vertical = 2.dp)) {
                items.forEachIndexed { index, item ->
                    val selected = target == index
                    val tabColor = if (!selected) {
                        tokens.ink2
                    } else if (tokens.isDark) {
                        tokens.ink
                    } else {
                        tokens.accent
                    }
                    val interaction = remember(item.label) { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val press = animateFloatAsState(if (pressed) 0.95f else 1f, GlassPressSpring, label = "tabPress")
                    Box(
                        modifier = Modifier
                            .width(itemWidth)
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = press.value
                                scaleY = press.value
                            }.clip(lensShape)
                            .selectable(
                                selected = selected,
                                interactionSource = interaction,
                                indication = null,
                                role = Role.Tab,
                                onClick = { onSelected(index) },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box {
                                Icon(
                                    painter = item.icon,
                                    contentDescription = null,
                                    tint = tabColor,
                                    modifier = Modifier.size(20.dp),
                                )
                                if (item.badge > 0) {
                                    GlassBadge(
                                        text = item.badge.toString(),
                                        modifier = Modifier.offset(x = 11.dp, y = (-6).dp),
                                    )
                                }
                            }
                            Text(
                                item.label,
                                color = tabColor,
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

data class GlassDockItem(val label: String, val icon: Painter, val badge: Int = 0)

@Composable
fun GlassSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = Color.Transparent,
        contentColor = LocalGlassTokens.current.ink,
        scrimColor = LocalGlassTokens.current.scrim,
        dragHandle = null,
        modifier = modifier,
    ) {
        val topShape = remember { ContinuousRoundedCornerShape(30.dp, 30.dp, 0.dp, 0.dp) }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .glassPanel(shape = topShape, depth = GlassDepth.HERO),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp, 4.dp)
                        .clip(ContinuousRoundedCornerShape(50))
                        .background(LocalGlassTokens.current.ink3.copy(alpha = 0.45f)),
                )
            }
            content()
        }
    }
}

@Composable
fun GlassDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismissRequest) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .glassPanel(shape = ContinuousRoundedCornerShape(28.dp), depth = GlassDepth.HERO),
            content = content,
        )
    }
}

/**
 * Glass-skinned replacement for Material3 [androidx.compose.material3.AlertDialog].
 * Keeps the familiar slot API so existing call sites can migrate with a simple rename.
 */
@Composable
fun GlassAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    properties: DialogProperties = DialogProperties(),
) {
    val tokens = LocalGlassTokens.current
    Dialog(onDismissRequest = onDismissRequest, properties = properties) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .glassPanel(shape = ContinuousRoundedCornerShape(28.dp), depth = GlassDepth.HERO)
                .padding(horizontal = 24.dp, vertical = 22.dp),
        ) {
            if (icon != null) {
                Box(Modifier.padding(bottom = 12.dp)) { icon() }
            }
            if (title != null) {
                CompositionLocalProvider(LocalContentColor provides tokens.ink) {
                    Box(Modifier.padding(bottom = 10.dp)) { title() }
                }
            }
            if (text != null) {
                CompositionLocalProvider(LocalContentColor provides tokens.ink2) {
                    Box(Modifier.weight(1f, fill = false).padding(bottom = 18.dp)) { text() }
                }
            }
            androidx.compose.foundation.layout.FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                dismissButton?.invoke()
                confirmButton()
            }
        }
    }
}

@Composable
fun GlassGlassIconTile(
    icon: ImageVector,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 34.dp,
) {
    val shape = remember { ContinuousRoundedCornerShape(11.dp) }
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(color.copy(alpha = 0.92f), color)))
            .shadow(4.dp, shape, ambientColor = color.copy(alpha = 0.3f), spotColor = color.copy(alpha = 0.3f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(size * 0.53f))
    }
}
