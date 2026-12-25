package eu.kanade.presentation.more.settings.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalContext
import eu.kanade.presentation.more.settings.Preference
import eu.kanade.tachiyomi.data.library.LibraryUpdateWorker
import mihon.app.di.appGraph
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

object SettingsLibraryScreen : SearchableSettings {

    @Composable
    @ReadOnlyComposable
    override fun getTitleRes() = MR.strings.pref_category_library

    @Composable
    override fun getPreferences(): List<Preference> {
        val context = LocalContext.current
        val libraryPreferences = context.appGraph.libraryPreferences

        return listOf(
            Preference.PreferenceGroup(
                title = stringResource(MR.strings.pref_category_library_update),
                preferenceItems = listOf(
                    Preference.PreferenceItem.ListPreference(
                        preference = libraryPreferences.autoUpdateInterval,
                        entries = mapOf(
                            0 to stringResource(MR.strings.update_never),
                            12 to stringResource(MR.strings.update_12hour),
                            24 to stringResource(MR.strings.update_24hour),
                            48 to stringResource(MR.strings.update_48hour),
                            72 to stringResource(MR.strings.update_72hour),
                            168 to stringResource(MR.strings.update_weekly),
                        ),
                        title = stringResource(MR.strings.pref_library_update_interval),
                        onValueChanged = {
                            LibraryUpdateWorker.setupTask(context, it)
                            true
                        },
                    ),
                ),
            ),
        )
    }
}
