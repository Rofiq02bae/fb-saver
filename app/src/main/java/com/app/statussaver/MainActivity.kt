package com.app.statussaver

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.app.statussaver.ui.screens.MainScreen
import com.app.statussaver.ui.theme.StatusSaverTheme
import com.app.statussaver.utils.FbUrlUtils
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private val incomingSharedUrl = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleShareIntent(intent)
        setContent {
            StatusSaverTheme {
                val sharedUrl by incomingSharedUrl.collectAsState()
                MainScreen(
                    sharedUrl = sharedUrl,
                    onSharedUrlConsumed = { incomingSharedUrl.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
            if (FbUrlUtils.extractUrlFromText(text).isNotBlank()) {
                incomingSharedUrl.value = text
            }
        }
    }
}
