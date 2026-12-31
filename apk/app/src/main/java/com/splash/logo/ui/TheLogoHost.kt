package com.splash.logo.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.splash.logo.ui.theme.TheLogoTheme

@Composable
fun TheLogoHost(
  isDark: Boolean,
  viewModel: LogoEditorViewModel = viewModel(),
) {
  TheLogoTheme(darkTheme = isDark, dynamicColor = false) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val openLogoLauncher =
      rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
          viewModel.openFromUri(uri)
        }
      }

    val pickFlashFileLauncher =
      rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        viewModel.onFlashFileSelected(uri)
      }

    val saveLogoLauncher =
      rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
      ) { uri ->
        if (uri != null) {
          viewModel.saveBuiltToUri(uri)
        }
      }

    val exportBackupLauncher =
      rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
      ) { uri ->
        if (uri != null) {
          viewModel.saveExportedBackupToUri(uri)
        }
      }

    val saveExtractedImageLauncher =
      rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("image/png")
      ) { uri ->
        if (uri != null) {
          viewModel.saveExtractedImageToUri(uri)
        }
      }

    val openImageDocumentLauncher =
      rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        viewModel.onPhotoSelected(uri)
      }

    val pickGalleryLauncher =
      rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        viewModel.onPhotoSelected(uri)
      }

    val imageChooserLauncher =
      rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val dataIntent = result.data
        val uri =
          if (result.resultCode == Activity.RESULT_OK) {
            dataIntent?.data
              ?: dataIntent?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
          } else {
            null
          }
        viewModel.onPhotoSelected(uri)
      }

    LaunchedEffect(Unit) {
      viewModel.events.collect { event ->
        when (event) {
          is UiEvent.ShowSnackbar -> {
            snackbarHostState.showSnackbar(
              message = event.message,
              duration =
                if (event.isError) SnackbarDuration.Long else SnackbarDuration.Short,
            )
          }
          is UiEvent.LaunchCreateDocument -> {
            saveLogoLauncher.launch(event.suggestedName)
          }
          is UiEvent.LaunchExportBackup -> {
            exportBackupLauncher.launch(event.suggestedName)
          }
          is UiEvent.LaunchSaveExtractedImage -> {
            saveExtractedImageLauncher.launch(event.suggestedName)
          }
        }
      }
    }

    TheLogoScreen(
      state = state,
      snackbarHostState = snackbarHostState,
      onOpenLogoPicker = { openLogoLauncher.launch(arrayOf("*/*")) },
      onPickViaFiles = { target ->
        viewModel.preparePhotoReplace(target)
        openImageDocumentLauncher.launch(arrayOf("image/*"))
      },
      onPickViaGallery = { target ->
        viewModel.preparePhotoReplace(target)
        pickGalleryLauncher.launch(
          PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
      },
      onPickViaSystemChooser = { target ->
        viewModel.preparePhotoReplace(target)
        val openDocIntent =
          Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
          }
        val pickIntent =
          Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI).apply {
            type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
          }
        val getContentIntent =
          Intent(Intent.ACTION_GET_CONTENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
          }
        val chooser =
          Intent.createChooser(openDocIntent, "Select Image").apply {
            putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(pickIntent, getContentIntent))
          }
        try {
          imageChooserLauncher.launch(chooser)
        } catch (_: ActivityNotFoundException) {
          openImageDocumentLauncher.launch(arrayOf("image/*"))
        }
      },
      onSelectFilter = viewModel::selectFilter,
      onSetFitMode = viewModel::setFitMode,
      onSetTrimTo512 = viewModel::setTrimTo512,
      onOpenInspector = viewModel::openInspector,
      onCloseInspector = viewModel::closeInspector,
      onSaveExtractedImage = viewModel::saveExtractedImage,
      onRevertImage = viewModel::revertEntry,
      onApplyManualSpec = viewModel::applyManualSpec,
      onPrepareZoomPreview = viewModel::ensureFullResolutionPreview,
      onVerifyBuild = viewModel::buildOnlyVerify,
      onBuildAndExport = viewModel::buildAndExport,
      onDismissBuildError = viewModel::dismissBuildError,
      onSetShowRootSheet = viewModel::setShowRootSheet,
      onRefreshRoot = viewModel::refreshRootEnvironment,
      onSelectPartition = viewModel::selectPartition,
      onLoadPartition = viewModel::loadFromPartition,
      onFlashLogoFile = { targets ->
        viewModel.prepareFlashFile(targets)
        pickFlashFileLauncher.launch(arrayOf("*/*"))
      },
      onBackupPartition = viewModel::backupPartition,
      onExportBackup = viewModel::exportLatestBackup,
      onRestoreBackup = viewModel::restoreBackup,
      onRequestReboot = { viewModel.requestRebootDialog() },
      onConfirmReboot = viewModel::confirmReboot,
      onDismissReboot = viewModel::dismissRebootDialog,
      onExitEditor = viewModel::exitEditor,
    )
  }
}
