package com.switchtowork.claudify.ui.pebble

import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset

/**
 * PebbleTube's motion, in one place: the page slide, the tab fade-through, the press spring and the
 * list-item fade/placement specs. Taken from PebbleTube's NavigationMotion and interaction modifiers.
 */
object PebbleMotion {
    /** A page sliding in or out: critically damped, settling in about 250 ms. */
    val PageSlide: FiniteAnimationSpec<IntOffset> =
        spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 500f,
            visibilityThreshold = IntOffset(1, 1),
        )

    /** Material's fade-through between top-level destinations: the old one leaves in the first 30%. */
    val TabFadeOut: FiniteAnimationSpec<Float> = tween(90, easing = FastOutLinearInEasing)

    /** The new destination of a fade-through, arriving over the remaining 70%. */
    val TabFadeIn: FiniteAnimationSpec<Float> = tween(210, delayMillis = 90, easing = LinearOutSlowInEasing)

    /** List items entering, leaving and moving. */
    val ItemFadeIn: FiniteAnimationSpec<Float> = tween(300, easing = LinearOutSlowInEasing)

    val ItemFadeOut: FiniteAnimationSpec<Float> = tween(200, easing = FastOutLinearInEasing)

    val Placement: FiniteAnimationSpec<IntOffset> =
        spring(
            dampingRatio = 0.8f,
            stiffness = Spring.StiffnessLow,
            visibilityThreshold = IntOffset(1, 1),
        )

    /** A press: quick spring down to 0.97 and back. */
    val Press: FiniteAnimationSpec<Float> =
        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)

    /** The little pop a control makes when it becomes usable (the send button with text in the box). */
    val Pop: FiniteAnimationSpec<Float> =
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)
}

/** Shrinks slightly while pressed — the tactile feedback PebbleTube's buttons have. */
@Composable
fun Modifier.pressScale(interactionSource: MutableInteractionSource, pressedScale: Float = 0.97f): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed) pressedScale else 1f, PebbleMotion.Press, label = "pressScale")
    return this.graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/** Fade + slide for list items as they enter, leave and move (PebbleTube's animateMediaListItem). */
fun LazyItemScope.animateListItem(): Modifier =
    Modifier.animateItem(
        fadeInSpec = PebbleMotion.ItemFadeIn,
        fadeOutSpec = PebbleMotion.ItemFadeOut,
        placementSpec = PebbleMotion.Placement,
    )
