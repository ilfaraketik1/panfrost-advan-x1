package com.splash.logo.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.splash.logo.codec.BuildOutput
import com.splash.logo.codec.FitMode
import com.splash.logo.codec.ImageSpec
import com.splash.logo.codec.LogoEntryMeta
import com.splash.logo.codec.MtkLogoCodec
import com.splash.logo.codec.MtkLogoContainer
import com.splash.logo.codec.PixelBitmapConverter
import com.splash.logo.codec.PixelFormat
import com.splash.logo.root.FlashVerificationResult
import com.splash.logo.root.LogoSlot
import com.splash.logo.root.PartitionTarget
import com.splash.logo.root.RootEnvironment
import com.splash.logo.root.RootLogoManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class GalleryFilter(val label: String) {
  ALL("All"),
  MODIFIED("Modified"),
  UNRESOLVED("Needs Size"),
}

sealed interface PendingReplaceTarget {
  data class Single(val index: Int) : PendingReplaceTarget
}

sealed interface UiEvent {
  data class ShowSnackbar(val message: String, val isError: Boolean = false) : UiEvent

  data class LaunchCreateDocument(val suggestedName: String) : UiEvent

  data class LaunchExportBackup(val suggestedName: String) : UiEvent

  data class LaunchSaveExtractedImage(val suggestedName: String) : UiEvent
}

data class LogoUiState(
  val isBusy: Boolean = false,
  val busyMessage: String? = null,
  val container: MtkLogoContainer? = null,
  val thumbnails: Map<Int, Bitmap> = emptyMap(),
  val selectedFilter: GalleryFilter = GalleryFilter.ALL,
  val fitMode: FitMode = FitMode.FILL,
  val trimTo512: Boolean = true,
  val inspectedIndex: Int? = null,
  val inspectedFullBitmap: Bitmap? = null,
  val inspectedCandidates: List<ImageSpec> = emptyList(),
  val lastBuildOutput: BuildOutput? = null,
  val buildErrorMessage: String? = null,
  val rootEnv: RootEnvironment? = null,
  val selectedPartitionIndex: Int = 0,
  val lastFlashResult: FlashVerificationResult? = null,
  val showRootSheet: Boolean = false,
  val showRebootDialog: Boolean = false,
  val rebootDialogMessage: String? = null,
) {
  val inspectedEntry: LogoEntryMeta?
    get() = inspectedIndex?.let { idx -> container?.entries?.getOrNull(idx) }

  val editableEntries: List<LogoEntryMeta>
    get() = container?.entries?.filter { MtkLogoCodec.isSensibleScreenEntry(it) }.orEmpty()

  val hiddenSmallAssetCount: Int
    get() = (container?.entries?.size ?: 0) - editableEntries.size

  val modifiedCount: Int
    get() = editableEntries.count { it.isModified }

  val unresolvedCount: Int
    get() = editableEntries.count { it.spec == null }

  val effectiveBuildLimitBytes: Long?
    get() {
      val activeContainer = container ?: return null
      if (!activeContainer.isLikelyTrimmed) {
        return activeContainer.originalFileSize.toLong()
      }
      val partitions = rootEnv?.partitions.orEmpty()
      val partitionLimit =
        partitions.getOrNull(selectedPartitionIndex)?.sizeBytes?.takeIf { it > 0L }
          ?: partitions.firstOrNull { it.isActiveSlot && it.sizeBytes > 0L }?.sizeBytes
          ?: partitions.firstOrNull { it.sizeBytes > 0L }?.sizeBytes
      return partitionLimit?.let { maxOf(it, activeContainer.originalFileSize.toLong()) }
    }
}

class LogoEditorViewModel(application: Application) : AndroidViewModel(application) {

  private val rootManager = RootLogoManager(application)

  private val _uiState = MutableStateFlow(LogoUiState())
  val uiState: StateFlow<LogoUiState> = _uiState.asStateFlow()

  private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
  val events: SharedFlow<UiEvent> = _events.asSharedFlow()

  private var inspectorJob: Job? = null
  private var applySpecJob: Job? = null
  private var fullResZoomJob: Job? = null
  @Volatile private var cachedRawEntry: Triple<Int, ByteArray, ByteArray>? = null
  private var originalContainer: MtkLogoContainer? = null

  private fun getOrInflateRaw(entry: LogoEntryMeta): ByteArray {
    val cached = cachedRawEntry
    if (cached != null && cached.first == entry.index && cached.second === entry.compressedBytes) {
      return cached.third
    }
    val raw = MtkLogoCodec.inflateZlib(entry.compressedBytes)
    cachedRawEntry = Triple(entry.index, entry.compressedBytes, raw)
    return raw
  }

  private fun clearInspectedCache() {
    applySpecJob?.cancel()
    applySpecJob = null
    fullResZoomJob?.cancel()
    fullResZoomJob = null
    cachedRawEntry = null
  }

  init {
    refreshRootEnvironment()
  }

  fun refreshRootEnvironment() {
    viewModelScope.launch {
      val env = rootManager.probeEnvironment()
      val defaultIdx = env.partitions.indexOfFirst { it.isActiveSlot }.coerceAtLeast(0)
      _uiState.update { it.copy(rootEnv = env, selectedPartitionIndex = defaultIdx) }
    }
  }

  fun openFromUri(uri: Uri) {
    viewModelScope.launch {
      _uiState.update { it.copy(isBusy = true, busyMessage = "Parsing logo.img…", buildErrorMessage = null) }
      try {
        val (name, bytes) =
          withContext(Dispatchers.IO) {
            val resolver = getApplication<Application>().contentResolver
            val displayName = resolveFileName(uri) ?: "logo.img"
            val data =
              resolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("Could not read selected file.")
            displayName to data
          }
        loadContainerBytes(bytes, name)
      } catch (e: Exception) {
        _uiState.update { it.copy(isBusy = false, busyMessage = null) }
        _events.emit(UiEvent.ShowSnackbar(e.message ?: "Failed to open logo.img", isError = true))
      }
    }
  }

  fun loadFromPartition(target: PartitionTarget) {
    viewModelScope.launch {
      _uiState.update {
        it.copy(
          isBusy = true,
          busyMessage = "Reading ${target.slot.label} via su…",
          showRootSheet = false,
          buildErrorMessage = null,
        )
      }
      try {
        val bytes = rootManager.readPartition(target)
        loadContainerBytes(bytes, "logo${target.slot.suffix}.img")
      } catch (e: Exception) {
        _uiState.update { it.copy(isBusy = false, busyMessage = null) }
        _events.emit(UiEvent.ShowSnackbar(e.message ?: "Failed to read partition", isError = true))
      }
    }
  }

  private suspend fun loadContainerBytes(bytes: ByteArray, sourceLabel: String) {
    val (container, thumbs) =
      withContext(Dispatchers.Default) {
        val parsed = MtkLogoCodec.parse(bytes, sourceLabel)
        val thumbPairs = coroutineScope {
          parsed.entries
            .filter { MtkLogoCodec.isSensibleScreenEntry(it) && it.spec != null }
            .map { entry ->
              async(Dispatchers.Default) {
                val spec = entry.spec!!
                val raw = MtkLogoCodec.inflateZlib(entry.compressedBytes)
                entry.index to PixelBitmapConverter.decodeThumbnail(raw, spec, maxEdgePx = 320)
              }
            }
            .awaitAll()
        }
        val thumbMap = HashMap<Int, Bitmap>(thumbPairs.size)
        for ((idx, bmp) in thumbPairs) {
          thumbMap[idx] = bmp
        }
        parsed to thumbMap
      }

    clearInspectedCache()
    originalContainer = container
    val visibleEntries = container.entries.filter { MtkLogoCodec.isSensibleScreenEntry(it) }
    val skippedSmall = container.entries.size - visibleEntries.size
    _uiState.update {
      it.copy(
        isBusy = false,
        busyMessage = null,
        container = container,
        thumbnails = thumbs,
        selectedFilter = GalleryFilter.ALL,
        inspectedIndex = null,
        inspectedFullBitmap = null,
        inspectedCandidates = emptyList(),
        lastBuildOutput = null,
        buildErrorMessage = null,
      )
    }
    val summaryMsg =
      if (skippedSmall > 0) {
        "Loaded ${visibleEntries.size} screens ($skippedSmall small assets preserved)"
      } else {
        "Loaded ${visibleEntries.size} screens"
      }
    _events.emit(UiEvent.ShowSnackbar(summaryMsg))
  }

  fun exitEditor() {
    inspectorJob?.cancel()
    inspectorJob = null
    clearInspectedCache()
    originalContainer = null
    _uiState.update {
      it.copy(
        container = null,
        thumbnails = emptyMap(),
        selectedFilter = GalleryFilter.ALL,
        inspectedIndex = null,
        inspectedFullBitmap = null,
        inspectedCandidates = emptyList(),
        lastBuildOutput = null,
        buildErrorMessage = null,
        showRootSheet = false,
      )
    }
  }

  fun selectFilter(filter: GalleryFilter) {
    _uiState.update { it.copy(selectedFilter = filter) }
  }

  fun setFitMode(fitMode: FitMode) {
    _uiState.update { it.copy(fitMode = fitMode) }
  }

  fun setTrimTo512(enabled: Boolean) {
    _uiState.update { it.copy(trimTo512 = enabled, lastBuildOutput = null, buildErrorMessage = null) }
  }

  fun openInspector(index: Int) {
    val entry = _uiState.value.container?.entries?.getOrNull(index) ?: return
    inspectorJob?.cancel()
    clearInspectedCache()
    _uiState.update {
      it.copy(inspectedIndex = index, inspectedFullBitmap = null, inspectedCandidates = emptyList())
    }
    inspectorJob =
      viewModelScope.launch {
        try {
          val (previewBmp, candidates) =
            withContext(Dispatchers.Default) {
              val raw = getOrInflateRaw(entry)
              val bmp = entry.spec?.let { PixelBitmapConverter.decodeThumbnail(raw, it, maxEdgePx = 800) }
              val suggested = MtkLogoCodec.suggestDimensionCandidates(entry.rawByteSize)
              bmp to suggested
            }
          if (_uiState.value.inspectedIndex == index) {
            _uiState.update {
              it.copy(inspectedFullBitmap = previewBmp, inspectedCandidates = candidates)
            }
          }
        } catch (e: kotlinx.coroutines.CancellationException) {
          throw e
        } catch (e: Exception) {
          _events.emit(UiEvent.ShowSnackbar("Could not preview image #$index: ${e.message}", isError = true))
        }
      }
  }

  fun ensureFullResolutionPreview() {
    val idx = _uiState.value.inspectedIndex ?: return
    val entry = _uiState.value.container?.entries?.getOrNull(idx) ?: return
    val spec = entry.spec ?: return
    val currentBmp = _uiState.value.inspectedFullBitmap
    if (currentBmp != null && !currentBmp.isRecycled &&
      currentBmp.width == spec.width && currentBmp.height == spec.height
    ) {
      return
    }
    fullResZoomJob?.cancel()
    fullResZoomJob =
      viewModelScope.launch {
        try {
          val fullBmp =
            withContext(Dispatchers.Default) {
              val raw = getOrInflateRaw(entry)
              PixelBitmapConverter.decodeFullBitmap(raw, spec)
            }
          val latestState = _uiState.value
          if (latestState.inspectedIndex == idx &&
            latestState.container?.entries?.getOrNull(idx)?.spec == spec
          ) {
            _uiState.update { it.copy(inspectedFullBitmap = fullBmp) }
          }
        } catch (_: kotlinx.coroutines.CancellationException) {
        } catch (_: Exception) {
        }
      }
  }

  fun closeInspector() {
    inspectorJob?.cancel()
    inspectorJob = null
    clearInspectedCache()
    _uiState.update {
      it.copy(inspectedIndex = null, inspectedFullBitmap = null, inspectedCandidates = emptyList())
    }
  }

  fun saveExtractedImage() {
    val entry = _uiState.value.inspectedEntry ?: return
    if (entry.spec == null) {
      viewModelScope.launch {
        _events.emit(UiEvent.ShowSnackbar("Cannot save image without set dimensions.", isError = true))
      }
      return
    }
    val suggestedName = "logo_screen_${entry.index}_${entry.spec.width}x${entry.spec.height}.png"
    viewModelScope.launch {
      _events.emit(UiEvent.LaunchSaveExtractedImage(suggestedName))
    }
  }

  fun saveExtractedImageToUri(uri: Uri) {
    val entry = _uiState.value.inspectedEntry ?: return
    val spec = entry.spec ?: return
    val currentBmp = _uiState.value.inspectedFullBitmap
    viewModelScope.launch {
      try {
        withContext(Dispatchers.IO) {
          val exportBmp =
            if (currentBmp != null && !currentBmp.isRecycled &&
              currentBmp.width == spec.width && currentBmp.height == spec.height
            ) {
              currentBmp
            } else {
              withContext(Dispatchers.Default) {
                val raw = getOrInflateRaw(entry)
                PixelBitmapConverter.decodeFullBitmap(raw, spec)
              }
            }
          try {
            val resolver = getApplication<Application>().contentResolver
            resolver.openOutputStream(uri)?.use { os ->
              exportBmp.compress(Bitmap.CompressFormat.PNG, 100, os)
            } ?: throw IllegalStateException("Could not open output stream for saving image.")
          } finally {
            if (exportBmp !== currentBmp) {
              exportBmp.recycle()
            }
          }
        }
        _events.emit(UiEvent.ShowSnackbar("Saved screen #${entry.index} successfully."))
      } catch (e: Exception) {
        _events.emit(UiEvent.ShowSnackbar("Failed to save image: ${e.message}", isError = true))
      }
    }
  }

  fun revertEntry(index: Int) {
    val current = _uiState.value.container ?: return
    val origEntry = originalContainer?.entries?.getOrNull(index) ?: return
    val currentEntry = current.entries.getOrNull(index) ?: return
    if (!currentEntry.isModified) return

    val activeSpec = currentEntry.spec ?: origEntry.spec
    val restoredEntry =
      currentEntry.copy(
        compressedBytes = origEntry.compressedBytes,
        rawSha256 = origEntry.rawSha256,
        spec = activeSpec,
        isModified = false,
      )

    clearInspectedCache()
    viewModelScope.launch {
      _uiState.update { it.copy(isBusy = true, busyMessage = "Restoring original screen #$index…") }
      try {
        val (thumbBmp, previewBmp) =
          withContext(Dispatchers.Default) {
            val raw = getOrInflateRaw(restoredEntry)
            val thumb = activeSpec?.let { PixelBitmapConverter.decodeThumbnail(raw, it, 320) }
            val preview =
              if (_uiState.value.inspectedIndex == index && activeSpec != null) {
                PixelBitmapConverter.decodeThumbnail(raw, activeSpec, maxEdgePx = 800)
              } else {
                null
              }
            thumb to preview
          }

        val updatedThumbs = _uiState.value.thumbnails.toMutableMap()
        if (thumbBmp != null) {
          updatedThumbs[index] = thumbBmp
        }
        val updatedEntries =
          current.entries.map { if (it.index == index) restoredEntry else it }

        _uiState.update { state ->
          state.copy(
            isBusy = false,
            busyMessage = null,
            container = current.copy(entries = updatedEntries),
            thumbnails = updatedThumbs,
            inspectedFullBitmap =
              if (state.inspectedIndex == index) previewBmp ?: state.inspectedFullBitmap
              else state.inspectedFullBitmap,
            lastBuildOutput = null,
            buildErrorMessage = null,
          )
        }
        _events.emit(UiEvent.ShowSnackbar("Reverted screen #$index to original"))
      } catch (e: Exception) {
        _uiState.update { it.copy(isBusy = false, busyMessage = null) }
        _events.emit(UiEvent.ShowSnackbar("Could not revert screen #$index: ${e.message}", isError = true))
      }
    }
  }

  fun applyManualSpec(
    index: Int,
    width: Int,
    height: Int,
    format: PixelFormat,
    applyToMatchingByteSize: Boolean,
  ) {
    val current = _uiState.value.container ?: return
    val targetEntry = current.entries.getOrNull(index) ?: return
    if (!MtkLogoCodec.isSensibleResolution(width, height)) {
      viewModelScope.launch {
        _events.emit(
          UiEvent.ShowSnackbar(
            "Resolution ${width}×${height} is outside sensible display screen sizes.",
            isError = true,
          )
        )
      }
      return
    }
    val expected = width.toLong() * height.toLong() * format.bytesPerPixel.toLong()
    if (expected != targetEntry.rawByteSize.toLong()) {
      viewModelScope.launch {
        _events.emit(
          UiEvent.ShowSnackbar(
            "Size mismatch: ${width}x${height}x${format.bytesPerPixel} = $expected B, but image #$index raw stream is ${targetEntry.rawByteSize} B.",
            isError = true,
          )
        )
      }
      return
    }

    val matchingEntries =
      if (applyToMatchingByteSize) {
        current.entries.filter {
          it.index == index || (it.spec == null && it.rawByteSize == targetEntry.rawByteSize)
        }
      } else {
        listOf(targetEntry)
      }

    val isSameSpec =
      targetEntry.spec?.width == width &&
        targetEntry.spec.height == height &&
        targetEntry.spec.pixelFormat == format
    if (isSameSpec && matchingEntries.size <= 1) {
      return
    }

    val newSpec = ImageSpec(width, height, format, isAutoDetected = false)
    val showLoadingBanner = matchingEntries.size > 2
    applySpecJob?.cancel()
    fullResZoomJob?.cancel()
    applySpecJob =
      viewModelScope.launch {
        if (showLoadingBanner) {
          _uiState.update { it.copy(isBusy = true, busyMessage = "Decoding pixels…") }
        }
        try {
          val inspectedIdx = _uiState.value.inspectedIndex
          val (decodedThumbs, previewForInspected) =
            withContext(Dispatchers.Default) {
              var previewBmp: Bitmap? = null
              val pairs = coroutineScope {
                matchingEntries
                  .map { entry ->
                    async(Dispatchers.Default) {
                      val raw =
                        if (entry.index == index) getOrInflateRaw(entry)
                        else MtkLogoCodec.inflateZlib(entry.compressedBytes)
                      val thumb = PixelBitmapConverter.decodeThumbnail(raw, newSpec, 320)
                      if (entry.index == inspectedIdx) {
                        previewBmp = PixelBitmapConverter.decodeThumbnail(raw, newSpec, maxEdgePx = 800)
                      }
                      entry.index to thumb
                    }
                  }
                  .awaitAll()
              }
              pairs to previewBmp
            }

          val matchedSet = matchingEntries.mapTo(HashSet(matchingEntries.size)) { it.index }
          _uiState.update { state ->
            val latestContainer = state.container ?: return@update state
            val updatedThumbs = state.thumbnails.toMutableMap()
            for ((idx, bmp) in decodedThumbs) {
              updatedThumbs[idx] = bmp
            }
            val updatedEntries =
              latestContainer.entries.map { entry ->
                if (entry.index in matchedSet) entry.copy(spec = newSpec) else entry
              }
            state.copy(
              isBusy = if (showLoadingBanner) false else state.isBusy,
              busyMessage = if (showLoadingBanner) null else state.busyMessage,
              container = latestContainer.copy(entries = updatedEntries),
              thumbnails = updatedThumbs,
              inspectedFullBitmap = previewForInspected ?: state.inspectedFullBitmap,
            )
          }
          if (matchingEntries.size > 1) {
            _events.emit(
              UiEvent.ShowSnackbar(
                "Applied ${width}×${height} ${format.shortLabel} to ${matchingEntries.size} screens"
              )
            )
          }
        } catch (e: kotlinx.coroutines.CancellationException) {
          throw e
        } catch (e: Exception) {
          if (showLoadingBanner) {
            _uiState.update { it.copy(isBusy = false, busyMessage = null) }
          }
          _events.emit(UiEvent.ShowSnackbar("Decode error: ${e.message}", isError = true))
        }
      }
  }

  private var pendingReplaceTarget: PendingReplaceTarget? = null

  fun preparePhotoReplace(target: PendingReplaceTarget) {
    pendingReplaceTarget = target
  }

  fun onPhotoSelected(uri: Uri?) {
    val target = pendingReplaceTarget
    pendingReplaceTarget = null
    if (uri != null && target != null) {
      replaceImageWithPhoto(target, uri)
    }
  }

  fun replaceImageWithPhoto(target: PendingReplaceTarget, photoUri: Uri) {
    val current = _uiState.value.container ?: return
    val fitMode = _uiState.value.fitMode

    val targetIndices: List<Int> =
      when (target) {
        is PendingReplaceTarget.Single -> {
          val entry = current.entries.getOrNull(target.index)
          if (entry != null && MtkLogoCodec.isSensibleScreenEntry(entry)) listOf(target.index)
          else emptyList()
        }
      }

    if (targetIndices.isEmpty()) {
      viewModelScope.launch {
        _events.emit(
          UiEvent.ShowSnackbar("No eligible screen images selected for replacement.", isError = true)
        )
      }
      return
    }

    val missingSpecs = targetIndices.filter { current.entries[it].spec == null }
    if (missingSpecs.isNotEmpty()) {
      viewModelScope.launch {
        _events.emit(
          UiEvent.ShowSnackbar(
            "Image #${missingSpecs.first()} needs dimensions set before replacement.",
            isError = true,
          )
        )
      }
      return
    }

    viewModelScope.launch {
      _uiState.update {
        it.copy(
          isBusy = true,
          busyMessage = "Converting & compressing image(s)…",
          buildErrorMessage = null,
        )
      }
      try {
        val specs = targetIndices.mapNotNull { current.entries[it].spec }
        val maxTargetEdge = specs.maxOf { maxOf(it.width, it.height) }.coerceAtLeast(1080)

        val sourceBitmap =
          withContext(Dispatchers.IO) { decodePhotoBitmap(photoUri, maxTargetEdge * 2) }

        val updatedThumbs = _uiState.value.thumbnails.toMutableMap()
        var updatedInspectedBmp = _uiState.value.inspectedFullBitmap
        val inspectedIdx = _uiState.value.inspectedIndex

        val updatedEntries =
          withContext(Dispatchers.Default) {
            // Cache encoded raw + compressed bytes per unique ImageSpec to avoid redundant work
            // when replacing multiple boot logos of identical resolution and format.
            val encodedCache = HashMap<ImageSpec, Triple<ByteArray, String, Bitmap>>()
            val targetSet = targetIndices.toSet()

            current.entries.map { entry ->
              if (entry.index !in targetSet) {
                entry
              } else {
                val spec = entry.spec!!
                val (compBytes, rawSha, thumbBmp) =
                  encodedCache.getOrPut(spec) {
                    val raw = PixelBitmapConverter.encodeBitmapToRaw(sourceBitmap, spec, fitMode)
                    val comp = MtkLogoCodec.deflateZlib(raw)
                    val sha = MtkLogoCodec.sha256Hex(raw)
                    val thumb = PixelBitmapConverter.decodeThumbnail(raw, spec, 360)
                    Triple(comp, sha, thumb)
                  }
                updatedThumbs[entry.index] = thumbBmp
                if (entry.index == inspectedIdx) {
                  val raw = MtkLogoCodec.inflateZlib(compBytes)
                  cachedRawEntry = Triple(entry.index, compBytes, raw)
                  updatedInspectedBmp = PixelBitmapConverter.decodeThumbnail(raw, spec, maxEdgePx = 800)
                }
                entry.copy(
                  compressedBytes = compBytes,
                  rawSha256 = rawSha,
                  isModified = true,
                )
              }
            }
          }

        sourceBitmap.recycle()

        _uiState.update {
          it.copy(
            isBusy = false,
            busyMessage = null,
            container = current.copy(entries = updatedEntries),
            thumbnails = updatedThumbs,
            inspectedFullBitmap = updatedInspectedBmp,
            lastBuildOutput = null,
          )
        }

        val count = targetIndices.size
        val msg =
          if (count == 1) {
            "Replaced #${targetIndices.first()} (${fitMode.shortLabel})"
          } else {
            "Replaced $count boot logos (${fitMode.shortLabel})"
          }
        _events.emit(UiEvent.ShowSnackbar(msg))
      } catch (e: Exception) {
        _uiState.update { it.copy(isBusy = false, busyMessage = null) }
        _events.emit(UiEvent.ShowSnackbar(e.message ?: "Image replacement failed", isError = true))
      }
    }
  }

  fun buildAndExport() {
    val state = _uiState.value
    val container = state.container ?: return
    val trim = state.trimTo512
    val maxLimit = state.effectiveBuildLimitBytes
    viewModelScope.launch {
      _uiState.update {
        it.copy(isBusy = true, busyMessage = "Building & verifying new_logo.img…", buildErrorMessage = null)
      }
      try {
        val output =
          withContext(Dispatchers.Default) {
            MtkLogoCodec.build(container, trimTo512 = trim, maxFileSizeBytes = maxLimit)
          }
        _uiState.update {
          it.copy(isBusy = false, busyMessage = null, lastBuildOutput = output, buildErrorMessage = null)
        }
        _events.emit(UiEvent.LaunchCreateDocument("new_logo.img"))
      } catch (e: Exception) {
        val errMsg = e.message ?: "Build failed."
        _uiState.update {
          it.copy(isBusy = false, busyMessage = null, lastBuildOutput = null, buildErrorMessage = errMsg)
        }
        _events.emit(UiEvent.ShowSnackbar(errMsg, isError = true))
      }
    }
  }

  fun buildOnlyVerify() {
    val state = _uiState.value
    val container = state.container ?: return
    val trim = state.trimTo512
    val maxLimit = state.effectiveBuildLimitBytes
    viewModelScope.launch {
      _uiState.update {
        it.copy(isBusy = true, busyMessage = "Verifying build…", buildErrorMessage = null)
      }
      try {
        val output =
          withContext(Dispatchers.Default) {
            MtkLogoCodec.build(container, trimTo512 = trim, maxFileSizeBytes = maxLimit)
          }
        _uiState.update {
          it.copy(isBusy = false, busyMessage = null, lastBuildOutput = output, buildErrorMessage = null)
        }
        _events.emit(
          UiEvent.ShowSnackbar(
            "Verified ${output.verifiedImageCount} images · ${formatByteSize(output.bytes.size.toLong())}"
          )
        )
      } catch (e: Exception) {
        val errMsg = e.message ?: "Build verification failed."
        _uiState.update {
          it.copy(isBusy = false, busyMessage = null, lastBuildOutput = null, buildErrorMessage = errMsg)
        }
        _events.emit(UiEvent.ShowSnackbar(errMsg, isError = true))
      }
    }
  }

  fun saveBuiltToUri(uri: Uri) {
    val output = _uiState.value.lastBuildOutput ?: return
    viewModelScope.launch {
      _uiState.update { it.copy(isBusy = true, busyMessage = "Saving new_logo.img…") }
      try {
        withContext(Dispatchers.IO) {
          getApplication<Application>().contentResolver.openOutputStream(uri)?.use { stream ->
            stream.write(output.bytes)
            stream.flush()
          } ?: throw IllegalStateException("Unable to open output destination.")
        }
        _uiState.update { it.copy(isBusy = false, busyMessage = null) }
        _events.emit(
          UiEvent.ShowSnackbar("Saved new_logo.img (${formatByteSize(output.bytes.size.toLong())})")
        )
      } catch (e: Exception) {
        _uiState.update { it.copy(isBusy = false, busyMessage = null) }
        _events.emit(UiEvent.ShowSnackbar(e.message ?: "Failed to save file", isError = true))
      }
    }
  }

  fun setShowRootSheet(show: Boolean) {
    _uiState.update { it.copy(showRootSheet = show) }
    if (show) {
      refreshRootEnvironment()
    }
  }

  fun selectPartition(index: Int) {
    _uiState.update { it.copy(selectedPartitionIndex = index) }
  }

  private var pendingFlashTargets: List<PartitionTarget> = emptyList()

  fun prepareFlashFile(targets: List<PartitionTarget>) {
    pendingFlashTargets = targets
  }

  fun onFlashFileSelected(uri: Uri?) {
    val targets = pendingFlashTargets
    pendingFlashTargets = emptyList()
    if (uri != null && targets.isNotEmpty()) {
      flashExternalUriToPartitions(uri, targets)
    }
  }

  private fun flashExternalUriToPartitions(uri: Uri, targets: List<PartitionTarget>) {
    val isDualSlot = targets.size > 1
    val targetLabel = if (isDualSlot) "Slot A & B" else targets.first().slot.label
    viewModelScope.launch {
      _uiState.update {
        it.copy(
          isBusy = true,
          busyMessage = "Flashing $targetLabel…",
        )
      }
      try {
        val (bytes, expectedSha) =
          withContext(Dispatchers.IO) {
            val resolver = getApplication<Application>().contentResolver
            val fileBytes =
              resolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("Could not read selected file.")
            val name = resolveFileName(uri) ?: "logo.img"
            MtkLogoCodec.parse(fileBytes, name)
            fileBytes to MtkLogoCodec.sha256Hex(fileBytes)
          }

        val flashResult =
          if (isDualSlot) {
            val slotA = targets.firstOrNull { it.slot == LogoSlot.SLOT_A } ?: targets[0]
            val slotB = targets.firstOrNull { it.slot == LogoSlot.SLOT_B } ?: targets[1]
            rootManager.flashBothSlotsAndVerify(slotA, slotB, bytes, expectedSha)
          } else {
            rootManager.flashWithAutoBackupAndVerify(
              target = targets.first(),
              newLogoBytes = bytes,
              expectedSha256 = expectedSha,
              createBackup = false,
            )
          }
        val refreshedEnv = rootManager.probeEnvironment()

        _uiState.update {
          it.copy(
            isBusy = false,
            busyMessage = null,
            lastFlashResult = flashResult,
            rootEnv = refreshedEnv,
            showRebootDialog = flashResult.verified,
            rebootDialogMessage =
              if (flashResult.verified) "Verified. Reboot device now to apply changes?"
              else null,
          )
        }
        val msg =
          if (flashResult.verified) {
            "Flashed & SHA-256 verified on $targetLabel"
          } else {
            "Flash finished but SHA-256 verification mismatched!"
          }
        _events.emit(UiEvent.ShowSnackbar(msg, isError = !flashResult.verified))
      } catch (e: Exception) {
        _uiState.update { it.copy(isBusy = false, busyMessage = null) }
        _events.emit(UiEvent.ShowSnackbar(e.message ?: "Flash failed", isError = true))
      }
    }
  }

  fun backupPartition(target: PartitionTarget) {
    viewModelScope.launch {
      _uiState.update {
        it.copy(isBusy = true, busyMessage = "Backing up ${target.slot.label}…")
      }
      try {
        val record = rootManager.backupPartition(target)
        val refreshedEnv = rootManager.probeEnvironment()
        _uiState.update {
          it.copy(isBusy = false, busyMessage = null, rootEnv = refreshedEnv)
        }
        _events.emit(
          UiEvent.ShowSnackbar(
            "Backup saved for ${target.slot.label} (${formatByteSize(record.byteSize.toLong())})"
          )
        )
      } catch (e: Exception) {
        _uiState.update { it.copy(isBusy = false, busyMessage = null) }
        _events.emit(UiEvent.ShowSnackbar(e.message ?: "Backup failed", isError = true))
      }
    }
  }

  fun exportLatestBackup() {
    val backup = _uiState.value.rootEnv?.latestBackup ?: return
    val name =
      if (backup.slotLabel.contains("_a")) "logo_a_backup.img"
      else if (backup.slotLabel.contains("_b")) "logo_b_backup.img"
      else "logo_backup.img"
    viewModelScope.launch { _events.emit(UiEvent.LaunchExportBackup(name)) }
  }

  fun saveExportedBackupToUri(uri: Uri) {
    val backup = _uiState.value.rootEnv?.latestBackup ?: return
    viewModelScope.launch {
      _uiState.update { it.copy(isBusy = true, busyMessage = "Exporting backup .img…") }
      try {
        val bytes = rootManager.readSavedBackupBytes(backup)
        withContext(Dispatchers.IO) {
          getApplication<Application>().contentResolver.openOutputStream(uri)?.use { stream ->
            stream.write(bytes)
            stream.flush()
          } ?: throw IllegalStateException("Unable to open output destination.")
        }
        _uiState.update { it.copy(isBusy = false, busyMessage = null) }
        _events.emit(
          UiEvent.ShowSnackbar("Backup exported (${formatByteSize(bytes.size.toLong())})")
        )
      } catch (e: Exception) {
        _uiState.update { it.copy(isBusy = false, busyMessage = null) }
        _events.emit(UiEvent.ShowSnackbar(e.message ?: "Failed to export backup", isError = true))
      }
    }
  }

  fun restoreBackup() {
    viewModelScope.launch {
      _uiState.update { it.copy(isBusy = true, busyMessage = "Restoring backup via dd…") }
      try {
        val res = rootManager.restoreLatestBackup()
        _uiState.update {
          it.copy(
            isBusy = false,
            busyMessage = null,
            lastFlashResult = res,
            showRebootDialog = res.verified,
            rebootDialogMessage =
              if (res.verified) "Verified. Reboot device now to apply changes?"
              else null,
          )
        }
        val msg =
          if (res.verified) {
            "Backup restored & SHA-256 verified"
          } else {
            "Backup written, SHA-256 mismatch!"
          }
        _events.emit(UiEvent.ShowSnackbar(msg, isError = !res.verified))
      } catch (e: Exception) {
        _uiState.update { it.copy(isBusy = false, busyMessage = null) }
        _events.emit(UiEvent.ShowSnackbar(e.message ?: "Restore backup failed", isError = true))
      }
    }
  }

  fun requestRebootDialog(message: String? = null) {
    _uiState.update {
      it.copy(
        showRebootDialog = true,
        rebootDialogMessage = message ?: "Reboot your device now?",
      )
    }
  }

  fun dismissRebootDialog() {
    _uiState.update { it.copy(showRebootDialog = false, rebootDialogMessage = null) }
  }

  fun confirmReboot() {
    viewModelScope.launch {
      _uiState.update {
        it.copy(
          showRebootDialog = false,
          rebootDialogMessage = null,
          isBusy = true,
          busyMessage = "Rebooting device…",
        )
      }
      try {
        rootManager.rebootDevice()
      } catch (e: Exception) {
        _uiState.update { it.copy(isBusy = false, busyMessage = null) }
        _events.emit(UiEvent.ShowSnackbar(e.message ?: "Reboot failed", isError = true))
      }
    }
  }

  private fun resolveFileName(uri: Uri): String? {
    val resolver = getApplication<Application>().contentResolver
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
      if (cursor.moveToFirst()) {
        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (idx >= 0) return cursor.getString(idx)
      }
    }
    return uri.lastPathSegment?.substringAfterLast('/')
  }

  private fun decodePhotoBitmap(uri: Uri, maxEdge: Int): Bitmap {
    val resolver = getApplication<Application>().contentResolver
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      val source = ImageDecoder.createSource(resolver, uri)
      ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val w = info.size.width
        val h = info.size.height
        val longest = maxOf(w, h)
        if (longest > maxEdge && maxEdge > 0) {
          val scale = maxEdge.toFloat() / longest.toFloat()
          decoder.setTargetSize(
            (w * scale).toInt().coerceAtLeast(1),
            (h * scale).toInt().coerceAtLeast(1),
          )
        }
      }
    } else {
      val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
      var sample = 1
      val longest = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
      while (longest / sample > maxEdge * 2 && maxEdge > 0) {
        sample *= 2
      }
      val decodeOpts =
        BitmapFactory.Options().apply {
          inSampleSize = sample
          inPreferredConfig = Bitmap.Config.ARGB_8888
        }
      resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
        ?: throw IllegalStateException("Failed to decode selected photo.")
    }
  }

  fun dismissBuildError() {
    _uiState.update { it.copy(buildErrorMessage = null) }
  }
}

fun formatByteSize(bytes: Long): String {
  if (bytes < 1024L) return "$bytes B"
  val kb = bytes / 1024.0
  if (kb < 1024.0) return String.format(java.util.Locale.US, "%.1f KB", kb)
  val mb = kb / 1024.0
  return String.format(java.util.Locale.US, "%.2f MB", mb)
}
