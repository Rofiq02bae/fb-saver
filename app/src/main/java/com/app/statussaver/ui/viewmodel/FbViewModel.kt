package com.app.statussaver.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.app.statussaver.data.model.DownloadHistoryItem
import com.app.statussaver.data.model.FbErrorType
import com.app.statussaver.data.model.FbMediaInfo
import com.app.statussaver.data.model.FbSaverException
import com.app.statussaver.data.model.MediaType
import com.app.statussaver.data.model.VideoQuality
import com.app.statussaver.data.repository.DownloadService
import com.app.statussaver.data.repository.FbRepository
import com.app.statussaver.data.repository.HistoryStorageService
import com.app.statussaver.data.repository.IgRepository
import com.app.statussaver.data.repository.ThreadsRepository
import com.app.statussaver.data.repository.XRepository
import com.app.statussaver.utils.PlatformUrlUtils
import com.app.statussaver.utils.SupportedPlatform
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class FbStatus {
    IDLE,
    FETCHING_PREVIEW,
    PREVIEW_READY,
    DOWNLOADING,
    SUCCESS,
    ERROR,
}

data class FbUiState(
    val status: FbStatus = FbStatus.IDLE,
    val url: String = "",
    val platform: SupportedPlatform = SupportedPlatform.UNKNOWN,
    val mediaInfo: FbMediaInfo? = null,
    val selectedQuality: VideoQuality = VideoQuality.HD,
    val progress: Float = 0f,
    val receivedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Double = 0.0,
    val currentItemIndex: Int = 0,
    val totalItems: Int = 0,
    val errorMessage: String? = null,
    val lastFailedDuringDownload: Boolean = false,
    val savedCount: Int = 0,
    val history: List<DownloadHistoryItem> = emptyList(),
)

class FbViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = FbRepository(application)
    private val historyStorage = HistoryStorageService(application)
    private val threadsRepository = ThreadsRepository(application)
    private val igRepository = IgRepository(application)
    private val xRepository = XRepository(application)
    private val _state = MutableStateFlow(FbUiState(history = historyStorage.loadHistory()))
    val state: StateFlow<FbUiState> = _state.asStateFlow()
    private var activeJob: Job? = null

    fun updateUrl(value: String) {
        _state.update { it.copy(url = value, errorMessage = null) }
    }

    fun clear() {
        cancelDownload()
        _state.update {
            FbUiState(history = it.history)
        }
    }

    fun selectQuality(quality: VideoQuality) {
        _state.update { it.copy(selectedQuality = quality) }
    }

    fun fetchPreview(overrideUrl: String? = null) {
        val target = (overrideUrl ?: _state.value.url).trim()
        if (target.isEmpty()) {
            _state.update {
                it.copy(
                    status = FbStatus.ERROR,
                    errorMessage = FbSaverException(FbErrorType.INVALID_LINK).userMessage,
                    lastFailedDuringDownload = false,
                )
            }
            return
        }
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            fetchPreviewInternal(target)
        }
    }

    private suspend fun fetchPreviewInternal(target: String): FbMediaInfo? {
        val platform = PlatformUrlUtils.detectPlatform(target)
        _state.update {
            it.copy(
                url = target,
                platform = platform,
                status = FbStatus.FETCHING_PREVIEW,
                mediaInfo = null,
                errorMessage = null,
                progress = 0f,
                savedCount = 0,
                lastFailedDuringDownload = false,
            )
        }
        return try {
            val info = when (platform) {
                SupportedPlatform.THREADS -> threadsRepository.extractMedia(target)
                SupportedPlatform.INSTAGRAM -> igRepository.extractMedia(target)
                SupportedPlatform.X -> xRepository.extractMedia(target)
                SupportedPlatform.FACEBOOK -> repository.extractMedia(target)
                SupportedPlatform.UNKNOWN -> {
                    // Melempar error INVALID_LINK dengan pesan yang jelas.
                    PlatformUrlUtils.parse(target)
                    throw FbSaverException(
                        FbErrorType.INVALID_LINK,
                        "Unknown platform",
                        "Tautan tidak dikenali. Gunakan tautan post publik Facebook, Threads, Instagram, atau X.",
                    )
                }
            }
            val defaultQuality = if (info.hasHd) VideoQuality.HD else VideoQuality.SD
            _state.update {
                it.copy(
                    status = FbStatus.PREVIEW_READY,
                    mediaInfo = info,
                    selectedQuality = defaultQuality,
                    errorMessage = null,
                )
            }
            info
        } catch (e: CancellationException) {
            throw e
        } catch (e: FbSaverException) {
            _state.update {
                it.copy(
                    status = FbStatus.ERROR,
                    errorMessage = e.userMessage,
                    lastFailedDuringDownload = false,
                )
            }
            null
        } catch (_: Exception) {
            _state.update {
                it.copy(
                    status = FbStatus.ERROR,
                    errorMessage = FbSaverException(FbErrorType.UNKNOWN).userMessage,
                    lastFailedDuringDownload = false,
                )
            }
            null
        }
    }

    fun startDownload() {
        if (_state.value.status == FbStatus.DOWNLOADING ||
            _state.value.status == FbStatus.FETCHING_PREVIEW
        ) {
            return
        }
        val existingMedia = _state.value.mediaInfo
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            val media = existingMedia ?: run {
                val target = _state.value.url.trim()
                if (target.isEmpty()) {
                    _state.update {
                        it.copy(
                            status = FbStatus.ERROR,
                            errorMessage = FbSaverException(FbErrorType.INVALID_LINK).userMessage,
                        )
                    }
                    return@launch
                }
                fetchPreviewInternal(target) ?: return@launch
            }
            runDownload(media)
        }
    }

    private suspend fun runDownload(media: FbMediaInfo) {
        val totalItems = when {
            media.albumItems.isNotEmpty() && !media.mediaType.isVideoLike -> media.albumItems.size
            media.mediaType.isVideoLike -> 1
            else -> media.photoUrls.size.coerceAtLeast(1)
        }
        _state.update {
            it.copy(
                status = FbStatus.DOWNLOADING,
                progress = 0f,
                receivedBytes = 0L,
                totalBytes = media.fileSizeBytes ?: 0L,
                speedBytesPerSec = 0.0,
                currentItemIndex = 1,
                totalItems = totalItems,
                errorMessage = null,
                lastFailedDuringDownload = false,
            )
        }
        try {
            val quality = _state.value.selectedQuality
            val platform = _state.value.platform
            val savedItems = when (platform) {
                SupportedPlatform.THREADS -> threadsRepository.downloadAndSave(media, quality) { progress ->
                    applyProgress(progress)
                }
                SupportedPlatform.INSTAGRAM -> igRepository.downloadAndSave(media, quality) { progress ->
                    applyProgress(progress)
                }
                SupportedPlatform.X -> xRepository.downloadAndSave(media, quality) { progress ->
                    applyProgress(progress)
                }
                else -> repository.downloadAndSave(media, quality) { progress ->
                    applyProgress(
                        DownloadService.DownloadProgress(
                            progress = progress.progress,
                            receivedBytes = progress.receivedBytes,
                            totalBytes = progress.totalBytes,
                            speedBytesPerSec = progress.speedBytesPerSec,
                            currentIndex = progress.currentIndex,
                            totalItems = progress.totalItems,
                        ),
                    )
                }
            }
            val updatedHistory = savedItems + _state.value.history
            historyStorage.saveHistory(updatedHistory)
            _state.update {
                it.copy(
                    status = FbStatus.SUCCESS,
                    progress = 1f,
                    savedCount = savedItems.size,
                    history = updatedHistory,
                    errorMessage = null,
                    lastFailedDuringDownload = false,
                )
            }
        } catch (e: CancellationException) {
            _state.update {
                it.copy(
                    status = FbStatus.PREVIEW_READY,
                    progress = 0f,
                    speedBytesPerSec = 0.0,
                    errorMessage = null,
                )
            }
            throw e
        } catch (e: FbSaverException) {
            _state.update {
                it.copy(
                    status = FbStatus.ERROR,
                    errorMessage = e.userMessage,
                    lastFailedDuringDownload = true,
                )
            }
        } catch (_: Exception) {
            _state.update {
                it.copy(
                    status = FbStatus.ERROR,
                    errorMessage = FbSaverException(FbErrorType.UNKNOWN).userMessage,
                    lastFailedDuringDownload = true,
                )
            }
        } finally {
            activeJob = null
        }
    }

    private fun applyProgress(progress: DownloadService.DownloadProgress) {
        _state.update { state ->
            if (state.status != FbStatus.DOWNLOADING) {
                state
            } else {
                state.copy(
                    progress = progress.progress,
                    receivedBytes = progress.receivedBytes,
                    totalBytes = progress.totalBytes,
                    speedBytesPerSec = progress.speedBytesPerSec,
                    currentItemIndex = progress.currentIndex,
                    totalItems = progress.totalItems,
                )
            }
        }
    }

    fun cancelDownload() {
        if (_state.value.status == FbStatus.DOWNLOADING) {
            activeJob?.cancel()
        }
    }

    fun retry() {
        val current = _state.value
        if (current.lastFailedDuringDownload && current.mediaInfo != null) {
            startDownload()
        } else if (current.url.isNotBlank()) {
            fetchPreview()
        }
    }

    fun removeHistory(id: String) {
        val updated = _state.value.history.filterNot { it.id == id }
        historyStorage.saveHistory(updated)
        _state.update { it.copy(history = updated) }
    }

    fun clearHistory() {
        historyStorage.saveHistory(emptyList())
        _state.update { it.copy(history = emptyList()) }
    }

    fun historyItemForPreview(item: DownloadHistoryItem): MediaType = item.mediaType
}
