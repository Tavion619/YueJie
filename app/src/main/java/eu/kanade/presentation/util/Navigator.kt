package eu.kanade.presentation.util

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.core.screen.uniqueScreenKey
import cafe.adriel.voyager.core.stack.StackEvent
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.transitions.ScreenTransitionContent
import dev.chrisbanes.haze.glass.hazeGlassContainer
import eu.kanade.presentation.glass.GlassAuroraBackground
import eu.kanade.tachiyomi.ui.manga.MangaScreen

/**
 * For invoking back press to the parent activity
 */
val LocalBackPress: ProvidableCompositionLocal<(() -> Unit)?> = staticCompositionLocalOf { null }

interface Tab : cafe.adriel.voyager.navigator.tab.Tab {
    suspend fun onReselect(navigator: Navigator) {}
}

abstract class Screen : Screen {

    override val key: ScreenKey = uniqueScreenKey
}

interface AssistContentScreen {
    fun onProvideAssistUrl(): String?
}

@Composable
fun DefaultNavigatorScreenTransition(
    navigator: Navigator,
    modifier: Modifier = Modifier,
) {
    ScreenTransition(
        navigator = navigator,
        transition = {
            // Carousel-style horizontal slide: the incoming screen enters from one side while the
            // outgoing screen leaves through the other side at the same speed. Both pages are the
            // same width, so they stay exactly adjacent and never overlap (their transparent
            // backgrounds share the same aurora). No alpha is animated anywhere, so liquid-glass
            // cards stay fully opaque while moving and leave no pale skeleton / afterimage.
            val forward = navigator.lastEvent != StackEvent.Pop
            slideInHorizontally(
                animationSpec = tween(
                    durationMillis = SCREEN_SLIDE_MILLIS,
                    easing = EaseOut,
                ),
                initialOffsetX = { width -> if (forward) width else -width },
            ) togetherWith slideOutHorizontally(
                animationSpec = tween(
                    durationMillis = SCREEN_SLIDE_MILLIS,
                    easing = EaseOut,
                ),
                targetOffsetX = { width -> if (forward) -width else width },
            )
        },
        modifier = modifier.clipToBounds(),
    )
}

private const val SCREEN_SLIDE_MILLIS = 185

@Composable
fun ScreenTransition(
    navigator: Navigator,
    transition: AnimatedContentTransitionScope<Screen>.() -> ContentTransform,
    modifier: Modifier = Modifier,
    content: ScreenTransitionContent = { it.Content() },
) {
    androidx.compose.animation.SharedTransitionLayout(modifier = modifier) {
        val shared = this
        AnimatedContent(
            targetState = navigator.lastItem,
            contentKey = { it.key },
            transitionSpec = transition,
            label = "transition",
        ) { screen ->
            val visibility = this
            androidx.compose.runtime.CompositionLocalProvider(LocalCoverScope provides (shared to visibility)) {
                navigator.saveableState("transition", screen) {
                    if (screen is MangaScreen) {
                        // The detail backdrop travels with its content, isolating the transparent
                        // gaps between cover, actions and synopsis from the outgoing page.
                        Box(Modifier.fillMaxSize().clipToBounds()) {
                            GlassAuroraBackground(Modifier.matchParentSize())
                            Box(Modifier.fillMaxSize().hazeGlassContainer()) { content(screen) }
                        }
                    } else {
                        content(screen)
                    }
                }
            }
        }
    }
    BackHandler(enabled = navigator.canPop, onBack = navigator::pop)
}

private typealias CoverScope = Pair<
    androidx.compose.animation.SharedTransitionScope,
    androidx.compose.animation.AnimatedVisibilityScope,
    >
private val LocalCoverScope = staticCompositionLocalOf<CoverScope?> { null }

@Composable
internal fun Modifier.travelCover(id: Long): Modifier {
    val (shared, visibility) = LocalCoverScope.current ?: return this
    return with(shared) {
        this@travelCover.sharedElement(
            sharedContentState = rememberSharedContentState("book:$id"),
            animatedVisibilityScope = visibility,
            renderInOverlayDuringTransition = true,
            boundsTransform = { _, _ -> tween(SCREEN_SLIDE_MILLIS, easing = EaseOut) },
        )
    }
}
