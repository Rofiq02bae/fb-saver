import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../models/fb_media.dart';
import '../services/history_storage_service.dart';

final historyStorageServiceProvider = Provider<HistoryStorageService>((ref) {
  return HistoryStorageService();
});

final historyProvider =
    AsyncNotifierProvider<HistoryNotifier, List<DownloadHistoryItem>>(
  HistoryNotifier.new,
);

class HistoryNotifier extends AsyncNotifier<List<DownloadHistoryItem>> {
  @override
  Future<List<DownloadHistoryItem>> build() async {
    return ref.read(historyStorageServiceProvider).loadHistory();
  }

  Future<void> addItems(List<DownloadHistoryItem> newItems) async {
    final current = state.value ?? await build();
    final updated = [...newItems, ...current];
    state = AsyncData(updated);
    await ref.read(historyStorageServiceProvider).saveHistory(updated);
  }

  Future<void> removeItem(String id) async {
    final current = state.value ?? [];
    final updated = current.where((item) => item.id != id).toList();
    state = AsyncData(updated);
    await ref.read(historyStorageServiceProvider).saveHistory(updated);
  }

  Future<void> clearAll() async {
    state = const AsyncData([]);
    await ref.read(historyStorageServiceProvider).saveHistory([]);
  }
}
