package com.splash.logo.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.splash.logo.codec.FitMode
import com.splash.logo.codec.ImageSpec
import com.splash.logo.codec.LogoEntryMeta
import com.splash.logo.codec.MtkLogoCodec
import com.splash.logo.codec.PixelFormat
import com.splash.logo.ui.formatByteSize
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ImageInspectorSheet(
  entry: LogoEntryMeta,
  fullBitmap: Bitmap?,
  candidates: List<ImageSpec>,
  fitMode: FitMode,
  isBusy: Boolean,
  busyMessage: String?,
  onFitModeSelected: (FitMode) -> Unit,
  onReplaceImage: () -> Unit,
  onSaveImage: () -> Unit,
  onRevertImage: () -> Unit,
  onApplyManualSpec: (width: Int, height: Int, format: PixelFormat, applyMatching: Boolean) -> Unit,
  onPrepareZoomPreview: () -> Unit = {},
  onDismiss: () -> Unit,
) {
  var widthText by remember(entry.index, entry.spec) {
    mutableStateOf(entry.spec?.width?.toString() ?: "")
  }
  var heightText by remember(entry.index, entry.spec) {
    mutableStateOf(entry.spec?.height?.toString() ?: "")
  }
  var selectedFormat by remember(entry.index, entry.spec) {
    mutableStateOf(entry.spec?.pixelFormat ?: PixelFormat.BGRA)
  }
  var applyToMatching by remember(entry.index) { mutableStateOf(true) }
  var showZoomPreview by remember(entry.index) { mutableStateOf(false) }

  val fullImageBitmap = remember(fullBitmap) { fullBitmap?.asImageBitmap() }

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
        Column(modifier = Modifier.fillMaxWidth()) {
          Text(
            text = "Image #${entry.index}",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text =
              "Compressed ${formatByteSize(entry.compressedBytes.size.toLong())} · Raw ${formatByteSize(entry.rawByteSize.toLong())}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        Spacer(Modifier.height(14.dp))

        Box(
          modifier =
            Modifier.fillMaxWidth()
              .height(240.dp)
              .clip(RoundedCornerShape(24.dp))
              .background(Color.Black)
              .then(
                if (fullImageBitmap != null) {
                  Modifier.clickable {
                    onPrepareZoomPreview()
                    showZoomPreview = true
                  }
                } else {
                  Modifier
                }
              )
              .testTag("inspector_preview_image"),
          contentAlignment = Alignment.Center,
        ) {
          if (fullImageBitmap != null) {
            Image(
              bitmap = fullImageBitmap,
              contentDescription = "Full preview of image #${entry.index}. Tap to zoom",
              contentScale = ContentScale.Fit,
              modifier = Modifier.fillMaxSize().padding(12.dp),
            )
            Surface(
              shape = CircleShape,
              color = Color.Black.copy(alpha = 0.65f),
              modifier =
                Modifier.align(Alignment.BottomEnd)
                  .padding(10.dp)
                  .testTag("inspector_preview_zoom_hint"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = Icons.Rounded.ZoomIn,
                  contentDescription = null,
                  tint = Color.White,
                  modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                  text = "Tap to zoom",
                  style = MaterialTheme.typography.labelSmall,
                  color = Color.White,
                )
              }
            }
          } else {
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              modifier = Modifier.padding(24.dp),
            ) {
              Icon(
                Icons.Rounded.Tune,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp),
              )
              Spacer(Modifier.height(8.dp))
              Text(
                text =
                  if (entry.spec == null) "Select or enter screen width × height below"
                  else "Decoding image…",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White,
              )
            }
          }
        }

        Spacer(Modifier.height(16.dp))

        Text(
          text = "Fit Mode",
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
            ) {
              Text(mode.shortLabel, maxLines = 1)
            }
          }
        }

        Spacer(Modifier.height(14.dp))

        Button(
          onClick = onReplaceImage,
          enabled = entry.spec != null,
          shape = CircleShape,
          contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
          modifier =
            Modifier.fillMaxWidth()
              .heightIn(min = 50.dp)
              .testTag("inspector_replace_button"),
        ) {
          Icon(Icons.Rounded.PhotoLibrary, contentDescription = null)
          Spacer(Modifier.width(10.dp))
          Text("Replace Image #${entry.index} with Photo")
        }

        Spacer(Modifier.height(10.dp))

        FilledTonalButton(
          onClick = onSaveImage,
          enabled = entry.spec != null && fullBitmap != null,
          shape = CircleShape,
          contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
          modifier =
            Modifier.fillMaxWidth()
              .heightIn(min = 50.dp)
              .testTag("inspector_save_image_button"),
        ) {
          Icon(Icons.Rounded.Download, contentDescription = null)
          Spacer(Modifier.width(10.dp))
          Text("Save Screen #${entry.index} to Storage")
        }

        if (entry.isModified) {
          Spacer(Modifier.height(10.dp))
          OutlinedButton(
            onClick = onRevertImage,
            enabled = !isBusy,
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
            modifier =
              Modifier.fillMaxWidth()
                .heightIn(min = 50.dp)
                .testTag("inspector_revert_image_button"),
          ) {
            Icon(Icons.Rounded.RestartAlt, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Text("Revert Screen #${entry.index} to Original")
          }
        }

        Spacer(Modifier.height(20.dp))
        HorizontalDivider()
        Spacer(Modifier.height(16.dp))

        Text(
          text = "Screen Resolution & Pixel Format",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(4.dp))
        Text(
          text =
            entry.spec?.let {
              val tag = if (it.isAutoDetected) "Auto" else "Active"
              "$tag: ${it.width} × ${it.height} · ${it.pixelFormat.label}"
            } ?: "Unlisted resolution (${entry.rawByteSize} B raw). Pick a match or enter W × H:",
          style = MaterialTheme.typography.bodySmall,
          color =
            if (entry.spec != null) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
          fontWeight = if (entry.spec != null) FontWeight.Medium else FontWeight.Normal,
          maxLines = 2,
        )

        if (candidates.isNotEmpty()) {
          Spacer(Modifier.height(10.dp))
          Text(
            text = "Matching resolutions:",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Spacer(Modifier.height(6.dp))
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            candidates.forEach { cand ->
              val isActive =
                entry.spec?.width == cand.width &&
                  entry.spec.height == cand.height &&
                  entry.spec.pixelFormat == cand.pixelFormat
              FilterChip(
                selected = isActive,
                onClick = {
                  widthText = cand.width.toString()
                  heightText = cand.height.toString()
                  selectedFormat = cand.pixelFormat
                  onApplyManualSpec(cand.width, cand.height, cand.pixelFormat, applyToMatching)
                },
                leadingIcon =
                  if (isActive) {
                    {
                      Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Active resolution",
                        modifier = Modifier.size(16.dp),
                      )
                    }
                  } else {
                    null
                  },
                label = {
                  Text(
                    text = "${cand.width}×${cand.height} ${cand.pixelFormat.shortLabel}",
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                  )
                },
                colors =
                  FilterChipDefaults.filterChipColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                  ),
                border =
                  FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = isActive,
                    borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    selectedBorderColor = MaterialTheme.colorScheme.primary,
                    selectedBorderWidth = 1.5.dp,
                  ),
                modifier =
                  Modifier.testTag(
                    "resolution_chip_${cand.width}x${cand.height}_${cand.pixelFormat.name.lowercase()}"
                  ),
              )
            }
          }
        }

        Spacer(Modifier.height(12.dp))

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          OutlinedTextField(
            value = widthText,
            onValueChange = { widthText = it.filter(Char::isDigit) },
            label = { Text("Width") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.weight(1f).testTag("manual_width_input"),
          )
          OutlinedTextField(
            value = heightText,
            onValueChange = { heightText = it.filter(Char::isDigit) },
            label = { Text("Height") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.weight(1f).testTag("manual_height_input"),
          )
        }

        Spacer(Modifier.height(10.dp))

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
          PixelFormat.entries.forEachIndexed { idx, fmt ->
            SegmentedButton(
              shape =
                SegmentedButtonDefaults.itemShape(index = idx, count = PixelFormat.entries.size),
              selected = selectedFormat == fmt,
              onClick = { selectedFormat = fmt },
            ) {
              Text("${fmt.shortLabel} (${fmt.bytesPerPixel}B)", maxLines = 1)
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Checkbox(
            checked = applyToMatching,
            onCheckedChange = { applyToMatching = it },
          )
          Text(
            text = "Apply to other unresolved screens of matching byte size",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        Spacer(Modifier.height(8.dp))

        val parsedW = widthText.toIntOrNull()
        val parsedH = heightText.toIntOrNull()
        val isSensible =
          parsedW != null && parsedH != null && MtkLogoCodec.isSensibleResolution(parsedW, parsedH)
        val validMatch =
          isSensible &&
            parsedW.toLong() * parsedH.toLong() * selectedFormat.bytesPerPixel.toLong() ==
              entry.rawByteSize.toLong()

        Surface(
          shape = RoundedCornerShape(16.dp),
          color = MaterialTheme.colorScheme.surfaceContainer,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              val calc =
                if (parsedW != null && parsedH != null) {
                  "${parsedW.toLong() * parsedH.toLong() * selectedFormat.bytesPerPixel.toLong()} B"
                } else {
                  "—"
                }
              Text(
                text = "Expected: $calc / ${entry.rawByteSize} B",
                style = MaterialTheme.typography.labelSmall,
                color =
                  if (validMatch) MaterialTheme.colorScheme.primary
                  else MaterialTheme.colorScheme.onSurfaceVariant,
              )
              if (parsedW != null && parsedH != null && !isSensible) {
                Text(
                  text =
                    "Min screen size is ${MtkLogoCodec.MIN_SENSIBLE_SHORT_EDGE}×${MtkLogoCodec.MIN_SENSIBLE_LONG_EDGE}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.error,
                )
              }
            }
            Spacer(Modifier.width(8.dp))
            FilledTonalButton(
              onClick = {
                if (parsedW != null && parsedH != null) {
                  onApplyManualSpec(parsedW, parsedH, selectedFormat, applyToMatching)
                }
              },
              enabled = validMatch,
              shape = CircleShape,
              modifier = Modifier.testTag("apply_manual_spec_button"),
            ) {
              Text("Apply")
            }
          }
        }
      }

      androidx.compose.animation.AnimatedVisibility(
        visible = isBusy,
        enter = fadeIn(tween(150)),
        exit = fadeOut(tween(120)),
        modifier = Modifier.align(Alignment.TopCenter),
      ) {
        BusyProgressBanner(
          message = busyMessage ?: "Working…",
          modifier = Modifier.padding(horizontal = 24.dp),
        )
      }
    }
  }

  if (showZoomPreview && fullImageBitmap != null) {
    ZoomableImagePreviewDialog(
      imageBitmap = fullImageBitmap,
      title = "Image #${entry.index}",
      subtitle = entry.spec?.let { "${it.width} × ${it.height} · ${it.pixelFormat.shortLabel}" },
      onDismiss = { showZoomPreview = false },
    )
  }
}

@Composable
private fun ZoomableImagePreviewDialog(
  imageBitmap: androidx.compose.ui.graphics.ImageBitmap,
  title: String,
  subtitle: String?,
  onDismiss: () -> Unit,
) {
  var scale by remember { mutableFloatStateOf(1f) }
  var offset by remember { mutableStateOf(Offset.Zero) }
  var containerSize by remember { mutableStateOf(IntSize.Zero) }

  fun clampOffset(candidate: Offset, currentScale: Float): Offset {
    if (currentScale <= 1.01f || containerSize == IntSize.Zero) return Offset.Zero
    val maxX = (containerSize.width * (currentScale - 1f)) * 0.5f
    val maxY = (containerSize.height * (currentScale - 1f)) * 0.5f
    return Offset(
      x = candidate.x.coerceIn(-maxX, maxX),
      y = candidate.y.coerceIn(-maxY, maxY),
    )
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties =
      DialogProperties(
        usePlatformDefaultWidth = false,
        decorFitsSystemWindows = false,
      ),
  ) {
    Box(
      modifier =
        Modifier.fillMaxSize()
          .background(Color.Black.copy(alpha = 0.94f))
          .onSizeChanged { containerSize = it },
    ) {
      Box(
        modifier =
          Modifier.fillMaxSize()
            .pointerInput(Unit) {
              detectTapGestures(
                onDoubleTap = {
                  if (scale > 1.2f) {
                    scale = 1f
                    offset = Offset.Zero
                  } else {
                    scale = 2.5f
                  }
                }
              )
            }
            .pointerInput(Unit) {
              detectTransformGestures { _, pan, zoom, _ ->
                val newScale = (scale * zoom).coerceIn(1f, 5f)
                val nextOffset =
                  if (newScale > 1.01f) {
                    clampOffset(offset + pan, newScale)
                  } else {
                    Offset.Zero
                  }
                scale = newScale
                offset = nextOffset
              }
            },
        contentAlignment = Alignment.Center,
      ) {
        Image(
          bitmap = imageBitmap,
          contentDescription = "Zoomable preview of $title",
          contentScale = ContentScale.Fit,
          modifier =
            Modifier.fillMaxSize()
              .padding(horizontal = 16.dp, vertical = 72.dp)
              .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
              },
        )
      }

      Row(
        modifier =
          Modifier.fillMaxWidth()
            .align(Alignment.TopCenter)
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
          )
          if (subtitle != null) {
            Text(
              text = subtitle,
              style = MaterialTheme.typography.labelSmall,
              color = Color.White.copy(alpha = 0.72f),
            )
          }
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Surface(
            shape = CircleShape,
            color = Color.White.copy(alpha = 0.14f),
          ) {
            Text(
              text = String.format(Locale.US, "%.1fx", scale),
              style = MaterialTheme.typography.labelMedium,
              color = Color.White,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
          }

          if (scale > 1.05f) {
            IconButton(
              onClick = {
                scale = 1f
                offset = Offset.Zero
              },
              colors =
                IconButtonDefaults.iconButtonColors(
                  containerColor = Color.White.copy(alpha = 0.16f),
                  contentColor = Color.White,
                ),
              modifier = Modifier.size(48.dp).testTag("zoom_preview_reset_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.RestartAlt,
                contentDescription = "Reset zoom",
              )
            }
          }

          IconButton(
            onClick = onDismiss,
            colors =
              IconButtonDefaults.iconButtonColors(
                containerColor = Color.White.copy(alpha = 0.16f),
                contentColor = Color.White,
              ),
            modifier = Modifier.size(48.dp).testTag("zoom_preview_close_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = "Close preview",
            )
          }
        }
      }

      Surface(
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.55f),
        modifier =
          Modifier.align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(bottom = 18.dp),
      ) {
        Text(
          text = "Pinch to zoom · Drag to pan · Double-tap",
          style = MaterialTheme.typography.labelSmall,
          color = Color.White.copy(alpha = 0.78f),
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
        )
      }
    }
  }
}
