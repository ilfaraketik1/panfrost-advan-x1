package com.splash.logo.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset

object ExpressiveMotion {
  fun <T> spatialSpring() =
    spring<T>(
      dampingRatio = 0.78f,
      stiffness = Spring.StiffnessMediumLow,
    )

  fun <T> crispSpring() =
    spring<T>(
      dampingRatio = 0.72f,
      stiffness = Spring.StiffnessMedium,
    )

  fun dpSpring() =
    spring<Dp>(
      dampingRatio = 0.78f,
      stiffness = Spring.StiffnessMediumLow,
    )

  fun intOffsetSpring() =
    spring<IntOffset>(
      dampingRatio = 0.78f,
      stiffness = Spring.StiffnessMediumLow,
    )
}

@Composable
fun Modifier.expressivePressScale(
  interactionSource: InteractionSource,
  pressedScale: Float = 0.965f,
): Modifier {
  val isPressed by interactionSource.collectIsPressedAsState()
  val scale by
    animateFloatAsState(
      targetValue = if (isPressed) pressedScale else 1f,
      animationSpec =
        spring(
          dampingRatio = 0.56f,
          stiffness = Spring.StiffnessMedium,
        ),
      label = "expressive_press_scale",
    )
  return this.graphicsLayer {
    scaleX = scale
    scaleY = scale
  }
}
