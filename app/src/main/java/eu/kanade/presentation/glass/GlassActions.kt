package eu.kanade.presentation.glass

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import tachiyomi.presentation.core.glass.glassSkin

@Composable
internal fun GlassAction(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val t = LocalGlassTokens.current
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.glassSkin(CircleShape, selected = primary && enabled),
        colors = ButtonDefaults.textButtonColors(contentColor = if (primary) t.ink else t.ink2),
        content = content,
    )
}

@Composable
internal fun GlassChoice(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit) {
    val t = LocalGlassTokens.current
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = label,
        shape = CircleShape,
        modifier = Modifier.glassSkin(CircleShape, selected),
        border = null,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Color.Transparent,
            selectedContainerColor = Color.Transparent,
            labelColor = t.ink2,
            selectedLabelColor = t.ink,
        ),
    )
}

@Composable
internal fun glassInputColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = LocalGlassTokens.current.accent,
    unfocusedBorderColor = Color.Transparent,
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent,
)

@Composable
internal fun Modifier.glassInput() = glassSkin(RoundedCornerShape(16.dp))
