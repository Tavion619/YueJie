package eu.kanade.presentation.more.settings.screen

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.icerock.moko.resources.StringResource
import eu.kanade.presentation.glass.GlassGroupCard
import eu.kanade.presentation.glass.GlassIconButton
import eu.kanade.presentation.glass.GlassSectionHeader
import eu.kanade.presentation.glass.LocalGlassTokens
import eu.kanade.presentation.glass.topHeaderScrim
import eu.kanade.presentation.more.settings.widget.TextPreferenceWidget
import eu.kanade.presentation.util.LocalBackPress
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.BuildConfig
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.ArrowBack
import mihon.icons.materialsymbols.automirroredrounded.ChromeReaderMode
import mihon.icons.materialsymbols.rounded.Code
import mihon.icons.materialsymbols.rounded.CollectionsBookmark
import mihon.icons.materialsymbols.rounded.Download
import mihon.icons.materialsymbols.rounded.KeyboardArrowRight
import mihon.icons.materialsymbols.rounded.LocalLibrary
import mihon.icons.materialsymbols.rounded.Palette
import mihon.icons.materialsymbols.rounded.Search
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import cafe.adriel.voyager.core.screen.Screen as VoyagerScreen

object SettingsMainScreen : Screen() {

    @Composable
    override fun Content() {
        Content(twoPane = false)
    }

    @Composable
    fun Content(twoPane: Boolean) {
        val navigator = LocalNavigator.currentOrThrow
        val backPress = LocalBackPress.currentOrThrow
        val tokens = LocalGlassTokens.current
        val topBarState = rememberTopAppBarState()

        Scaffold(
            topBarScrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(topBarState),
            topBar = { scrollBehavior ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .topHeaderScrim()
                        .statusBarsPadding()
                        .height(62.dp)
                        .nestedScroll(scrollBehavior.nestedScrollConnection)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassIconButton(
                        icon = MaterialSymbols.AutoMirroredRounded.ArrowBack,
                        contentDescription = stringResource(MR.strings.action_bar_up_description),
                        size = 42.dp,
                        onClick = backPress::invoke,
                    )
                    Text(
                        text = stringResource(MR.strings.label_settings),
                        color = tokens.ink,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.6).sp,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 10.dp),
                    )
                    GlassIconButton(
                        icon = MaterialSymbols.Rounded.Search,
                        contentDescription = stringResource(MR.strings.action_search),
                        size = 42.dp,
                        onClick = { navigator.navigate(SettingsSearchScreen(), twoPane) },
                    )
                }
            },
            containerColor = Color.Transparent,
            content = { contentPadding ->
                val state = rememberLazyListState()

                LazyColumn(
                    state = state,
                    contentPadding = contentPadding,
                ) {
                    item {
                        SettingsCard(
                            header = stringResource(MR.strings.settings_group_preferences),
                            entries = items.subList(0, 4),
                            onEntryClick = { navigator.navigate(it, twoPane) },
                        )
                    }
                    item {
                        SettingsCard(
                            header = stringResource(MR.strings.settings_group_services),
                            entries = items.subList(4, 5),
                            onEntryClick = { navigator.navigate(it, twoPane) },
                        )
                    }
                    item {
                        SettingsCard(
                            header = stringResource(MR.strings.settings_group_system),
                            entries = items.subList(5, 6),
                            onEntryClick = { navigator.navigate(it, twoPane) },
                        )
                    }
                    item {
                        Text(
                            text = stringResource(MR.strings.komga_app_subtitle_builtin, BuildConfig.VERSION_NAME),
                            color = tokens.ink3,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 22.dp, bottom = 12.dp),
                        )
                    }
                }
            },
        )
    }

    @Composable
    private fun SettingsCard(
        header: String,
        entries: List<Item>,
        onEntryClick: (VoyagerScreen) -> Unit,
    ) {
        val tokens = LocalGlassTokens.current
        Column {
            GlassSectionHeader(
                title = header,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp),
            )
            GlassGroupCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                entries.forEachIndexed { index, item ->
                    if (index > 0) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 64.dp, end = 16.dp),
                            color = tokens.divider,
                        )
                    }
                    TextPreferenceWidget(
                        title = stringResource(item.titleRes),
                        subtitle = item.formatSubtitle(),
                        icon = item.icon,
                        iconTileColor = item.color(tokens),
                        widget = {
                            Icon(
                                imageVector = MaterialSymbols.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = tokens.ink3,
                                modifier = Modifier.height(20.dp),
                            )
                        },
                        onPreferenceClick = { onEntryClick(item.screen) },
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }

    private fun Navigator.navigate(screen: VoyagerScreen, twoPane: Boolean) {
        if (twoPane) replaceAll(screen) else push(screen)
    }

    private data class Item(
        val titleRes: StringResource,
        val subtitleRes: StringResource? = null,
        val formatSubtitle: @Composable () -> String? = { subtitleRes?.let { stringResource(it) } },
        val icon: ImageVector,
        val screen: VoyagerScreen,
        val color: @Composable (eu.kanade.presentation.glass.GlassTokens) -> Color = { it.accent },
    )

    private val items = listOf(
        Item(
            titleRes = MR.strings.pref_category_appearance,
            subtitleRes = MR.strings.pref_appearance_summary,
            icon = MaterialSymbols.Rounded.Palette,
            screen = SettingsAppearanceScreen,
            color = { it.primaryTo },
        ),
        Item(
            titleRes = MR.strings.pref_category_library,
            subtitleRes = MR.strings.pref_library_summary,
            icon = MaterialSymbols.Rounded.CollectionsBookmark,
            screen = SettingsLibraryScreen,
            color = { it.mint },
        ),
        Item(
            titleRes = MR.strings.pref_category_reader,
            subtitleRes = MR.strings.pref_reader_summary,
            icon = MaterialSymbols.AutoMirroredRounded.ChromeReaderMode,
            screen = SettingsReaderScreen,
            color = { it.violet },
        ),
        Item(
            titleRes = MR.strings.pref_category_downloads,
            subtitleRes = MR.strings.pref_downloads_summary,
            icon = MaterialSymbols.Rounded.Download,
            screen = SettingsDownloadScreen,
            color = { it.amber },
        ),
        Item(
            titleRes = MR.strings.pref_category_komga,
            subtitleRes = MR.strings.pref_komga_summary,
            icon = MaterialSymbols.Rounded.LocalLibrary,
            screen = SettingsKomgaScreen,
            color = { it.primaryTo },
        ),
        Item(
            titleRes = MR.strings.komga_maintenance,
            subtitleRes = MR.strings.komga_maintenance_summary,
            icon = MaterialSymbols.Rounded.Code,
            screen = SettingsAdvancedScreen,
            color = { it.ink2 },
        ),
    )
}
