import 'dart:convert';

import 'package:shared_preferences/shared_preferences.dart';

import '../models/fb_media.dart';

class HistoryStorageService {
  static const String _storageKey = 'fb_saver_download_history_v1';

  Future<List<DownloadHistoryItem>> loadHistory() async {
    final prefs = await SharedPreferences.getInstance();
    final raw = prefs.getString(_storageKey);
    if (raw == null || raw.isEmpty) return [];

    try {
      final decoded = jsonDecode(raw) as List<dynamic>;
      return decoded
          .whereType<Map<String, dynamic>>()
          .map(DownloadHistoryItem.fromJson)
          .toList()
        ..sort((a, b) => b.downloadedAt.compareTo(a.downloadedAt));
    } catch (_) {
      return [];
    }
  }

  Future<void> saveHistory(List<DownloadHistoryItem> items) async {
    final prefs = await SharedPreferences.getInstance();
    final encoded = jsonEncode(items.map((e) => e.toJson()).toList());
    await prefs.setString(_storageKey, encoded);
  }
}
