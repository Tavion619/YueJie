package eu.kanade.presentation.komga

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.glass.ContinuousRoundedCornerShape
import eu.kanade.presentation.glass.GlassButton
import eu.kanade.presentation.glass.GlassDepth
import eu.kanade.presentation.glass.GlassSurface
import eu.kanade.presentation.glass.GlassTextField
import eu.kanade.presentation.glass.LocalGlassTokens
import eu.kanade.tachiyomi.source.komga.KomgaServer
import kotlinx.coroutines.launch
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.ArrowForward
import mihon.icons.materialsymbols.rounded.LocalLibrary
import mihon.icons.materialsymbols.rounded.MobileLockPortrait
import mihon.icons.materialsymbols.rounded.Person
import mihon.icons.materialsymbols.roundedfilled.Visibility
import mihon.icons.materialsymbols.roundedfilled.VisibilityOff
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/**
 * Full-screen gate shown until the user has successfully signed in to a Komga server.
 */
@Composable
fun KomgaLoginScreen(
    initialServer: KomgaServer?,
    onLogin: suspend (url: String, username: String, password: String) -> Result<Unit>,
) {
    var url by remember { mutableStateOf(initialServer?.normalizedUrl.orEmpty()) }
    var username by remember { mutableStateOf(initialServer?.username.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }
    var loginError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val tokens = LocalGlassTokens.current

    val invalidUrlMessage = stringResource(MR.strings.komga_invalid_url)
    val usernameRequiredMessage = stringResource(MR.strings.komga_login_username_required)

    fun submit() {
        if (loading) return
        val trimmedUrl = url.trim().trimEnd('/')
        val parsed = if (trimmedUrl.startsWith("http://") || trimmedUrl.startsWith("https://")) {
            trimmedUrl.toHttpUrlOrNull()
        } else {
            null
        }
        if (parsed == null) {
            validationError = invalidUrlMessage
            return
        }
        if (username.isBlank()) {
            validationError = usernameRequiredMessage
            return
        }
        validationError = null
        loginError = null
        loading = true
        val normalizedUrl = parsed.toString().trimEnd('/')
        val loginName = username.trim()
        scope.launch {
            val result = onLogin(normalizedUrl, loginName, password)
            loading = false
            result.onFailure { loginError = it.message ?: it.javaClass.simpleName }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .systemBarsPadding()
            .imePadding()
            .padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            val badgeShape = remember { ContinuousRoundedCornerShape(22.dp) }
            Icon(
                imageVector = MaterialSymbols.Rounded.LocalLibrary,
                contentDescription = null,
                tint = androidx.compose.ui.graphics.Color.White,
                modifier = Modifier
                    .size(64.dp)
                    .background(Brush.verticalGradient(listOf(tokens.primaryFrom, tokens.primaryTo)), badgeShape)
                    .padding(16.dp),
            )
            Spacer(Modifier.height(22.dp))
            Text(
                text = "Komga",
                color = tokens.ink,
                fontSize = 34.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-1.2).sp,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(MR.strings.komga_login_subtitle),
                color = tokens.ink2,
                fontSize = 14.sp,
                lineHeight = 22.sp,
            )
            Text(
                text = stringResource(MR.strings.komga_login_subtitle_app),
                color = tokens.ink3,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 2.dp),
            )
            Spacer(Modifier.height(24.dp))

            GlassSurface(
                modifier = Modifier.fillMaxWidth(),
                depth = GlassDepth.HERO,
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    GlassTextField(
                        value = url,
                        onValueChange = {
                            url = it
                            validationError = null
                            loginError = null
                        },
                        label = stringResource(MR.strings.komga_server_url),
                        leadingIcon = MaterialSymbols.Rounded.LocalLibrary,
                        error = validationError != null && url.isBlank(),
                        keyboardType = KeyboardType.Uri,
                    )
                    Spacer(Modifier.height(12.dp))
                    GlassTextField(
                        value = username,
                        onValueChange = {
                            username = it
                            validationError = null
                            loginError = null
                        },
                        label = stringResource(MR.strings.komga_server_username),
                        leadingIcon = MaterialSymbols.Rounded.Person,
                        error = validationError != null && username.isBlank(),
                    )
                    Spacer(Modifier.height(12.dp))
                    GlassTextField(
                        value = password,
                        onValueChange = {
                            password = it
                            loginError = null
                        },
                        label = stringResource(MR.strings.komga_server_password),
                        leadingIcon = MaterialSymbols.Rounded.MobileLockPortrait,
                        trailingIcon = if (passwordVisible) {
                            MaterialSymbols.RoundedFilled.VisibilityOff
                        } else {
                            MaterialSymbols.RoundedFilled.Visibility
                        },
                        trailingIconOnClick = { passwordVisible = !passwordVisible },
                        password = true,
                        passwordVisible = passwordVisible,
                        keyboardType = KeyboardType.Password,
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                    )
                    val errorText = validationError ?: loginError?.let {
                        stringResource(MR.strings.komga_login_failed, it)
                    }
                    if (errorText != null) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = errorText,
                            color = tokens.rose,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp, 12.dp)
                                .background(
                                    tokens.rose.copy(alpha = 0.12f),
                                    ContinuousRoundedCornerShape(14.dp),
                                ),
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    GlassButton(
                        text = stringResource(
                            if (loading) MR.strings.komga_login_in_progress else MR.strings.komga_login_action,
                        ),
                        icon = MaterialSymbols.AutoMirroredRounded.ArrowForward,
                        fillWidth = true,
                        onClick = { submit() },
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(MR.strings.komga_login_footer),
                color = tokens.ink3,
                fontSize = 11.5.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
