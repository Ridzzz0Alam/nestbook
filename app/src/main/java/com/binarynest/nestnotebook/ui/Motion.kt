package com.binarynest.nestnotebook.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset

// How things move. Android turns all of it off when the person has switched off animations.

/** Fast at first, then settles. */
private val settle = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
private const val SCREEN_MS = 340

/** Remembers the last active bottom-dock slot so the gliding indicator moves seamlessly across screens. */
internal object DockMotion {
    var lastIndex: Int = 0
}

/** For what follows a tap right away, such as the marker of the chosen tab. */
fun <T> snappy(threshold: T? = null) = spring(dampingRatio = 0.78f, stiffness = 420f, visibilityThreshold = threshold)

/** Smooth spring for gliding pill indicators that travel from one tab to another. */
fun <T> tabGlide(threshold: T? = null) = spring(dampingRatio = 0.76f, stiffness = 360f, visibilityThreshold = threshold)

/** A new screen comes in from the right, over the old one, which moves away more slowly. */
fun openEnter(): EnterTransition = slideInHorizontally(tween(SCREEN_MS, easing = settle)) { it }
fun openExit(): ExitTransition =
    slideOutHorizontally(tween(SCREEN_MS, easing = settle)) { -it / 4 } + fadeOut(tween(SCREEN_MS), targetAlpha = 0.6f)

/** The same, backwards. */
fun closeEnter(): EnterTransition =
    slideInHorizontally(tween(SCREEN_MS, easing = settle)) { -it / 4 } + fadeIn(tween(SCREEN_MS), initialAlpha = 0.6f)
fun closeExit(): ExitTransition = slideOutHorizontally(tween(SCREEN_MS, easing = settle)) { it }

/**
 * The page of the chosen tab. It glides smoothly from the side its tab is on while the previous tab recedes.
 * [content] must use the page it is given: the old one stays on screen for a moment. [position] says where its tab stands.
 */
@Composable
fun <T> TabContent(page: T, modifier: Modifier = Modifier, position: (T) -> Int, content: @Composable ColumnScope.(T) -> Unit) = AnimatedContent(
    targetState = page,
    modifier = modifier,
    transitionSpec = {
        val side = if (position(targetState) >= position(initialState)) 1 else -1
        val slide = spring(dampingRatio = 0.86f, stiffness = 360f, visibilityThreshold = IntOffset.VisibilityThreshold)
        val depth = tween<Float>(durationMillis = 260, easing = settle)
        (slideInHorizontally(slide) { (side * it * 0.85f).toInt() } +
            scaleIn(depth, initialScale = 0.97f) +
            fadeIn(tween(220, delayMillis = 20)))
            .togetherWith(
                slideOutHorizontally(slide) { (-side * it * 0.35f).toInt() } +
                    scaleOut(depth, targetScale = 0.97f) +
                    fadeOut(tween(170)),
            )
            .using(null)
    },
    label = "tab",
) { shown -> Column(Modifier.fillMaxSize()) { content(shown) } }
