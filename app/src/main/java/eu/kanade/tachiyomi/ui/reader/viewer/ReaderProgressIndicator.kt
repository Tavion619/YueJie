package eu.kanade.tachiyomi.ui.reader.viewer

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import androidx.annotation.IntRange
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.core.view.isVisible
import com.google.android.material.progressindicator.CircularProgressIndicator
import eu.kanade.presentation.theme.TachiyomiTheme
import tachiyomi.presentation.core.components.CombinedCircularProgressIndicator
import tachiyomi.presentation.core.glass.glassSkin

/**
 * A wrapper for [CircularProgressIndicator] that always rotates.
 *
 * By always rotating we give the feedback to the user that the application isn't 'stuck'.
 */
class ReaderProgressIndicator @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : AbstractComposeView(context, attrs, defStyleAttr) {

    init {
        layoutParams = centeredLayoutParams()
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
    }

    /**
     * Explicit centered params must be passed to [android.view.ViewGroup.addView] (2-arg),
     * which otherwise replaces this view's layout params with MATCH_PARENT at top-start.
     */
    fun centeredLayoutParams(): FrameLayout.LayoutParams =
        FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER)

    private var progress by mutableFloatStateOf(0f)

    @Composable
    override fun Content() {
        TachiyomiTheme(aurora = false, glassContainer = false) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CombinedCircularProgressIndicator(progress = { progress })
                    val percent = (progress * 100).toInt()
                    val label = when (percent) {
                        in 1..99 -> "$percent%"
                        100 -> context.getString(eu.kanade.tachiyomi.R.string.yj_decode)
                        else -> context.getString(eu.kanade.tachiyomi.R.string.yj_load)
                    }
                    androidx.compose.material3.Surface(
                        modifier = Modifier.glassSkin(floating = true),
                        color = androidx.compose.ui.graphics.Color.Transparent,
                        contentColor = tachiyomi.presentation.core.glass.LocalGlassTokens.current.ink,
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
                    ) {
                        androidx.compose.material3.Text(
                            label,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        }
    }

    fun show() {
        isVisible = true
    }

    fun hide() {
        isVisible = false
    }

    fun setProgress(@IntRange(from = 0, to = 100) progress: Int) {
        this.progress = progress / 100f
    }
}
