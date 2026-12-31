package com.app.statussaver.ui.screens

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.statussaver.data.model.StatusItem
import com.app.statussaver.data.model.StatusTab
import com.app.statussaver.data.model.WhatsAppSource
import com.app.statussaver.ui.components.PermissionCard
import com.app.statussaver.ui.components.StatusGridItem
import com.app.statussaver.ui.viewmodel.StatusViewModel
import com.app.statussaver.utils.PermissionHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WaStatusScreen(
    viewModel: StatusViewModel,
    onPreview: (PreviewItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var sourceToPick by remember { mutableStateOf(state.source) }
    val folderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = result.data?.data
            if (uri != null) {
                viewModel.onFolderPicked(sourceToPick, uri)
            }
        }
    }
    val launchPicker: (WhatsAppSource) -> Unit = { source ->
        sourceToPick = source
        runCatching {
            folderLauncher.launch(PermissionHelper.buildOpenTreeIntent(source))
        }.onFailure {
            Toast.makeText(context, "Tidak dapat membuka pemilih folder", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(state.message) {
        val message = state.message
        if (!message.isNullOrBlank()) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            viewModel.consumeMessage()
        }
    }
    LaunchedEffect(state.errorMessage) {
        val error = state.errorMessage
        if (!error.isNullOrBlank()) {
            Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
            viewModel.consumeMessage()
        }
    }

    val items = state.itemsForTab()

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = 12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Status WA",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { launchPicker(state.source) }) {
                Text("Pilih Folder")
            }
            TextButton(onClick = { viewModel.refresh() }) {
                androidx.compose.material3.Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Muat Ulang",
                )
            }
        }

        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WhatsAppSource.entries.forEach { source ->
                FilterChip(
                    selected = state.source == source,
                    onClick = { viewModel.selectSource(source) },
                    label = { Text(source.label) },
                )
            }
        }
        Spacer(Modifier.height(8.dp))

        TabRow(selectedTabIndex = state.tab.ordinal) {
            StatusTab.entries.forEach { tab ->
                val count = when (tab) {
                    StatusTab.PHOTO -> state.statuses.count { !it.isVideo }
                    StatusTab.VIDEO -> state.statuses.count { it.isVideo }
                    StatusTab.SAVED -> state.savedItems.size
                }
                Tab(
                    selected = state.tab == tab,
                    onClick = { viewModel.selectTab(tab) },
                    text = { Text("${tab.label} ($count)") },
                )
            }
        }

        if (state.isSaving) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(
                    text = "Menyimpan ${state.saveDone}/${state.saveTotal}...",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = {
                        if (state.saveTotal > 0) state.saveDone.toFloat() / state.saveTotal else 0f
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        if (state.isSelectionMode && state.tab != StatusTab.SAVED) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${state.selectedUris.size} dipilih",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = viewModel::selectAllVisible) {
                        Text("Pilih Semua")
                    }
                    TextButton(onClick = viewModel::clearSelection) {
                        Text("Batal")
                    }
                    Spacer(Modifier.width(4.dp))
                    Button(
                        onClick = viewModel::saveSelected,
                        enabled = !state.isSaving,
                    ) {
                        Text("Simpan")
                    }
                }
            }
        }

        val currentUri = state.currentUri
        if (state.tab != StatusTab.SAVED && currentUri == null && state.statuses.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
            ) {
                PermissionCard(
                    source = state.source,
                    onPickFolder = { launchPicker(state.source) },
                )
            }
        } else {
            when {
                state.isLoading && items.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }

                items.isEmpty() -> {
                    EmptyStatusState(
                        tab = state.tab,
                        onRefresh = {
                            if (state.tab == StatusTab.SAVED) viewModel.refreshSaved() else viewModel.refresh()
                        },
                        onPickFolder = { launchPicker(state.source) },
                    )
                }

                else -> {
                    PullToRefreshBox(
                        isRefreshing = state.isLoading,
                        onRefresh = {
                            if (state.tab == StatusTab.SAVED) viewModel.refreshSaved() else viewModel.refresh()
                        },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            items(
                                items = items,
                                key = { "${it.uri}_${it.name}" },
                            ) { item ->
                                val selectionEnabled = state.tab != StatusTab.SAVED
                                StatusGridItem(
                                    item = item,
                                    selected = item.uri.toString() in state.selectedUris,
                                    selectionEnabled = selectionEnabled,
                                    isSelectionMode = state.isSelectionMode,
                                    onClick = {
                                        if (selectionEnabled && state.isSelectionMode) {
                                            viewModel.toggleSelection(item)
                                        } else {
                                            onPreview(
                                                PreviewItem(
                                                    uri = item.uri,
                                                    isVideo = item.isVideo,
                                                    title = item.name,
                                                    mimeType = item.mimeType,
                                                    canSave = selectionEnabled,
                                                    onSave = if (selectionEnabled) {
                                                        { viewModel.saveSingle(item) }
                                                    } else {
                                                        null
                                                    },
                                                ),
                                            )
                                        }
                                    },
                                    onLongClick = { viewModel.toggleSelection(item) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyStatusState(
    tab: StatusTab,
    onRefresh: () -> Unit,
    onPickFolder: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = when (tab) {
                    StatusTab.PHOTO -> "Belum ada status foto"
                    StatusTab.VIDEO -> "Belum ada status video"
                    StatusTab.SAVED -> "Belum ada status tersimpan"
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = when (tab) {
                    StatusTab.PHOTO, StatusTab.VIDEO ->
                        "Pastikan Anda sudah memilih folder .Statuses dan sudah membuka status di WhatsApp."
                    StatusTab.SAVED ->
                        "Status yang Anda simpan dari WhatsApp akan muncul di sini."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onRefresh) {
                    Text("Muat Ulang")
                }
                if (tab != StatusTab.SAVED) {
                    Button(onClick = onPickFolder) {
                        Text("Pilih Folder")
                    }
                }
            }
        }
    }
}
