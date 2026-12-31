package com.app.statussaver.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.app.statussaver.ui.viewmodel.FbViewModel
import com.app.statussaver.ui.viewmodel.StatusViewModel

@Composable
fun MainScreen(
    sharedUrl: String?,
    onSharedUrlConsumed: () -> Unit,
) {
    val fbViewModel: FbViewModel = viewModel()
    val statusViewModel: StatusViewModel = viewModel()

    var selectedIndex by rememberSaveable { mutableIntStateOf(0) }
    var previewItem by remember { mutableStateOf<PreviewItem?>(null) }

    val currentPreview = previewItem
    if (currentPreview != null) {
        PreviewScreen(
            item = currentPreview,
            onBack = { previewItem = null },
        )
        return
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedIndex == 0,
                    onClick = { selectedIndex = 0 },
                    icon = { Icon(Icons.Default.Home, contentDescription = null) },
                    label = { Text("FB Saver") },
                )
                NavigationBarItem(
                    selected = selectedIndex == 1,
                    onClick = { selectedIndex = 1 },
                    icon = { Icon(Icons.Default.Star, contentDescription = null) },
                    label = { Text("Status WA") },
                )
                NavigationBarItem(
                    selected = selectedIndex == 2,
                    onClick = { selectedIndex = 2 },
                    icon = { Icon(Icons.Default.DateRange, contentDescription = null) },
                    label = { Text("Riwayat") },
                )
                NavigationBarItem(
                    selected = selectedIndex == 3,
                    onClick = { selectedIndex = 3 },
                    icon = { Icon(Icons.Default.Person, contentDescription = null) },
                    label = { Text("Profil") },
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when (selectedIndex) {
                0 -> FbSaverScreen(
                    viewModel = fbViewModel,
                    sharedUrl = sharedUrl,
                    onSharedUrlConsumed = onSharedUrlConsumed,
                )
                1 -> WaStatusScreen(
                    viewModel = statusViewModel,
                    onPreview = { previewItem = it },
                )
                2 -> HistoryScreen(
                    viewModel = fbViewModel,
                    onPreview = { previewItem = it },
                )
                else -> ProfileScreen(
                    viewModel = statusViewModel,
                )
            }
        }
    }
}
