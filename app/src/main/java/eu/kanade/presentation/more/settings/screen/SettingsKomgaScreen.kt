package eu.kanade.presentation.more.settings.screen

import android.os.Build
import android.view.View
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.kanade.presentation.glass.GlassButton
import eu.kanade.presentation.glass.GlassButtonVariant
import eu.kanade.presentation.glass.GlassDialog
import eu.kanade.presentation.glass.GlassTextField
import eu.kanade.presentation.glass.LocalGlassTokens
import eu.kanade.presentation.more.settings.Preference
import eu.kanade.tachiyomi.source.komga.KomgaLibrarySync
import eu.kanade.tachiyomi.source.komga.KomgaServer
import eu.kanade.tachiyomi.source.komga.KomgaServerStore
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import mihon.app.di.appGraph
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Error
import mihon.icons.materialsymbols.roundedfilled.CheckCircle
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import java.util.UUID

object SettingsKomgaScreen : SearchableSettings {

    @Composable
    @ReadOnlyComposable
    override fun getTitleRes() = MR.strings.pref_category_komga

    @Composable
    override fun getPreferences(): List<Preference> {
        val context = LocalContext.current
        val store = remember { context.appGraph.komgaServerStore }
        val librarySync = remember { context.appGraph.komgaLibrarySync }
        val scope = rememberCoroutineScope()
        val servers by store.servers.collectAsState(initial = emptyList())

        var editingServer by remember { mutableStateOf<KomgaServer?>(null) }
        var showEditor by remember { mutableStateOf(false) }
        var confirmLogout by remember { mutableStateOf(false) }
        var syncState by remember { mutableStateOf(KomgaSyncState.IDLE) }
        val view = LocalView.current

        if (showEditor) {
            KomgaServerEditorDialog(
                initial = editingServer,
                onDismiss = { showEditor = false },
                onSave = { server ->
                    store.save(server)
                    showEditor = false
                },
                onDelete = { server ->
                    store.delete(server.id)
                    showEditor = false
                    // Drop the deleted server's series from the shelf right away.
                    scope.launch { librarySync.sync(force = true) }
                },
                onTest = { server -> store.testConnection(server) },
            )
        }

        if (confirmLogout) {
            GlassDialog(onDismissRequest = { confirmLogout = false }) {
                Column(modifier = Modifier.padding(22.dp)) {
                    Text(
                        text = stringResource(MR.strings.komga_logout_confirm_title),
                        color = LocalGlassTokens.current.ink,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(MR.strings.komga_logout_confirm_message),
                        color = LocalGlassTokens.current.ink2,
                        fontSize = 12.5.sp,
                        lineHeight = 20.sp,
                    )
                    Spacer(Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassButton(
                            text = stringResource(MR.strings.action_cancel),
                            variant = GlassButtonVariant.GLASS,
                            modifier = Modifier.weight(1f),
                            onClick = { confirmLogout = false },
                        )
                        GlassButton(
                            text = stringResource(MR.strings.komga_logout),
                            variant = GlassButtonVariant.DANGER,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                confirmLogout = false
                                store.logout()
                            },
                        )
                    }
                }
            }
        }

        return listOf(
            Preference.PreferenceGroup(
                title = stringResource(MR.strings.komga_servers),
                preferenceItems = buildList {
                    servers.forEach { server ->
                        add(
                            Preference.PreferenceItem.TextPreference(
                                title = server.name.ifBlank { server.normalizedUrl },
                                subtitle = buildString {
                                    append(server.normalizedUrl)
                                    if (server.username.isNotBlank()) {
                                        append(" · ")
                                        append(server.username)
                                    }
                                },
                                onClick = {
                                    editingServer = server
                                    showEditor = true
                                },
                            ),
                        )
                    }
                    add(
                        Preference.PreferenceItem.TextPreference(
                            title = stringResource(MR.strings.komga_add_server),
                            subtitle = stringResource(MR.strings.komga_add_server_summary),
                            onClick = {
                                editingServer = null
                                showEditor = true
                            },
                        ),
                    )
                    add(
                        Preference.PreferenceItem.TextPreference(
                            title = stringResource(MR.strings.komga_logout),
                            subtitle = stringResource(MR.strings.komga_logout_summary),
                            onClick = { confirmLogout = true },
                        ),
                    )
                },
            ),
            Preference.PreferenceGroup(
                title = stringResource(MR.strings.komga_usage),
                preferenceItems = listOf(
                    Preference.PreferenceItem.TextPreference(
                        title = stringResource(MR.strings.komga_sync_library),
                        subtitle = stringResource(MR.strings.komga_sync_library_summary),
                        widget = { KomgaSyncStatusIcon(state = syncState) },
                        onClick = {
                            if (syncState != KomgaSyncState.SYNCING) {
                                syncState = KomgaSyncState.SYNCING
                                scope.launch {
                                    try {
                                        librarySync.sync(force = true)
                                        syncState = KomgaSyncState.SUCCESS
                                        performOutcomeHaptic(view, success = true)
                                        delay(2_200)
                                        syncState = KomgaSyncState.IDLE
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        syncState = KomgaSyncState.FAILED
                                        performOutcomeHaptic(view, success = false)
                                        context.toast(
                                            context.stringResource(
                                                MR.strings.komga_sync_failed,
                                                e.message ?: e.javaClass.simpleName,
                                            ),
                                        )
                                    }
                                }
                            }
                        },
                    ),
                    Preference.PreferenceItem.TextPreference(
                        title = stringResource(MR.strings.komga_usage_title),
                        subtitle = stringResource(MR.strings.komga_usage_summary),
                    ),
                ),
            ),
        )
    }
}

private enum class KomgaSyncState { IDLE, SYNCING, SUCCESS, FAILED }

/**
 * Draws transient status inside the preference row's existing 16dp end inset. The outer
 * zero-size slot preserves the exact text width and row height of the original layout.
 */
@Composable
private fun KomgaSyncStatusIcon(state: KomgaSyncState) {
    val tokens = LocalGlassTokens.current
    Box(modifier = Modifier.size(0.dp), contentAlignment = Alignment.CenterEnd) {
        Crossfade(
            targetState = state,
            modifier = Modifier.requiredSize(16.dp),
            animationSpec = tween(durationMillis = 140),
            label = "komgaSyncStatus",
        ) { value ->
            when (value) {
                KomgaSyncState.IDLE -> Box(Modifier.size(16.dp))
                KomgaSyncState.SYNCING -> CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    color = tokens.accent,
                    strokeWidth = 1.5.dp,
                )
                KomgaSyncState.SUCCESS -> Icon(
                    imageVector = MaterialSymbols.RoundedFilled.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = tokens.mint,
                )
                KomgaSyncState.FAILED -> Icon(
                    imageVector = MaterialSymbols.Rounded.Error,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = tokens.rose,
                )
            }
        }
    }
}

private fun performOutcomeHaptic(view: View, success: Boolean) {
    val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        if (success) android.view.HapticFeedbackConstants.CONFIRM else android.view.HapticFeedbackConstants.LONG_PRESS
    } else {
        android.view.HapticFeedbackConstants.LONG_PRESS
    }
    view.performHapticFeedback(type)
}

@Composable
private fun KomgaServerEditorDialog(
    initial: KomgaServer?,
    onDismiss: () -> Unit,
    onSave: (KomgaServer) -> Unit,
    onDelete: (KomgaServer) -> Unit,
    onTest: suspend (KomgaServer) -> Result<String>,
) {
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
    var url by remember(initial) { mutableStateOf(initial?.url.orEmpty()) }
    var username by remember(initial) { mutableStateOf(initial?.username.orEmpty()) }
    var password by remember(initial) { mutableStateOf(initial?.password.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    var testResult by remember { mutableStateOf<Result<String>?>(null) }
    var testing by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val tokens = LocalGlassTokens.current
    val invalidUrlMessage = stringResource(MR.strings.komga_invalid_url)

    fun buildServer(): KomgaServer? {
        val trimmedUrl = url.trim().trimEnd('/')
        val parsed = if (trimmedUrl.startsWith("http://") || trimmedUrl.startsWith("https://")) {
            trimmedUrl.toHttpUrlOrNull()
        } else {
            null
        }
        if (parsed == null) {
            error = invalidUrlMessage
            return null
        }
        return KomgaServer(
            id = initial?.id ?: UUID.randomUUID().toString(),
            name = name.trim().ifBlank { parsed.host },
            url = parsed.toString().trimEnd('/'),
            username = username.trim(),
            password = password,
        )
    }

    if (confirmDelete && initial != null) {
        GlassDialog(onDismissRequest = { confirmDelete = false }) {
            Column(modifier = Modifier.padding(22.dp)) {
                Text(
                    text = stringResource(MR.strings.komga_delete_server),
                    color = tokens.ink,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(MR.strings.komga_delete_server_confirm),
                    color = tokens.ink2,
                    fontSize = 12.5.sp,
                    lineHeight = 20.sp,
                )
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassButton(
                        text = stringResource(MR.strings.action_cancel),
                        variant = GlassButtonVariant.GLASS,
                        modifier = Modifier.weight(1f),
                        onClick = { confirmDelete = false },
                    )
                    GlassButton(
                        text = stringResource(MR.strings.action_delete),
                        variant = GlassButtonVariant.DANGER,
                        modifier = Modifier.weight(1f),
                        onClick = { onDelete(initial) },
                    )
                }
            }
        }
        return
    }

    GlassDialog(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.padding(22.dp)) {
            Text(
                text = stringResource(
                    if (initial ==
                        null
                    ) {
                        MR.strings.komga_add_server
                    } else {
                        MR.strings.komga_edit_server
                    },
                ),
                color = tokens.ink,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(14.dp))
            GlassTextField(
                value = name,
                onValueChange = { name = it },
                label = stringResource(MR.strings.komga_server_name),
                error = error != null,
            )
            Spacer(Modifier.height(10.dp))
            GlassTextField(
                value = url,
                onValueChange = {
                    url = it
                    error = null
                },
                label = stringResource(MR.strings.komga_server_url),
                error = error != null,
                keyboardType = KeyboardType.Uri,
            )
            Spacer(Modifier.height(10.dp))
            GlassTextField(
                value = username,
                onValueChange = { username = it },
                label = stringResource(MR.strings.komga_server_username),
            )
            Spacer(Modifier.height(10.dp))
            GlassTextField(
                value = password,
                onValueChange = { password = it },
                label = stringResource(MR.strings.komga_server_password),
                password = true,
                keyboardType = KeyboardType.Password,
            )
            error?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = tokens.rose, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            testResult?.let { result ->
                Spacer(Modifier.height(8.dp))
                val message = result.fold(
                    onSuccess = { stringResource(MR.strings.komga_test_success, it) },
                    onFailure = { stringResource(MR.strings.komga_test_failed, it.message ?: it.javaClass.simpleName) },
                )
                Text(
                    message,
                    color = if (result.isSuccess) tokens.mint else tokens.rose,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton(
                    text = stringResource(if (testing) MR.strings.komga_testing else MR.strings.komga_test),
                    variant = GlassButtonVariant.GLASS,
                    modifier = Modifier.weight(1f),
                    enabled = !testing,
                    onClick = {
                        val server = buildServer() ?: return@GlassButton
                        testing = true
                        testResult = null
                        scope.launch {
                            testResult = onTest(server)
                            testing = false
                            performOutcomeHaptic(view, success = testResult?.isSuccess == true)
                        }
                    },
                )
                if (initial != null) {
                    GlassButton(
                        text = stringResource(MR.strings.action_delete),
                        variant = GlassButtonVariant.DANGER,
                        modifier = Modifier.weight(1f),
                        onClick = { confirmDelete = true },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassButton(
                    text = stringResource(MR.strings.action_cancel),
                    variant = GlassButtonVariant.GLASS,
                    modifier = Modifier.weight(1f),
                    onClick = onDismiss,
                )
                GlassButton(
                    text = stringResource(MR.strings.action_save),
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val server = buildServer() ?: return@GlassButton
                        onSave(server)
                    },
                )
            }
        }
    }
}
