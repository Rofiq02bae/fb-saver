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
import com.app.statussaver.data.repository.FbRepository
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
    private val _state = MutableStateFlow(FbUiState(history = repository.loadHistory()))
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
        _state.update {
            it.copy(
                url = target,
                status = FbStatus.FETCHING_PREVIEW,
                mediaInfo = null,
                errorMessage = null,
                progress = 0f,
                savedCount = 0,
                lastFailedDuringDownload = false,
            )
        }
        return try {
            val info = repository.extractMedia(target)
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
        val totalItems = if (media.mediaType.isVideoLike) {
            1
        } else {
            media.photoUrls.size.coerceAtLeast(1)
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
            val savedItems = repository.downloadAndSave(media, quality) { progress ->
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
            val updatedHistory = savedItems + _state.value.history
            repository.saveHistory(updatedHistory)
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
        repository.saveHistory(updated)
        _state.update { it.copy(history = updated) }
    }

    fun clearHistory() {
        repository.saveHistory(emptyList())
        _state.update { it.copy(history = emptyList()) }
    }

    fun historyItemForPreview(item: DownloadHistoryItem): MediaType = item.mediaType
}
