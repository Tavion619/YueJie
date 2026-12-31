package eu.kanade.presentation.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.glass.ContinuousRoundedCornerShape
import eu.kanade.presentation.glass.GlassDepth
import eu.kanade.presentation.glass.GlassGlassIconTile
import eu.kanade.presentation.glass.GlassSurface
import eu.kanade.presentation.glass.LocalGlassTokens
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.ui.more.DownloadQueueState
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Download
import mihon.icons.materialsymbols.rounded.KeyboardArrowRight
import mihon.icons.materialsymbols.rounded.QueryStats
import mihon.icons.materialsymbols.rounded.Settings
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import androidx.compose.ui.res.stringResource as controlText
import eu.kanade.tachiyomi.R as AppR

@Composable
fun MoreScreen(
    downloadQueueStateProvider: () -> DownloadQueueState,
    onClickDownloadQueue: () -> Unit,
    onClickStats: () -> Unit,
    onClickSettings: () -> Unit,
    onClickAbout: () -> Unit,
) {
    val tokens = LocalGlassTokens.current
    Scaffold { contentPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = contentPadding.calculateTopPadding() + 10.dp,
                bottom = contentPadding.calculateBottomPadding() + 16.dp + eu.kanade.tachiyomi.ui.home.DockClearance,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(modifier = Modifier.padding(bottom = 4.dp)) {
                    Text(
                        text = stringResource(MR.strings.label_more),
                        color = tokens.ink,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.8).sp,
                    )
                    Text(
                        text = stringResource(MR.strings.komga_app_subtitle, BuildConfig.VERSION_NAME),
                        color = tokens.ink3,
                        fontSize = 11.5.sp,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            item {
                eu.kanade.tachiyomi.ui.reader.epub.ImportShelf()
            }
            item {
                val downloadQueueState = downloadQueueStateProvider()
                val subtitle = when (downloadQueueState) {
                    DownloadQueueState.Stopped -> stringResource(MR.strings.more_download_empty)
                    is DownloadQueueState.Paused -> {
                        val pending = downloadQueueState.pending
                        if (pending == 0) {
                            stringResource(MR.strings.paused)
                        } else {
                            "${stringResource(MR.strings.paused)} · ${
                                pluralStringResource(
                                    MR.plurals.download_queue_summary,
                                    count = pending,
                                    pending,
                                )
                            }"
                        }
                    }
                    is DownloadQueueState.Downloading -> {
                        val pending = downloadQueueState.pending
                        pluralStringResource(MR.plurals.download_queue_summary, count = pending, pending)
                    }
                }
                MoreCard(
                    title = stringResource(MR.strings.label_download_queue),
                    subtitle = subtitle,
                    icon = MaterialSymbols.Rounded.Download,
                    color = tokens.primaryTo,
                    onClick = onClickDownloadQueue,
                )
            }
            item {
                MoreCard(
                    title = stringResource(MR.strings.label_stats),
                    subtitle = stringResource(MR.strings.more_stats_subtitle),
                    icon = MaterialSymbols.Rounded.QueryStats,
                    color = tokens.mint,
                    onClick = onClickStats,
                )
            }
            item {
                MoreCard(
                    title = stringResource(MR.strings.label_settings),
                    subtitle = stringResource(MR.strings.more_settings_subtitle),
                    icon = MaterialSymbols.Rounded.Settings,
                    color = tokens.violet,
                    onClick = onClickSettings,
                )
            }
            item {
                MoreCard(
                    title = androidx.compose.ui.res.stringResource(eu.kanade.tachiyomi.R.string.yj_about),
                    subtitle = controlText(AppR.string.yj_version, BuildConfig.VERSION_NAME),
                    icon = MaterialSymbols.Rounded.KeyboardArrowRight,
                    color = tokens.primaryFrom,
                    onClick = onClickAbout,
                )
            }
            item {
                Text(
                    text = stringResource(MR.strings.more_footer),
                    color = tokens.ink3,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 15.dp),
                )
            }
        }
    }
}

@Composable
private fun MoreCard(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    color: Color,
    onClick: () -> Unit,
) {
    val tokens = LocalGlassTokens.current
    val shape = remember { ContinuousRoundedCornerShape(24.dp) }
    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .height(76.dp),
        depth = GlassDepth.DEEP,
        shape = shape,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassGlassIconTile(icon = icon, color = color, size = 40.dp)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 14.dp),
            ) {
                Text(
                    text = title,
                    color = tokens.ink,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = tokens.ink3,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            Icon(
                imageVector = MaterialSymbols.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = tokens.ink3,
                modifier = Modifier
                    .padding(end = 2.dp)
                    .height(20.dp),
            )
        }
    }
}
