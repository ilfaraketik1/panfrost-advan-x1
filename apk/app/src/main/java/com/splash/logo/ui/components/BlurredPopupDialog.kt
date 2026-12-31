package com.splash.logo.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun BlurredConfirmDialog(
  title: String,
  message: String,
  confirmLabel: String,
  dismissLabel: String,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
  icon: ImageVector? = null,
  isDestructive: Boolean = false,
  confirmTestTag: String = "dialog_confirm_button",
  dismissTestTag: String = "dialog_dismiss_button",
) {
  FrostedOverlayDialog(
    onDismiss = onDismiss,
    shape = RoundedCornerShape(24.dp),
    maxWidth = 380.dp,
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(22.dp)) {
      if (icon != null) {
        Surface(
          shape = RoundedCornerShape(14.dp),
          color =
            if (isDestructive) MaterialTheme.colorScheme.errorContainer
            else MaterialTheme.colorScheme.primaryContainer,
          modifier = Modifier.size(44.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = icon,
              contentDescription = null,
              tint =
                if (isDestructive) MaterialTheme.colorScheme.onErrorContainer
                else MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.size(22.dp),
            )
          }
        }
        Spacer(Modifier.height(14.dp))
      }

      Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
      )

      Spacer(Modifier.height(8.dp))

      Text(
        text = message,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      Spacer(Modifier.height(20.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        TextButton(
          onClick = onDismiss,
          shape = CircleShape,
          modifier = Modifier.testTag(dismissTestTag),
        ) {
          Text(dismissLabel)
        }
        Button(
          onClick = onConfirm,
          shape = CircleShape,
          colors =
            if (isDestructive) {
              ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
              )
            } else {
              ButtonDefaults.buttonColors()
            },
          modifier = Modifier.testTag(confirmTestTag),
        ) {
          Text(confirmLabel)
        }
      }
    }
  }
}
