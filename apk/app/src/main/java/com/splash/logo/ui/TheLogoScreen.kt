package com.splash.logo.ui

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PhotoSizeSelectLarge
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.splash.logo.codec.FitMode
import com.splash.logo.codec.PixelFormat
import com.splash.logo.root.PartitionTarget
import com.splash.logo.ui.components.BlurredConfirmDialog
import com.splash.logo.ui.components.BusyProgressBanner
import com.splash.logo.ui.components.ContainerSummaryCard
import com.splash.logo.ui.components.CreditsDialog
import com.splash.logo.ui.components.EmptyLogoWorkspace
import com.splash.logo.ui.components.GalleryFilterRow
import com.splash.logo.ui.components.ImageInspectorSheet
import com.splash.logo.ui.components.ImageSourcePickerSheet
import com.splash.logo.ui.components.LogoThumbnailCard
import com.splash.logo.ui.components.RootPartitionSheet
import com.splash.logo.ui.components.realtimeBlur
import com.splash.logo.ui.theme.ExpressiveMotion
import kotlinx.coroutines.CancellationException

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TheLogoScreen(
  state: LogoUiState,
  snackbarHostState: SnackbarHostState,
  onOpenLogoPicker: () -> Unit,
  onPickViaFiles: (PendingReplaceTarget) -> Unit,
  onPickViaGallery: (PendingReplaceTarget) -> Unit,
  onPickViaSystemChooser: (PendingReplaceTarget) -> Unit,
  onSelectFilter: (GalleryFilter) -> Unit,
  onSetFitMode: (FitMode) -> Unit,
  onSetTrimTo512: (Boolean) -> Unit,
  onOpenInspector: (Int) -> Unit,
  onCloseInspector: () -> Unit,
  onSaveExtractedImage: () -> Unit,
  onRevertImage: (Int) -> Unit,
  onApplyManualSpec: (Int, Int, Int, PixelFormat, Boolean) -> Unit,
  onPrepareZoomPreview: () -> Unit = {},
  onVerifyBuild: () -> Unit,
  onBuildAndExport: () -> Unit,
  onDismissBuildError: () -> Unit,
  onSetShowRootSheet: (Boolean) -> Unit,
  onRefreshRoot: () -> Unit,
  onSelectPartition: (Int) -> Unit,
  onLoadPartition: (PartitionTarget) -> Unit,
  onFlashLogoFile: (List<PartitionTarget>) -> Unit,
  onBackupPartition: (PartitionTarget) -> Unit,
  onExportBackup: () -> Unit,
  onRestoreBackup: () -> Unit,
  onRequestReboot: () -> Unit,
  onConfirmReboot: () -> Unit,
  onDismissReboot: () -> Unit,
  onExitEditor: () -> Unit,
) {
  val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
  val container = state.container
  val editableEntries = state.editableEntries
  val inspectedEntry = state.inspectedEntry

  var pendingPickerTarget by remember { mutableStateOf<PendingReplaceTarget?>(null) }
  var showCreditsDialog by remember { mutableStateOf(false) }
  val hasModalOverlay =
    inspectedEntry != null ||
      state.showRootSheet ||
      state.showRebootDialog ||
      pendingPickerTarget != null ||
      showCreditsDialog

  val backProgress = remember { Animatable(0f) }
  var backEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }

  LaunchedEffect(container == null) {
    if (container == null && backProgress.value != 0f) {
      backProgress.snapTo(0f)
    }
  }

  PredictiveBackHandler(
    enabled =
      container != null &&
        inspectedEntry == null &&
        pendingPickerTarget == null &&
        !showCreditsDialog &&
        !state.showRootSheet &&
        !state.showRebootDialog &&
        !state.isBusy
  ) { progressFlow ->
    try {
      progressFlow.collect { backEvent ->
        backEdge = backEvent.swipeEdge
        backProgress.snapTo(backEvent.progress.coerceIn(0f, 1f))
      }
      onExitEditor()
      backProgress.snapTo(0f)
    } catch (_: CancellationException) {
      backProgress.animateTo(0f, animationSpec = ExpressiveMotion.crispSpring())
    }
  }

  val filteredEntries =
    remember(editableEntries, state.selectedFilter) {
      when (state.selectedFilter) {
        GalleryFilter.ALL -> editableEntries
        GalleryFilter.MODIFIED -> editableEntries.filter { it.isModified }
        GalleryFilter.UNRESOLVED -> editableEntries.filter { it.spec == null }
      }
    }

  Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
      modifier =
        Modifier.fillMaxSize()
          .realtimeBlur(active = hasModalOverlay, radius = 12.dp)
          .let { base ->
            if (container != null) base.nestedScroll(scrollBehavior.nestedScrollConnection) else base
          },
      contentWindowInsets = WindowInsets(0),
      topBar = {
        if (container != null) {
          TopAppBar(
            windowInsets = WindowInsets(0),
            navigationIcon = {
              IconButton(
                onClick = onExitEditor,
                modifier = Modifier.testTag("topbar_back_button"),
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                  contentDescription = "Back to home",
                )
              }
            },
            title = {
              Column {
                Text(
                  text = container.sourceLabel,
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.SemiBold,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = "MediaTek Boot Logo Editor",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                )
              }
            },
            actions = {
              FilledTonalButton(
                onClick = onOpenLogoPicker,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier =
                  Modifier.padding(end = 10.dp)
                    .testTag("topbar_open_logo_button"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.FolderOpen,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("Change .img", style = MaterialTheme.typography.labelLarge)
              }
            },
            scrollBehavior = scrollBehavior,
          )
        }
      },
      snackbarHost = {
        SnackbarHost(hostState = snackbarHostState) { data ->
          Snackbar(
            snackbarData = data,
            shape = RoundedCornerShape(20.dp),
          )
        }
      },
      floatingActionButton = {
        if (container != null) {
          ExtendedFloatingActionButton(
            onClick = onBuildAndExport,
            icon = {
              Icon(
                imageVector = Icons.Rounded.Save,
                contentDescription = null,
              )
            },
            text = { Text("Build & Save") },
            expanded = !state.isBusy,
            modifier = Modifier.testTag("main_extended_fab"),
          )
        }
      },
    ) { innerPadding ->
      Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
        AnimatedContent(
          targetState = container,
          contentKey = { it != null },
          transitionSpec = {
            fadeIn(animationSpec = tween(160)) togetherWith fadeOut(animationSpec = tween(120))
          },
          label = "home_editor_morph",
        ) { activeContainer ->
          if (activeContainer == null) {
            EmptyLogoWorkspace(
              rootEnv = state.rootEnv,
              onOpenLogoImg = onOpenLogoPicker,
              onOpenRootSheet = { onSetShowRootSheet(true) },
              onOpenCredits = { showCreditsDialog = true },
            )
          } else {
            val predictiveP = backProgress.value
            Box(
              modifier =
                Modifier.fillMaxSize().graphicsLayer {
                  if (predictiveP > 0f) {
                    val scale = 1f - (0.09f * predictiveP)
                    scaleX = scale
                    scaleY = scale
                    val sign = if (backEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
                    translationX = sign * 28.dp.toPx() * predictiveP
                    shape = RoundedCornerShape((28f * predictiveP).dp)
                    clip = true
                  }
                },
              contentAlignment = Alignment.TopCenter,
            ) {
              LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 160.dp),
                modifier = Modifier.fillMaxSize().widthIn(max = 1040.dp),
                contentPadding =
                  PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                item(
                  key = "summary_card",
                  contentType = "summary_card",
                  span = { GridItemSpan(maxLineSpan) },
                ) {
                  ContainerSummaryCard(
                    container = activeContainer,
                    visibleScreenCount = editableEntries.size,
                    hiddenSmallAssetCount = state.hiddenSmallAssetCount,
                    modifiedCount = state.modifiedCount,
                    effectiveLimitBytes = state.effectiveBuildLimitBytes,
                    fitMode = state.fitMode,
                    trimTo512 = state.trimTo512,
                    lastBuildOutput = state.lastBuildOutput,
                    buildErrorMessage = state.buildErrorMessage,
                    onFitModeSelected = onSetFitMode,
                    onTrimChanged = onSetTrimTo512,
                    onVerifyBuild = onVerifyBuild,
                    onDismissBuildError = onDismissBuildError,
                  )
                }

                item(
                  key = "filter_row",
                  contentType = "filter_row",
                  span = { GridItemSpan(maxLineSpan) },
                ) {
                  GalleryFilterRow(
                    selected = state.selectedFilter,
                    totalCount = editableEntries.size,
                    modifiedCount = state.modifiedCount,
                    unresolvedCount = state.unresolvedCount,
                    onSelect = onSelectFilter,
                  )
                }

                if (filteredEntries.isEmpty()) {
                  item(
                    key = "empty_filter",
                    contentType = "empty_filter",
                    span = { GridItemSpan(maxLineSpan) },
                  ) {
                    Surface(
                      shape = RoundedCornerShape(24.dp),
                      color = MaterialTheme.colorScheme.surfaceContainerLow,
                      modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    ) {
                      Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                      ) {
                        Icon(
                          Icons.Rounded.PhotoSizeSelectLarge,
                          contentDescription = null,
                          tint = MaterialTheme.colorScheme.onSurfaceVariant,
                          modifier = Modifier.size(32.dp),
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                          text =
                            if (editableEntries.isEmpty()) {
                              "No full-resolution screen images found"
                            } else {
                              "No screens match \"${state.selectedFilter.label}\""
                            },
                          style = MaterialTheme.typography.titleMedium,
                          textAlign = TextAlign.Center,
                        )
                        if (editableEntries.isEmpty() && state.hiddenSmallAssetCount > 0) {
                          Spacer(Modifier.height(4.dp))
                          Text(
                            text =
                              "${state.hiddenSmallAssetCount} small internal assets were preserved automatically.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                          )
                        }
                      }
                    }
                  }
                } else {
                  items(
                    items = filteredEntries,
                    key = { it.index },
                    contentType = { "logo_card" },
                  ) { entry ->
                    LogoThumbnailCard(
                      entry = entry,
                      thumbnail = state.thumbnails[entry.index],
                      onClick = { onOpenInspector(entry.index) },
                      onQuickReplace = {
                        pendingPickerTarget = PendingReplaceTarget.Single(entry.index)
                      },
                    )
                  }
                }
              }
            }
          }
        }
      }
    }

    AnimatedVisibility(
      visible = state.isBusy && !state.showRootSheet && inspectedEntry == null,
      enter = fadeIn(animationSpec = tween(150)),
      exit = fadeOut(animationSpec = tween(120)),
      modifier =
        Modifier.align(Alignment.TopCenter)
          .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
      BusyProgressBanner(message = state.busyMessage ?: "Working…")
    }
    if (inspectedEntry != null) {
      ImageInspectorSheet(
        entry = inspectedEntry,
        fullBitmap = state.inspectedFullBitmap,
        candidates = state.inspectedCandidates,
        fitMode = state.fitMode,
        isBusy = state.isBusy,
        busyMessage = state.busyMessage,
        onFitModeSelected = onSetFitMode,
        onReplaceImage = {
          pendingPickerTarget = PendingReplaceTarget.Single(inspectedEntry.index)
        },
        onSaveImage = onSaveExtractedImage,
        onRevertImage = { onRevertImage(inspectedEntry.index) },
        onApplyManualSpec = { w, h, fmt, applyMatching ->
          onApplyManualSpec(inspectedEntry.index, w, h, fmt, applyMatching)
        },
        onPrepareZoomPreview = onPrepareZoomPreview,
        onDismiss = onCloseInspector,
      )
    }

    if (state.showRootSheet) {
      RootPartitionSheet(
        rootEnv = state.rootEnv,
        selectedPartitionIndex = state.selectedPartitionIndex,
        isBusy = state.isBusy,
        busyMessage = state.busyMessage,
        lastFlashResult = state.lastFlashResult,
        showRebootDialog = state.showRebootDialog,
        rebootDialogMessage = state.rebootDialogMessage,
        onSelectPartition = onSelectPartition,
        onRefreshRoot = onRefreshRoot,
        onLoadPartition = onLoadPartition,
        onFlashLogoFile = onFlashLogoFile,
        onBackupPartition = onBackupPartition,
        onExportBackup = onExportBackup,
        onRestoreBackup = onRestoreBackup,
        onRequestReboot = onRequestReboot,
        onConfirmReboot = onConfirmReboot,
        onDismissReboot = onDismissReboot,
        onDismiss = { onSetShowRootSheet(false) },
      )
    } else if (state.showRebootDialog) {
      BlurredConfirmDialog(
        title = "Reboot Device?",
        message = state.rebootDialogMessage ?: "Reboot your device now?",
        confirmLabel = "Reboot",
        dismissLabel = "Later",
        icon = Icons.Rounded.RestartAlt,
        onConfirm = onConfirmReboot,
        onDismiss = onDismissReboot,
        confirmTestTag = "confirm_reboot_button",
        dismissTestTag = "later_reboot_button",
      )
    }

    pendingPickerTarget?.let { target ->
      val targetIndex =
        when (target) {
          is PendingReplaceTarget.Single -> target.index
        }
      ImageSourcePickerSheet(
        targetIndex = targetIndex,
        onPickFiles = {
          val t = pendingPickerTarget
          pendingPickerTarget = null
          if (t != null) onPickViaFiles(t)
        },
        onPickGallery = {
          val t = pendingPickerTarget
          pendingPickerTarget = null
          if (t != null) onPickViaGallery(t)
        },
        onPickSystemChooser = {
          val t = pendingPickerTarget
          pendingPickerTarget = null
          if (t != null) onPickViaSystemChooser(t)
        },
        onDismiss = { pendingPickerTarget = null },
      )
    }

    if (showCreditsDialog) {
      CreditsDialog(
        onDismiss = { showCreditsDialog = false },
      )
    }
  }
}
