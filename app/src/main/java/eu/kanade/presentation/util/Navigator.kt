package eu.kanade.presentation.util

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.core.screen.uniqueScreenKey
import cafe.adriel.voyager.core.stack.StackEvent
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.transitions.ScreenTransitionContent
import dev.chrisbanes.haze.glass.hazeGlassContainer
import eu.kanade.presentation.glass.GlassAuroraBackground
import eu.kanade.tachiyomi.ui.home.HomeScreen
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
        val target = navigator.lastItem
        val pages = updateTransition(target, label = "page stack")
        // Retain only the direct parent of detail. An unplaced page has no draw, input or semantics.
        val home = target == HomeScreen
        val detail = target is MangaScreen && navigator.items.getOrNull(navigator.items.lastIndex - 1) == HomeScreen
        val offset = pages.animateFloat(transitionSpec = {
            tween(SCREEN_SLIDE_MILLIS, easing = EaseOut)
        }, label = "home slide") {
            if (it == HomeScreen) 0f else -1f
        }
        if (home || detail || pages.currentState == HomeScreen) {
            val placed = home || pages.currentState == HomeScreen || pages.isRunning
            val selected = (target as? MangaScreen)?.mangaId
            val selection = androidx.compose.runtime.rememberUpdatedState(selected)
            val cover = remember(shared) { HomeCover(shared, selection) }
            Box(
                Modifier.fillMaxSize().layout { measurable, constraints ->
                    val page = measurable.measure(constraints)
                    layout(page.width, page.height) { if (placed) page.place(0, 0) }
                }.graphicsLayer { translationX = size.width * offset.value },
            ) {
                androidx.compose.runtime.CompositionLocalProvider(LocalHomeCover provides cover) {
                    navigator.saveableState("transition", HomeScreen) { HomeScreen.Content() }
                }
            }
        }
        pages.AnimatedContent(
            contentKey = { it.key },
            transitionSpec = transition,
        ) { screen ->
            if (screen == HomeScreen) {
                Box(Modifier.fillMaxSize())
                return@AnimatedContent
            }
            val visibility = this
            val scope = androidx.compose.runtime.remember(shared, visibility) { shared to visibility }
            val animation = visibility.transition
            eu.kanade.tachiyomi.ui.base.activity.MotionHint(
                animation.currentState != animation.targetState || animation.isRunning,
            )
            androidx.compose.runtime.CompositionLocalProvider(LocalCoverScope provides scope) {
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

private data class HomeCover(
    val shared: androidx.compose.animation.SharedTransitionScope,
    val selected: androidx.compose.runtime.State<Long?>,
)
private val LocalHomeCover = androidx.compose.runtime.compositionLocalOf<HomeCover?> { null }

@Composable
internal fun Modifier.travelCover(id: Long): Modifier {
    val home = LocalHomeCover.current
    if (home != null) {
        val shown = remember(home, id) { androidx.compose.runtime.derivedStateOf { home.selected.value != id } }
        return with(home.shared) {
            this@travelCover.sharedElementWithCallerManagedVisibility(
                sharedContentState = rememberSharedContentState("book:$id"),
                visible = shown.value,
                boundsTransform = { _, _ -> tween(SCREEN_SLIDE_MILLIS, easing = EaseOut) },
            )
        }
    }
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
