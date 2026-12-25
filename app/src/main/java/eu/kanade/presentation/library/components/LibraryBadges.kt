package eu.kanade.presentation.library.components

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.PreviewLightDark
import eu.kanade.presentation.glass.GlassBadge
import eu.kanade.presentation.theme.TachiyomiPreviewTheme

@Composable
internal fun DownloadsBadge(count: Int) {
    if (count > 0) {
        GlassBadge(text = "↓$count")
    }
}

@Composable
internal fun UnreadBadge(count: Long) {
    if (count > 0) {
        GlassBadge(text = "$count")
    }
}

@Composable
internal fun LanguageBadge(
    isLocal: Boolean,
    sourceLanguage: String,
) {
    if (isLocal) {
        GlassBadge(text = "LOC")
    } else if (sourceLanguage.isNotEmpty()) {
        GlassBadge(text = sourceLanguage.uppercase())
    }
}

@PreviewLightDark
@Composable
private fun BadgePreview() {
    TachiyomiPreviewTheme {
        Column {
            DownloadsBadge(count = 10)
            UnreadBadge(count = 10)
            LanguageBadge(isLocal = true, sourceLanguage = "EN")
            LanguageBadge(isLocal = false, sourceLanguage = "EN")
        }
    }
}
