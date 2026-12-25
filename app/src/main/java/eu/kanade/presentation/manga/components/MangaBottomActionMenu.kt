package eu.kanade.presentation.manga.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.glass.ContinuousRoundedCornerShape
import eu.kanade.presentation.components.DownloadDropdownMenu
import eu.kanade.presentation.components.DropdownMenu
import eu.kanade.presentation.glass.GlassDepth
import eu.kanade.presentation.glass.GlassSurface
import eu.kanade.presentation.glass.LocalGlassTokens
import eu.kanade.presentation.manga.DownloadAction
import mihon.icons.custommaterialsymbols.CustomMaterialSymbols
import mihon.icons.custommaterialsymbols.rounded.DonePrevious
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.BookmarkAdd
import mihon.icons.materialsymbols.rounded.BookmarkRemove
import mihon.icons.materialsymbols.rounded.Delete
import mihon.icons.materialsymbols.rounded.DoneAll
import mihon.icons.materialsymbols.rounded.Download
import mihon.icons.materialsymbols.rounded.RemoveDone
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

private val ActionButtonWidth = 66.dp
private val ActionButtonHeight = 56.dp

@Composable
fun MangaBottomActionMenu(
    visible: Boolean,
    modifier: Modifier = Modifier,
    onBookmarkClicked: (() -> Unit)? = null,
    onRemoveBookmarkClicked: (() -> Unit)? = null,
    onMarkAsReadClicked: (() -> Unit)? = null,
    onMarkAsUnreadClicked: (() -> Unit)? = null,
    onMarkPreviousAsReadClicked: (() -> Unit)? = null,
    onDownloadClicked: (() -> Unit)? = null,
    onDeleteClicked: (() -> Unit)? = null,
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(expandFrom = Alignment.Bottom),
        exit = shrinkVertically(shrinkTowards = Alignment.Bottom),
    ) {
        GlassActionBar(modifier = modifier) {
            if (onBookmarkClicked != null) {
                ActionButton(
                    title = stringResource(MR.strings.action_bookmark),
                    icon = MaterialSymbols.Rounded.BookmarkAdd,
                    onClick = onBookmarkClicked,
                )
            }
            if (onRemoveBookmarkClicked != null) {
                ActionButton(
                    title = stringResource(MR.strings.action_remove_bookmark),
                    icon = MaterialSymbols.Rounded.BookmarkRemove,
                    onClick = onRemoveBookmarkClicked,
                )
            }
            if (onMarkAsReadClicked != null) {
                ActionButton(
                    title = stringResource(MR.strings.action_mark_as_read),
                    icon = MaterialSymbols.Rounded.DoneAll,
                    onClick = onMarkAsReadClicked,
                )
            }
            if (onMarkAsUnreadClicked != null) {
                ActionButton(
                    title = stringResource(MR.strings.action_mark_as_unread),
                    icon = MaterialSymbols.Rounded.RemoveDone,
                    onClick = onMarkAsUnreadClicked,
                )
            }
            if (onMarkPreviousAsReadClicked != null) {
                ActionButton(
                    title = stringResource(MR.strings.action_mark_previous_as_read),
                    icon = CustomMaterialSymbols.Rounded.DonePrevious,
                    onClick = onMarkPreviousAsReadClicked,
                )
            }
            if (onDownloadClicked != null) {
                ActionButton(
                    title = stringResource(MR.strings.action_download),
                    icon = MaterialSymbols.Rounded.Download,
                    onClick = onDownloadClicked,
                )
            }
            if (onDeleteClicked != null) {
                ActionButton(
                    title = stringResource(MR.strings.action_delete),
                    icon = MaterialSymbols.Rounded.Delete,
                    onClick = onDeleteClicked,
                )
            }
        }
    }
}

/**
 * Library multi-selection actions. Category assignment / migration entries were removed because
 * the library is kept in sync with Komga; only read-state, download and delete actions remain.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun LibraryBottomActionMenu(
    visible: Boolean,
    onChangeCategoryClicked: () -> Unit,
    onMarkAsReadClicked: () -> Unit,
    onMarkAsUnreadClicked: () -> Unit,
    onDownloadClicked: ((DownloadAction) -> Unit)?,
    onDeleteClicked: () -> Unit,
    onMigrateClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(animationSpec = tween(delayMillis = 300)),
        exit = shrinkVertically(animationSpec = tween()),
    ) {
        GlassActionBar(modifier = modifier) {
            ActionButton(
                title = stringResource(MR.strings.action_mark_as_read),
                icon = MaterialSymbols.Rounded.DoneAll,
                onClick = onMarkAsReadClicked,
            )
            ActionButton(
                title = stringResource(MR.strings.action_mark_as_unread),
                icon = MaterialSymbols.Rounded.RemoveDone,
                onClick = onMarkAsUnreadClicked,
            )
            if (onDownloadClicked != null) {
                ActionButton(
                    title = stringResource(MR.strings.action_download),
                    icon = MaterialSymbols.Rounded.Download,
                    onClick = {
                        // The download action opens a small glass dropdown menu anchored here.
                    },
                    trailingContent = { expanded, onDismiss ->
                        DownloadDropdownMenu(
                            expanded = expanded,
                            onDismissRequest = onDismiss,
                            onDownloadClicked = onDownloadClicked,
                            offset = BottomBarMenuDpOffset,
                        )
                    },
                )
            }
            ActionButton(
                title = stringResource(MR.strings.action_delete),
                icon = MaterialSymbols.Rounded.Delete,
                onClick = onDeleteClicked,
            )
        }
    }
}

@Composable
private fun GlassActionBar(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val tokens = LocalGlassTokens.current
    GlassSurface(
        modifier = modifier,
        depth = GlassDepth.HERO,
        shape = remember { ContinuousRoundedCornerShape(28.dp, 28.dp, 0.dp, 0.dp) },
        fill = tokens.background.copy(alpha = 0.86f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    WindowInsets.navigationBars
                        .only(WindowInsetsSides.Bottom)
                        .asPaddingValues(),
                )
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            content()
        }
    }
}

@Composable
private fun ActionButton(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    trailingContent: (@Composable (expanded: Boolean, onDismiss: () -> Unit) -> Unit)? = null,
) {
    val tokens = LocalGlassTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.92f else 1f, label = "actionButtonPress")
    var expanded by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .width(ActionButtonWidth)
            .height(ActionButtonHeight)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(ContinuousRoundedCornerShape(18.dp))
            .background(
                if (pressed) tokens.inset else tokens.inset.copy(alpha = 0f),
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
            ) {
                if (trailingContent != null) {
                    expanded = !expanded
                } else {
                    onClick()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(tokens.insetStrong.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tokens.ink,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = title,
                color = tokens.ink2,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailingContent?.invoke(expanded) { expanded = false }
    }
}

private val BottomBarMenuDpOffset = DpOffset(0.dp, 0.dp)
