package com.splash.logo.ui.components

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Lightweight real-time hardware blur (Android 12+ RenderEffect) evaluated solely in the
 * graphicsLayer draw phase so scrolling and background layouts never recompose.
 */
fun Modifier.realtimeBlur(
  active: Boolean,
  radius: Dp = 12.dp,
): Modifier = composed {
  if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
    return@composed this
  }

  val density = LocalDensity.current
  val maxPx = with(density) { radius.toPx() }.coerceAtLeast(1f)
  val progress = remember { Animatable(if (active) 1f else 0f) }

  LaunchedEffect(active) {
    progress.animateTo(
      targetValue = if (active) 1f else 0f,
      animationSpec = tween(durationMillis = 130, easing = FastOutSlowInEasing),
    )
  }

  val stepEffects =
    remember(maxPx) {
      listOf(0.25f, 0.5f, 0.75f, 1f).map { ratio ->
        val r = (maxPx * ratio).coerceAtLeast(1f)
        RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP).asComposeRenderEffect()
      }
    }

  this.graphicsLayer {
    val p = progress.value
    renderEffect =
      when {
        p <= 0.02f -> null
        p < 0.35f -> stepEffects[0]
        p < 0.65f -> stepEffects[1]
        p < 0.90f -> stepEffects[2]
        else -> stepEffects[3]
      }
  }
}

@Composable
fun FrostedBottomSheet(
  onDismiss: () -> Unit,
  dismissEnabled: Boolean = true,
  shape: Shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
  content: @Composable ColumnScope.() -> Unit,
) {
  BackHandler(enabled = dismissEnabled) { onDismiss() }

  val scope = rememberCoroutineScope()
  val density = LocalDensity.current
  val dismissThresholdPx = with(density) { 100.dp.toPx() }
  val initialOffsetPx = with(density) { 420.dp.toPx() }

  val enterProgress = remember { Animatable(0f) }
  val dragOffsetY = remember { Animatable(0f) }

  LaunchedEffect(Unit) {
    enterProgress.animateTo(
      targetValue = 1f,
      animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow),
    )
  }

  fun closeAnimated() {
    if (!dismissEnabled) return
    scope.launch {
      enterProgress.animateTo(0f, animationSpec = tween(140, easing = FastOutSlowInEasing))
      onDismiss()
    }
  }

  val p = enterProgress.value.coerceIn(0f, 1f)

  Box(modifier = Modifier.fillMaxSize()) {
    Box(
      modifier =
        Modifier.fillMaxSize()
          .graphicsLayer { alpha = p }
          .background(Color.Black.copy(alpha = 0.28f))
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            enabled = dismissEnabled,
            onClick = { closeAnimated() },
          )
    )

    Surface(
      modifier =
        Modifier.align(Alignment.BottomCenter)
          .fillMaxWidth()
          .widthIn(max = 640.dp)
          .statusBarsPadding()
          .imePadding()
          .padding(top = 24.dp)
          .heightIn(min = 120.dp)
          .offset {
            val slideY = ((1f - p) * initialOffsetPx) + dragOffsetY.value
            IntOffset(0, slideY.roundToInt().coerceAtLeast(0))
          }
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = {},
          ),
      shape = shape,
      color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.96f),
      border =
        BorderStroke(
          1.dp,
          MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        ),
      shadowElevation = 12.dp,
    ) {
      Column(modifier = Modifier.fillMaxWidth()) {
        Box(
          modifier =
            Modifier.fillMaxWidth()
              .pointerInput(dismissEnabled) {
                detectVerticalDragGestures(
                  onVerticalDrag = { _, dragAmount ->
                    if (!dismissEnabled) return@detectVerticalDragGestures
                    scope.launch {
                      val next = (dragOffsetY.value + dragAmount).coerceAtLeast(0f)
                      dragOffsetY.snapTo(next)
                    }
                  },
                  onDragEnd = {
                    scope.launch {
                      if (dismissEnabled && dragOffsetY.value > dismissThresholdPx) {
                        enterProgress.animateTo(0f, tween(130))
                        onDismiss()
                      } else {
                        dragOffsetY.animateTo(
                          0f,
                          spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium),
                        )
                      }
                    }
                  },
                  onDragCancel = {
                    scope.launch { dragOffsetY.animateTo(0f, spring()) }
                  },
                )
              }
              .padding(top = 12.dp, bottom = 14.dp),
          contentAlignment = Alignment.Center,
        ) {
          Box(
            modifier =
              Modifier.width(38.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f))
          )
        }

        content()
      }
    }
  }
}

@Composable
fun FrostedOverlayDialog(
  onDismiss: () -> Unit,
  shape: Shape = RoundedCornerShape(24.dp),
  maxWidth: Dp = 360.dp,
  content: @Composable () -> Unit,
) {
  BackHandler { onDismiss() }

  val enterProgress = remember { Animatable(0f) }
  LaunchedEffect(Unit) {
    enterProgress.animateTo(
      targetValue = 1f,
      animationSpec = spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessMedium),
    )
  }

  val p = enterProgress.value.coerceIn(0f, 1f)

  Box(
    modifier = Modifier.fillMaxSize(),
    contentAlignment = Alignment.Center,
  ) {
    Box(
      modifier =
        Modifier.fillMaxSize()
          .graphicsLayer { alpha = p }
          .background(Color.Black.copy(alpha = 0.30f))
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onDismiss,
          )
    )

    Surface(
      modifier =
        Modifier.padding(horizontal = 24.dp)
          .widthIn(max = maxWidth)
          .fillMaxWidth()
          .graphicsLayer {
            alpha = p
            val s = 0.92f + (0.08f * p)
            scaleX = s
            scaleY = s
          }
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = {},
          ),
      shape = shape,
      color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
      shadowElevation = 12.dp,
    ) {
      content()
    }
  }
}
