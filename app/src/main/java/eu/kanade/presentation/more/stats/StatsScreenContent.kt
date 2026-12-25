package eu.kanade.presentation.more.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.glass.ContinuousRoundedCornerShape
import eu.kanade.presentation.glass.GlassDepth
import eu.kanade.presentation.glass.GlassGroupCard
import eu.kanade.presentation.glass.GlassSurface
import eu.kanade.presentation.glass.LocalGlassTokens
import eu.kanade.presentation.more.stats.data.StatsData
import eu.kanade.presentation.util.toDurationString
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import kotlin.time.DurationUnit
import kotlin.time.toDuration

@Composable
fun StatsScreenContent(
    state: StatsScreenState.Success,
    paddingValues: PaddingValues,
) {
    LazyColumn(
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = paddingValues.calculateTopPadding() + 2.dp,
            bottom = paddingValues.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            OverviewCard(state.overview)
        }
        item {
            TitlesCard(state.titles, state.overview.libraryMangaCount)
        }
        item {
            ChaptersCard(state.chapters)
        }
        item {
            StatsNoteCard()
        }
    }
}

@Composable
private fun OverviewCard(data: StatsData.Overview) {
    val none = stringResource(MR.strings.none)
    val context = LocalContext.current
    val readDurationString = remember(data.totalReadDuration) {
        data.totalReadDuration
            .toDuration(DurationUnit.MILLISECONDS)
            .toDurationString(context, fallback = none)
    }
    val tokens = LocalGlassTokens.current
    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .height(104.dp),
        depth = GlassDepth.HERO,
        shape = remember { ContinuousRoundedCornerShape(26.dp) },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatMetric(
                value = data.libraryMangaCount.toString(),
                label = stringResource(MR.strings.in_library),
                modifier = Modifier.weight(1f),
            )
            MetricDivider()
            StatMetric(
                value = readDurationString,
                label = stringResource(MR.strings.label_read_duration),
                modifier = Modifier.weight(1f),
            )
            MetricDivider()
            StatMetric(
                value = data.completedMangaCount.toString(),
                label = stringResource(MR.strings.label_completed_titles),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun MetricDivider() {
    val tokens = LocalGlassTokens.current
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(30.dp)
            .background(tokens.divider),
    )
}

@Composable
private fun StatMetric(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalGlassTokens.current
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = value,
            color = tokens.ink,
            fontSize = 22.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.5).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Text(
            text = label,
            color = tokens.ink3,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun TitlesCard(
    data: StatsData.Titles,
    libraryCount: Int,
) {
    val tokens = LocalGlassTokens.current
    val max = maxOf(data.globalUpdateItemCount, data.startedMangaCount, data.localMangaCount, 1)
    GlassGroupCard(depth = GlassDepth.DEEP) {
        StatsCardHeader(
            title = stringResource(MR.strings.label_titles_section),
            trailing = stringResource(MR.strings.stats_summary_titles, libraryCount),
        )
        BarStatRow(
            label = stringResource(MR.strings.label_titles_in_global_update),
            value = data.globalUpdateItemCount,
            fraction = data.globalUpdateItemCount.toFloat() / max,
        )
        BarStatRow(
            label = stringResource(MR.strings.label_started),
            value = data.startedMangaCount,
            fraction = data.startedMangaCount.toFloat() / max,
        )
        BarStatRow(
            label = stringResource(MR.strings.label_local),
            value = data.localMangaCount,
            fraction = data.localMangaCount.toFloat() / max,
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun StatsCardHeader(
    title: String,
    trailing: String,
) {
    val tokens = LocalGlassTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = tokens.ink,
            fontSize = 16.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.3).sp,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = trailing,
            color = tokens.ink3,
            fontSize = 11.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun BarStatRow(
    label: String,
    value: Int,
    fraction: Float,
) {
    val tokens = LocalGlassTokens.current
    val barShape = remember { ContinuousRoundedCornerShape(50) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = tokens.ink2,
            fontSize = 12.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(104.dp),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(6.dp)
                .clip(barShape)
                .background(tokens.inset),
        ) {
            if (fraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction.coerceIn(0.08f, 1f))
                        .fillMaxHeight()
                        .clip(barShape)
                        .background(Brush.horizontalGradient(listOf(tokens.primaryFrom, tokens.primaryTo))),
                )
            }
        }
        Text(
            text = value.toString(),
            color = tokens.ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End,
            modifier = Modifier
                .padding(start = 12.dp)
                .width(24.dp),
        )
    }
}

@Composable
private fun ChaptersCard(data: StatsData.Chapters) {
    GlassGroupCard(depth = GlassDepth.DEEP) {
        StatsCardHeader(
            title = stringResource(MR.strings.chapters),
            trailing = stringResource(MR.strings.stats_summary_chapters, data.totalChapterCount, data.readChapterCount),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatMetric(
                value = data.totalChapterCount.toString(),
                label = stringResource(MR.strings.label_total_chapters),
                modifier = Modifier.weight(1f),
            )
            StatMetric(
                value = data.readChapterCount.toString(),
                label = stringResource(MR.strings.label_read_chapters),
                modifier = Modifier.weight(1f),
            )
            StatMetric(
                value = data.downloadCount.toString(),
                label = stringResource(MR.strings.label_downloaded),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StatsNoteCard() {
    val tokens = LocalGlassTokens.current
    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        depth = GlassDepth.STANDARD,
        shape = remember { ContinuousRoundedCornerShape(22.dp) },
    ) {
        Text(
            text = stringResource(MR.strings.stats_note),
            color = tokens.ink3,
            fontSize = 11.5.sp,
            lineHeight = 17.sp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        )
    }
}
