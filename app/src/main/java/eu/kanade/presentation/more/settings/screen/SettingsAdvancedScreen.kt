package eu.kanade.presentation.more.settings.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import eu.kanade.presentation.more.settings.Preference
import eu.kanade.tachiyomi.data.library.MetadataUpdateWorker
import eu.kanade.tachiyomi.util.system.toast
import eu.kanade.tachiyomi.util.system.workManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.app.di.appGraph
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

object SettingsAdvancedScreen : SearchableSettings {

    @ReadOnlyComposable
    @Composable
    override fun getTitleRes() = MR.strings.komga_maintenance

    @Composable
    override fun getPreferences(): List<Preference> {
        val scope = rememberCoroutineScope()
        val context = LocalContext.current
        val graph = remember { context.appGraph }
        val chapterCache = remember { graph.chapterCache }

        var cacheReadableSizeSema by remember { mutableIntStateOf(0) }
        val cacheReadableSize by produceState("", cacheReadableSizeSema) {
            value = withContext(Dispatchers.IO) { chapterCache.readableSize }
        }

        return listOf(
            Preference.PreferenceGroup(
                title = stringResource(MR.strings.komga_maintenance),
                preferenceItems = listOf(
                    Preference.PreferenceItem.TextPreference(
                        title = stringResource(MR.strings.pref_clear_chapter_cache),
                        subtitle = stringResource(MR.strings.used_cache, cacheReadableSize),
                        onClick = {
                            scope.launch {
                                try {
                                    val deletedFiles = withContext(Dispatchers.IO) { chapterCache.clear() }
                                    context.toast(context.stringResource(MR.strings.cache_deleted, deletedFiles))
                                    cacheReadableSizeSema++
                                } catch (e: Exception) {
                                    if (e is CancellationException) throw e
                                    logcat(LogPriority.ERROR, e)
                                    context.toast(MR.strings.cache_delete_error)
                                }
                            }
                        },
                    ),
                    Preference.PreferenceItem.TextPreference(
                        title = stringResource(MR.strings.pref_reset_viewer_flags),
                        subtitle = stringResource(MR.strings.pref_reset_viewer_flags_summary),
                        onClick = {
                            scope.launch {
                                val success = graph.resetViewerFlags.await()
                                val message = if (success) {
                                    MR.strings.pref_reset_viewer_flags_success
                                } else {
                                    MR.strings.pref_reset_viewer_flags_error
                                }
                                context.toast(message)
                            }
                        },
                    ),
                    Preference.PreferenceItem.TextPreference(
                        title = stringResource(MR.strings.pref_refresh_library_covers),
                        onClick = { scope.launch { MetadataUpdateWorker.startNow(context.workManager) } },
                    ),
                ),
            ),
        )
    }
}
