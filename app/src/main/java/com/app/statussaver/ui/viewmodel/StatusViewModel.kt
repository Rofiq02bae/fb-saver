package com.app.statussaver.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.app.statussaver.data.model.StatusItem
import com.app.statussaver.data.model.StatusTab
import com.app.statussaver.data.model.WhatsAppSource
import com.app.statussaver.data.repository.StatusRepository
import com.app.statussaver.utils.PermissionHelper
import com.app.statussaver.worker.StatusTempScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class StatusUiState(
    val source: WhatsAppSource = WhatsAppSource.REGULAR,
    val tab: StatusTab = StatusTab.PHOTO,
    val grantedUris: Map<WhatsAppSource, Uri?> = emptyMap(),
    val statuses: List<StatusItem> = emptyList(),
    val savedItems: List<StatusItem> = emptyList(),
    val selectedUris: Set<String> = emptySet(),
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val saveDone: Int = 0,
    val saveTotal: Int = 0,
    val tempSavingEnabled: Boolean = false,
    val tempCacheCount: Int = 0,
    val tempCacheSizeBytes: Long = 0L,
    val message: String? = null,
    val errorMessage: String? = null,
) {
    val currentUri: Uri? get() = grantedUris[source]
    val isSelectionMode: Boolean get() = selectedUris.isNotEmpty()

    fun itemsForTab(): List<StatusItem> = when (tab) {
        StatusTab.PHOTO -> statuses.filter { !it.isVideo }
        StatusTab.VIDEO -> statuses.filter { it.isVideo }
        StatusTab.SAVED -> savedItems
    }
}

class StatusViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = StatusRepository(application)
    private val _state = MutableStateFlow(StatusUiState())
    val state: StateFlow<StatusUiState> = _state.asStateFlow()

    init {
        refreshGrantedUris()
        _state.update {
            it.copy(
                tempSavingEnabled = StatusTempScheduler.isEnabled(getApplication()),
            )
        }
        refresh()
        refreshSaved()
    }

    private fun refreshGrantedUris() {
        val app = getApplication<Application>()
        val uris = WhatsAppSource.entries.associateWith {
            PermissionHelper.getPersistedUri(app, it)
        }
        _state.update { it.copy(grantedUris = uris) }
    }

    fun selectSource(source: WhatsAppSource) {
        _state.update {
            it.copy(
                source = source,
                statuses = emptyList(),
                selectedUris = emptySet(),
                errorMessage = null,
            )
        }
        refresh()
    }

    fun selectTab(tab: StatusTab) {
        _state.update { it.copy(tab = tab, selectedUris = emptySet()) }
        if (tab == StatusTab.SAVED) refreshSaved()
    }

    fun onFolderPicked(source: WhatsAppSource, uri: Uri) {
        val app = getApplication<Application>()
        PermissionHelper.persistPermission(app, source, uri)
        refreshGrantedUris()
        _state.update {
            it.copy(
                source = source,
                statuses = emptyList(),
                selectedUris = emptySet(),
                errorMessage = null,
            )
        }
        refresh()
    }

    fun refresh() {
        val current = _state.value
        val treeUri = current.currentUri
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    repository.listStatuses(treeUri, current.source)
                }
            }
            val stats = runCatching {
                withContext(Dispatchers.IO) {
                    StatusTempScheduler.tempStats(getApplication())
                }
            }.getOrDefault(0 to 0L)
            result.fold(
                onSuccess = { items ->
                    _state.update {
                        val updated = it.copy(
                            isLoading = false,
                            tempCacheCount = stats.first,
                            tempCacheSizeBytes = stats.second,
                        )
                        if (it.source == current.source) {
                            updated.copy(
                                statuses = items,
                                selectedUris = it.selectedUris.filter { uri ->
                                    items.any { item -> item.uri.toString() == uri }
                                }.toSet(),
                            )
                        } else {
                            updated
                        }
                    }
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(
                            isLoading = false,
                            tempCacheCount = stats.first,
                            tempCacheSizeBytes = stats.second,
                            errorMessage = error.message ?: "Gagal membaca folder status",
                        )
                    }
                },
            )
        }
    }

    fun refreshSaved() {
        viewModelScope.launch {
            val items = runCatching {
                withContext(Dispatchers.IO) { repository.querySavedStatuses() }
            }.getOrDefault(emptyList())
            _state.update { it.copy(savedItems = items) }
        }
    }

    fun toggleSelection(item: StatusItem) {
        val key = item.uri.toString()
        _state.update { state ->
            val next = state.selectedUris.toMutableSet()
            if (!next.add(key)) next.remove(key)
            state.copy(selectedUris = next)
        }
    }

    fun clearSelection() {
        _state.update { it.copy(selectedUris = emptySet()) }
    }

    fun selectAllVisible() {
        _state.update { state ->
            val visible = state.itemsForTab().map { it.uri.toString() }.toSet()
            val keys = state.selectedUris + visible
            state.copy(selectedUris = keys)
        }
    }

    fun saveSelected() {
        val state = _state.value
        val items = state.itemsForTab().filter { it.uri.toString() in state.selectedUris }
        saveItems(items, clearSelectionAfter = true)
    }

    fun saveSingle(item: StatusItem) {
        saveItems(listOf(item), clearSelectionAfter = false)
    }

    private fun saveItems(items: List<StatusItem>, clearSelectionAfter: Boolean) {
        if (items.isEmpty() || _state.value.isSaving) return
        viewModelScope.launch {
            _state.update {
                it.copy(
                    isSaving = true,
                    saveDone = 0,
                    saveTotal = items.size,
                    errorMessage = null,
                    message = null,
                )
            }
            var savedCount = 0
            try {
                withContext(Dispatchers.IO) {
                    for (item in items) {
                        repository.saveToGallery(item)
                        savedCount++
                        _state.update { it.copy(saveDone = savedCount) }
                    }
                }
                _state.update {
                    it.copy(
                        isSaving = false,
                        message = "Berhasil menyimpan $savedCount status ke Galeri!",
                        selectedUris = if (clearSelectionAfter) emptySet() else it.selectedUris,
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isSaving = false,
                        errorMessage = "Gagal menyimpan file ke galeri: ${e.message ?: "kesalahan tidak diketahui"}",
                    )
                }
            } finally {
                refreshSaved()
            }
        }
    }

    fun setTempSavingEnabled(enabled: Boolean) {
        val app = getApplication<Application>()
        StatusTempScheduler.setEnabled(app, enabled)
        _state.update {
            it.copy(
                tempSavingEnabled = enabled,
                message = if (enabled) {
                    "Save for 48 Hours diaktifkan"
                } else {
                    "Save for 48 Hours dinonaktifkan"
                },
            )
        }
    }

    fun clearTempCache() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val dir = StatusTempScheduler.tempDir(getApplication())
                dir.listFiles()?.forEach { file -> runCatching { file.delete() } }
            }
            _state.update { it.copy(message = "Cache sementara berhasil dihapus") }
            refresh()
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null, errorMessage = null) }
    }
}
