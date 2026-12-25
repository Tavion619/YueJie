package eu.kanade.presentation.reader.appbars

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.glass.DarkGlassIconButton
import eu.kanade.tachiyomi.ui.reader.setting.ReaderOrientation
import eu.kanade.tachiyomi.ui.reader.setting.ReadingMode
import mihon.icons.custommaterialsymbols.CustomMaterialSymbols
import mihon.icons.custommaterialsymbols.rounded.CropOff
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Crop
import mihon.icons.materialsymbols.rounded.Settings
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun ReaderBottomBar(
    readingMode: ReadingMode,
    onClickReadingMode: () -> Unit,
    orientation: ReaderOrientation,
    onClickOrientation: () -> Unit,
    cropEnabled: Boolean,
    onClickCropBorder: () -> Unit,
    onClickSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.pointerInput(Unit) {},
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DarkGlassIconButton(
            icon = readingMode.icon,
            contentDescription = stringResource(MR.strings.viewer),
            size = 44.dp,
            onClick = onClickReadingMode,
        )
        DarkGlassIconButton(
            icon = orientation.icon,
            contentDescription = stringResource(MR.strings.rotation_type),
            size = 44.dp,
            onClick = onClickOrientation,
        )
        DarkGlassIconButton(
            icon = if (cropEnabled) MaterialSymbols.Rounded.Crop else CustomMaterialSymbols.Rounded.CropOff,
            contentDescription = stringResource(MR.strings.pref_crop_borders),
            size = 44.dp,
            active = cropEnabled,
            onClick = onClickCropBorder,
        )
        DarkGlassIconButton(
            icon = MaterialSymbols.Rounded.Settings,
            contentDescription = stringResource(MR.strings.action_settings),
            size = 44.dp,
            onClick = onClickSettings,
        )
    }
}
