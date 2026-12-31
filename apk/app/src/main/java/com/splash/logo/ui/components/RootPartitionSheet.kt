package com.splash.logo.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.splash.logo.root.FlashVerificationResult
import com.splash.logo.root.LogoSlot
import com.splash.logo.root.PartitionTarget
import com.splash.logo.root.RootEnvironment
import com.splash.logo.ui.formatByteSize
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RootPartitionSheet(
  rootEnv: RootEnvironment?,
  selectedPartitionIndex: Int,
  isBusy: Boolean,
  busyMessage: String?,
  lastFlashResult: FlashVerificationResult?,
  showRebootDialog: Boolean,
  rebootDialogMessage: String?,
  onSelectPartition: (Int) -> Unit,
  onRefreshRoot: () -> Unit,
  onLoadPartition: (PartitionTarget) -> Unit,
  onFlashLogoFile: (List<PartitionTarget>) -> Unit,
  onBackupPartition: (PartitionTarget) -> Unit,
  onExportBackup: () -> Unit,
  onRestoreBackup: () -> Unit,
  onRequestReboot: () -> Unit,
  onConfirmReboot: () -> Unit,
  onDismissReboot: () -> Unit,
  onDismiss: () -> Unit,
) {
  var pendingFlashTargets by remember { mutableStateOf<List<PartitionTarget>>(emptyList()) }
  var pendingBackupTarget by remember { mutableStateOf<PartitionTarget?>(null) }
  var confirmRestore by remember { mutableStateOf(false) }
  val hasNestedDialog =
    pendingFlashTargets.isNotEmpty() ||
      pendingBackupTarget != null ||
      confirmRestore ||
      showRebootDialog

  Box(modifier = Modifier.fillMaxSize()) {
    Box(
      modifier =
        Modifier.fillMaxSize()
          .realtimeBlur(active = hasNestedDialog, radius = 10.dp)
    ) {
      FrostedBottomSheet(
        onDismiss = { if (!isBusy) onDismiss() },
        dismissEnabled = !isBusy,
      ) {
        Box(modifier = Modifier.fillMaxWidth()) {
      Column(
        modifier =
          Modifier.fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 24.dp)
            .padding(bottom = 24.dp)
      ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            Icons.Rounded.FlashOn,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
          )
          Spacer(Modifier.width(10.dp))
          Text(
            text = "logo.img Flasher",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
          )
        }
        FilledTonalButton(
          onClick = onRefreshRoot,
          enabled = !isBusy,
          shape = CircleShape,
          contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
          modifier = Modifier.testTag("root_refresh_button"),
        ) {
          Icon(
            Icons.Rounded.Refresh,
            contentDescription = "Re-check root",
            modifier = Modifier.size(18.dp),
          )
        }
      }

      Spacer(Modifier.height(12.dp))

      Surface(
        shape = RoundedCornerShape(20.dp),
        color =
          if (rootEnv?.isRooted == true) MaterialTheme.colorScheme.primaryContainer
          else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = rootEnv?.statusMessage ?: "Checking su access…",
          style = MaterialTheme.typography.bodyMedium,
          color =
            if (rootEnv?.isRooted == true) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(16.dp),
        )
      }

      if (rootEnv?.isRooted == true && rootEnv.partitions.isNotEmpty()) {
        Spacer(Modifier.height(16.dp))
        Text(
          text = "Target Partition (Slot A/B)",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
          rootEnv.partitions.forEachIndexed { idx, part ->
            val label =
              buildString {
                append(part.slot.name.replace("SLOT_", "Slot ").replace("SINGLE", "logo"))
                if (part.isActiveSlot) append(" ★")
              }
            SegmentedButton(
              shape =
                SegmentedButtonDefaults.itemShape(index = idx, count = rootEnv.partitions.size),
              selected = idx == selectedPartitionIndex,
              onClick = { onSelectPartition(idx) },
            ) {
              Text(label, maxLines = 1)
            }
          }
        }

        val activePart = rootEnv.partitions.getOrNull(selectedPartitionIndex)
        val slotA = rootEnv.partitions.firstOrNull { it.slot == LogoSlot.SLOT_A }
        val slotB = rootEnv.partitions.firstOrNull { it.slot == LogoSlot.SLOT_B }
        val hasDualSlots = slotA != null && slotB != null

        if (activePart != null) {
          Spacer(Modifier.height(8.dp))
          Text(
            text =
              "${activePart.blockPath} · ${
                if (activePart.sizeBytes > 0) formatByteSize(activePart.sizeBytes) else "Unknown size"
              }",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )

          Spacer(Modifier.height(16.dp))

          Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(14.dp)) {
              Text(
                text = "Partition Actions",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Spacer(Modifier.height(10.dp))

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Button(
                  onClick = { pendingFlashTargets = listOf(activePart) },
                  enabled = !isBusy,
                  shape = CircleShape,
                  contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                  modifier =
                    Modifier.weight(1f)
                      .heightIn(min = 48.dp)
                      .testTag("root_flash_logo_button"),
                ) {
                  Icon(
                    Icons.Rounded.FlashOn,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(Modifier.width(6.dp))
                  Text("Flash Logo", maxLines = 1)
                }

                FilledTonalButton(
                  onClick = { pendingBackupTarget = activePart },
                  enabled = !isBusy,
                  shape = CircleShape,
                  contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                  modifier =
                    Modifier.weight(1f)
                      .heightIn(min = 48.dp)
                      .testTag("root_backup_partition_button"),
                ) {
                  Icon(
                    Icons.Rounded.Backup,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(Modifier.width(6.dp))
                  Text("Backup", maxLines = 1)
                }
              }

              if (hasDualSlots && slotA != null && slotB != null) {
                Spacer(Modifier.height(10.dp))
                FilledTonalButton(
                  onClick = { pendingFlashTargets = listOf(slotA, slotB) },
                  enabled = !isBusy,
                  shape = CircleShape,
                  modifier =
                    Modifier.fillMaxWidth()
                      .heightIn(min = 48.dp)
                      .testTag("root_flash_both_slots_button"),
                ) {
                  Icon(
                    Icons.Rounded.AllInclusive,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(Modifier.width(8.dp))
                  Text("Flash Both Slots (A & B)")
                }
              }

              Spacer(Modifier.height(10.dp))

              OutlinedButton(
                onClick = { onLoadPartition(activePart) },
                enabled = !isBusy,
                shape = CircleShape,
                modifier =
                  Modifier.fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("root_load_partition_button"),
              ) {
                Icon(Icons.Rounded.Download, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Load ${activePart.slot.label} into Editor")
              }
            }
          }

          Spacer(Modifier.height(12.dp))

          OutlinedButton(
            onClick = onRequestReboot,
            enabled = !isBusy,
            shape = CircleShape,
            modifier =
              Modifier.fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("root_reboot_button"),
          ) {
            Icon(Icons.Rounded.RestartAlt, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Reboot Device")
          }
        }
      }

      val backup = rootEnv?.latestBackup
      if (backup != null) {
          Column {
            Spacer(Modifier.height(16.dp))
            Card(
              shape = RoundedCornerShape(22.dp),
              colors =
                CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.padding(16.dp)) {
                Text("Saved Partition Backup", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                val timeStr = DateFormat.getDateTimeInstance().format(Date(backup.timestampMillis))
                Text(
                  text = "${backup.slotLabel} · ${formatByteSize(backup.byteSize.toLong())} · $timeStr",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                  text = "SHA-256: ${backup.sha256.take(24)}…",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  OutlinedButton(
                    onClick = { confirmRestore = true },
                    enabled = rootEnv.isRooted && !isBusy,
                    shape = CircleShape,
                    modifier =
                      Modifier.weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("root_restore_backup_button"),
                  ) {
                    Icon(
                      Icons.Rounded.Restore,
                      contentDescription = null,
                      modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Restore", maxLines = 1)
                  }

                  FilledTonalButton(
                    onClick = onExportBackup,
                    enabled = !isBusy,
                    shape = CircleShape,
                    modifier =
                      Modifier.weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("root_export_backup_button"),
                  ) {
                    Icon(
                      Icons.Rounded.SaveAlt,
                      contentDescription = null,
                      modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Save Copy", maxLines = 1)
                  }
                }
              }
            }
          }
      }

      if (lastFlashResult != null) {
          Column {
            Spacer(Modifier.height(14.dp))
            Surface(
              shape = RoundedCornerShape(20.dp),
              color =
                if (lastFlashResult.verified) MaterialTheme.colorScheme.tertiaryContainer
                else MaterialTheme.colorScheme.errorContainer,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.Top,
              ) {
                Icon(
                  imageVector =
                    if (lastFlashResult.verified) Icons.Rounded.VerifiedUser else Icons.Rounded.Warning,
                  contentDescription = null,
                  tint =
                    if (lastFlashResult.verified) MaterialTheme.colorScheme.onTertiaryContainer
                    else MaterialTheme.colorScheme.onErrorContainer,
                )
                Spacer(Modifier.width(10.dp))
                Column {
                  Text(
                    text =
                      if (lastFlashResult.verified) "Partition SHA-256 Verified"
                      else "SHA-256 Mismatch Detected",
                    style = MaterialTheme.typography.titleSmall,
                    color =
                      if (lastFlashResult.verified) MaterialTheme.colorScheme.onTertiaryContainer
                      else MaterialTheme.colorScheme.onErrorContainer,
                  )
                  Text(
                    text = "Expected: ${lastFlashResult.expectedSha256.take(20)}…",
                    style = MaterialTheme.typography.labelSmall,
                  )
                  Text(
                    text = "Actual:   ${lastFlashResult.actualSha256.take(20)}…",
                    style = MaterialTheme.typography.labelSmall,
                  )
                }
              }
            }
          }
      }
    }

      androidx.compose.animation.AnimatedVisibility(
        visible = isBusy,
        enter = fadeIn(animationSpec = tween(140)),
        exit = fadeOut(animationSpec = tween(110)),
        modifier = Modifier.align(Alignment.TopCenter),
      ) {
        BusyProgressBanner(
          message = busyMessage ?: "Working…",
          modifier = Modifier.padding(horizontal = 24.dp),
        )
      }
    }
      }
    }

  if (pendingFlashTargets.isNotEmpty()) {
    val isDual = pendingFlashTargets.size > 1
    val targetTitle = if (isDual) "Both Slots (A & B)" else pendingFlashTargets.first().slot.label
    val targetMessage =
      if (isDual) {
        "Select a logo.img file to flash to both Slot A and Slot B with SHA-256 verification."
      } else {
        "Select a logo.img file to flash to $targetTitle with SHA-256 verification."
      }
    BlurredConfirmDialog(
      title = "Flash $targetTitle?",
      message = targetMessage,
      confirmLabel = "Choose File",
      dismissLabel = "Cancel",
      icon = if (isDual) Icons.Rounded.AllInclusive else Icons.Rounded.FlashOn,
      onConfirm = {
        val targets = pendingFlashTargets
        pendingFlashTargets = emptyList()
        onFlashLogoFile(targets)
      },
      onDismiss = { pendingFlashTargets = emptyList() },
      confirmTestTag = "confirm_flash_logo_button",
      dismissTestTag = "cancel_flash_logo_button",
    )
  }

  pendingBackupTarget?.let { target ->
    BlurredConfirmDialog(
      title = "Backup ${target.slot.label}?",
      message = "Save a verified backup image of ${target.slot.label}.",
      confirmLabel = "Backup Now",
      dismissLabel = "Cancel",
      icon = Icons.Rounded.Backup,
      onConfirm = {
        pendingBackupTarget = null
        onBackupPartition(target)
      },
      onDismiss = { pendingBackupTarget = null },
      confirmTestTag = "confirm_backup_button",
      dismissTestTag = "cancel_backup_button",
    )
  }

  if (confirmRestore) {
    BlurredConfirmDialog(
      title = "Restore Backup?",
      message = "Restore saved backup to ${rootEnv?.latestBackup?.slotLabel ?: "logo"}?",
      confirmLabel = "Restore",
      dismissLabel = "Cancel",
      icon = Icons.Rounded.Restore,
      onConfirm = {
        confirmRestore = false
        onRestoreBackup()
      },
      onDismiss = { confirmRestore = false },
      confirmTestTag = "confirm_restore_button",
      dismissTestTag = "cancel_restore_button",
    )
  }

  if (showRebootDialog) {
    BlurredConfirmDialog(
      title = "Reboot Device?",
      message = rebootDialogMessage ?: "Reboot your device now?",
      confirmLabel = "Reboot",
      dismissLabel = "Later",
      icon = Icons.Rounded.RestartAlt,
      onConfirm = onConfirmReboot,
      onDismiss = onDismissReboot,
      confirmTestTag = "confirm_reboot_button",
      dismissTestTag = "later_reboot_button",
    )
  }
  }
}
