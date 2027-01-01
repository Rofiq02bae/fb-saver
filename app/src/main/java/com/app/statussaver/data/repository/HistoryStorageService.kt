package com.app.statussaver.data.repository

import android.content.Context
import com.app.statussaver.data.model.DownloadHistoryItem
import org.json.JSONArray

/**
 * Riwayat download bersama, memakai SharedPreferences & key yang sama dengan FbRepository
 * supaya riwayat FB Saver dan platform baru menyatu.
 */
class HistoryStorageService(context: Context) {
    private val prefs = context.getSharedPreferences("fb_saver_prefs", Context.MODE_PRIVATE)

    fun loadHistory(): List<DownloadHistoryItem> {
        val raw = prefs.getString(HISTORY_KEY, null)
        if (raw.isNullOrEmpty()) return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    add(DownloadHistoryItem.fromJson(obj))
                }
            }.sortedByDescending { it.downloadedAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveHistory(items: List<DownloadHistoryItem>) {
        val array = JSONArray()
        items.forEach { array.put(it.toJson()) }
        prefs.edit().putString(HISTORY_KEY, array.toString()).apply()
    }

    companion object {
        private const val HISTORY_KEY = "fb_saver_download_history_v1"
    }
}
