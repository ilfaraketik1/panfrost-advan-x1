package com.splash.logo.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.splash.logo.codec.BuildOutput
import com.splash.logo.codec.FitMode
import com.splash.logo.codec.LogoEntryMeta
import com.splash.logo.codec.MtkLogoContainer
import com.splash.logo.root.RootEnvironment
import com.splash.logo.ui.GalleryFilter
import com.splash.logo.ui.formatByteSize
import com.splash.logo.ui.theme.MonoFontFamily

fun FitMode.icon(): ImageVector =
  when (this) {
    FitMode.FILL -> Icons.Rounded.Crop
    FitMode.FIT -> Icons.Rounded.FitScreen
    FitMode.STRETCH -> Icons.Rounded.AspectRatio
  }

@Composable
fun BusyProgressBanner(
  message: String,
  modifier: Modifier = Modifier,
) {
  Card(
    modifier = modifier.fillMaxWidth().widthIn(max = 520.dp).testTag("busy_progress_banner"),
    shape = RoundedCornerShape(22.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
    colors =
      CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
  ) {
    Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
      Text(
        text = message,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
      )
      Spacer(Modifier.height(8.dp))
      LinearProgressIndicator(
        modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
        color = MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
      )
    }
  }
}

@Composable
fun EmptyLogoWorkspace(
  rootEnv: RootEnvironment?,
  onOpenLogoImg: () -> Unit,
  onOpenRootSheet: () -> Unit,
  onOpenCredits: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  Box(
    modifier =
      modifier
        .fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 24.dp, vertical = 24.dp),
    contentAlignment = Alignment.Center,
  ) {
    Card(
      modifier = Modifier.fillMaxWidth().widthIn(max = 460.dp),
      shape = RoundedCornerShape(32.dp),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
      colors =
        CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Surface(
          modifier = Modifier.size(88.dp),
          shape = RoundedCornerShape(26.dp),
          color = MaterialTheme.colorScheme.primaryContainer,
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.Rounded.PhotoLibrary,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.size(44.dp),
            )
          }
        }

        Spacer(Modifier.height(20.dp))

        Text(
          text = "The Logo",
          style = MaterialTheme.typography.headlineLarge,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
          textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(6.dp))

        Text(
          text = "MediaTek Boot Logo Editor & Flasher",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )

        Spacer(Modifier.height(24.dp))

        Button(
          onClick = onOpenLogoImg,
          shape = CircleShape,
          contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
          modifier =
            Modifier.fillMaxWidth()
              .heightIn(min = 52.dp)
              .testTag("empty_open_logo_button"),
        ) {
          Icon(Icons.Rounded.FolderOpen, contentDescription = null)
          Spacer(Modifier.width(10.dp))
          Text("Choose logo.img", style = MaterialTheme.typography.labelLarge)
        }

        Spacer(Modifier.height(12.dp))

        FilledTonalButton(
          onClick = onOpenRootSheet,
          shape = CircleShape,
          contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
          modifier =
            Modifier.fillMaxWidth()
              .heightIn(min = 52.dp)
              .testTag("empty_logo_flasher_button"),
        ) {
          Icon(Icons.Rounded.FlashOn, contentDescription = null)
          Spacer(Modifier.width(10.dp))
          Text("logo.img flasher", style = MaterialTheme.typography.labelLarge)
        }

        Spacer(Modifier.height(10.dp))

        TextButton(
          onClick = onOpenCredits,
          shape = CircleShape,
          modifier = Modifier.testTag("empty_credits_button"),
        ) {
          Icon(Icons.Rounded.Favorite, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text("Credits", style = MaterialTheme.typography.labelMedium)
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContainerSummaryCard(
  container: MtkLogoContainer,
  visibleScreenCount: Int,
  hiddenSmallAssetCount: Int,
  modifiedCount: Int,
  effectiveLimitBytes: Long?,
  fitMode: FitMode,
  trimTo512: Boolean,
  lastBuildOutput: BuildOutput?,
  buildErrorMessage: String?,
  onFitModeSelected: (FitMode) -> Unit,
  onTrimChanged: (Boolean) -> Unit,
  onVerifyBuild: () -> Unit,
  onDismissBuildError: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val payloadBytes = container.currentPayloadEnd
  val limitForBar = (effectiveLimitBytes ?: payloadBytes).coerceAtLeast(1L)
  val rawRatio = (payloadBytes.toFloat() / limitForBar.toFloat()).coerceIn(0f, 1.15f)
  val animatedProgress by
    animateFloatAsState(
      targetValue = rawRatio.coerceAtMost(1f),
      animationSpec = tween(durationMillis = 200),
      label = "payload_meter_progress",
    )
  val isOverBudget = effectiveLimitBytes != null && payloadBytes > effectiveLimitBytes

  Card(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(24.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
    colors =
      CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "$visibleScreenCount Screens · $modifiedCount Edited",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          if (hiddenSmallAssetCount > 0) {
            Spacer(Modifier.height(2.dp))
            Text(
              text = "$hiddenSmallAssetCount small assets preserved",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        Spacer(Modifier.width(8.dp))
        Surface(
          shape = CircleShape,
          color =
            if (isOverBudget) MaterialTheme.colorScheme.errorContainer
            else MaterialTheme.colorScheme.primaryContainer,
        ) {
          Text(
            text = "hdrΔ ${container.hdrDelta}",
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
            color =
              if (isOverBudget) MaterialTheme.colorScheme.onErrorContainer
              else MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
          )
        }
      }

      Spacer(Modifier.height(14.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "Payload ${formatByteSize(payloadBytes)}",
          style = MaterialTheme.typography.labelSmall,
          color =
            if (isOverBudget) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text =
            if (effectiveLimitBytes != null) "Limit ${formatByteSize(effectiveLimitBytes)}"
            else "Trimmed .img (auto-expands)",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (effectiveLimitBytes != null) {
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
          progress = { animatedProgress },
          modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
          color =
            if (isOverBudget) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.primary,
          trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        )
      }

      if (buildErrorMessage != null) {
        Surface(
          modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
          shape = RoundedCornerShape(16.dp),
          color = MaterialTheme.colorScheme.errorContainer,
        ) {
          Row(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              Icons.Rounded.Warning,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
              text = buildErrorMessage,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onDismissBuildError) {
              Icon(
                Icons.Rounded.Close,
                contentDescription = "Dismiss error",
                tint = MaterialTheme.colorScheme.onErrorContainer,
              )
            }
          }
        }
      }

      if (lastBuildOutput != null && buildErrorMessage == null) {
        Surface(
          modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
          shape = RoundedCornerShape(16.dp),
          color = MaterialTheme.colorScheme.tertiaryContainer,
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              Icons.Rounded.VerifiedUser,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onTertiaryContainer,
              modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text =
                  "Verified ${lastBuildOutput.verifiedImageCount} entries · ${formatByteSize(lastBuildOutput.bytes.size.toLong())}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
              )
              Text(
                text = "SHA-256 ${lastBuildOutput.sha256.take(16)}…",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f),
              )
            }
          }
        }
      }

      Spacer(Modifier.height(16.dp))

      Text(
        text = "Photo Fit Mode",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(Modifier.height(6.dp))
      SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        FitMode.entries.forEachIndexed { idx, mode ->
          SegmentedButton(
            shape = SegmentedButtonDefaults.itemShape(index = idx, count = FitMode.entries.size),
            selected = fitMode == mode,
            onClick = { onFitModeSelected(mode) },
            icon = {
              SegmentedButtonDefaults.Icon(active = fitMode == mode) {
                Icon(
                  imageVector = mode.icon(),
                  contentDescription = null,
                  modifier = Modifier.size(SegmentedButtonDefaults.IconSize),
                )
              }
            },
            modifier = Modifier.testTag("fit_mode_${mode.name.lowercase()}"),
          ) {
            Text(mode.shortLabel, maxLines = 1)
          }
        }
      }

      Spacer(Modifier.height(14.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        FilterChip(
          selected = trimTo512,
          onClick = { onTrimChanged(!trimTo512) },
          label = { Text("Trim 512B") },
          leadingIcon =
            if (trimTo512) {
              { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
            } else null,
          modifier = Modifier.testTag("trim_512_chip"),
        )
        Spacer(Modifier.weight(1f))
        FilledTonalButton(
          onClick = onVerifyBuild,
          shape = CircleShape,
          contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
          modifier = Modifier.testTag("verify_build_button"),
        ) {
          Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text("Verify")
        }
      }
    }
  }
}

@Composable
fun GalleryFilterRow(
  selected: GalleryFilter,
  totalCount: Int,
  modifiedCount: Int,
  unresolvedCount: Int,
  onSelect: (GalleryFilter) -> Unit,
  modifier: Modifier = Modifier,
) {
  val filters =
    remember(selected, totalCount, modifiedCount, unresolvedCount) {
      buildList {
        add(GalleryFilter.ALL to totalCount)
        if (modifiedCount > 0 || selected == GalleryFilter.MODIFIED) {
          add(GalleryFilter.MODIFIED to modifiedCount)
        }
        if (unresolvedCount > 0 || selected == GalleryFilter.UNRESOLVED) {
          add(GalleryFilter.UNRESOLVED to unresolvedCount)
        }
      }
    }

  if (filters.size > 1) {
    LazyRow(
      modifier = modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      contentPadding = PaddingValues(horizontal = 0.dp),
    ) {
      items(filters, key = { it.first.name }) { (filter, count) ->
        val isSelected = selected == filter
        FilterChip(
          selected = isSelected,
          onClick = { onSelect(filter) },
          label = { Text("${filter.label} ($count)") },
          leadingIcon =
            if (isSelected) {
              { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
            } else null,
          colors =
            FilterChipDefaults.filterChipColors(
              selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
              selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ),
          modifier = Modifier.testTag("filter_chip_${filter.name.lowercase()}"),
        )
      }
    }
  }
}

@Composable
fun LogoThumbnailCard(
  entry: LogoEntryMeta,
  thumbnail: Bitmap?,
  onClick: () -> Unit,
  onQuickReplace: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val borderColor =
    if (entry.isModified) MaterialTheme.colorScheme.tertiary
    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
  val containerColor =
    if (entry.isModified) MaterialTheme.colorScheme.surfaceContainerHigh
    else MaterialTheme.colorScheme.surfaceContainerLow
  val cachedThumbnail = remember(thumbnail) { thumbnail?.asImageBitmap() }

  Card(
    onClick = onClick,
    modifier = modifier.fillMaxWidth().testTag("logo_card_${entry.index}"),
    shape = RoundedCornerShape(24.dp),
    border = BorderStroke(if (entry.isModified) 2.dp else 1.dp, borderColor),
    colors = CardDefaults.cardColors(containerColor = containerColor),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Surface(
          shape = CircleShape,
          color = MaterialTheme.colorScheme.surfaceContainerHighest,
        ) {
          Text(
            text = "#${entry.index}",
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
          )
        }

        if (entry.isModified) {
          Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.tertiaryContainer,
          ) {
            Text(
              text = "EDITED",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onTertiaryContainer,
              maxLines = 1,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
        }
      }

      Spacer(Modifier.height(10.dp))

      Box(
        modifier =
          Modifier.fillMaxWidth()
            .aspectRatio(0.75f)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.Black),
        contentAlignment = Alignment.Center,
      ) {
        if (cachedThumbnail != null) {
          Image(
            bitmap = cachedThumbnail,
            contentDescription = "Screen image #${entry.index}",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().padding(6.dp),
          )
        } else {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(12.dp),
          ) {
            Icon(
              Icons.AutoMirrored.Rounded.HelpOutline,
              contentDescription = "Unknown resolution",
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(30.dp),
            )
            Spacer(Modifier.height(6.dp))
            Text(
              text = "Tap to set W×H",
              style = MaterialTheme.typography.labelMedium,
              color = Color.White,
              textAlign = TextAlign.Center,
            )
            Text(
              text = "${formatByteSize(entry.rawByteSize.toLong())} raw",
              style = MaterialTheme.typography.labelSmall,
              color = Color.White.copy(alpha = 0.7f),
            )
          }
        }
      }

      Spacer(Modifier.height(10.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          val specLabel =
            entry.spec?.let { "${it.width}×${it.height}" } ?: "Unknown W×H"
          Text(
            text = specLabel,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          val subLabel =
            entry.spec?.let {
              "${it.pixelFormat.shortLabel} · ${formatByteSize(entry.compressedBytes.size.toLong())}"
            } ?: formatByteSize(entry.compressedBytes.size.toLong())
          Text(
            text = subLabel,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Spacer(Modifier.width(4.dp))
        FilledTonalIconButton(
          onClick = if (entry.spec != null) onQuickReplace else onClick,
          colors =
            IconButtonDefaults.filledTonalIconButtonColors(
              containerColor = MaterialTheme.colorScheme.secondaryContainer,
              contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ),
          modifier = Modifier.size(48.dp).testTag("quick_action_${entry.index}"),
        ) {
          Icon(
            imageVector = if (entry.spec != null) Icons.Rounded.PhotoLibrary else Icons.Rounded.Edit,
            contentDescription =
              if (entry.spec != null) "Replace image #${entry.index}"
              else "Set dimensions for #${entry.index}",
            modifier = Modifier.size(20.dp),
          )
        }
      }
    }
  }
}
