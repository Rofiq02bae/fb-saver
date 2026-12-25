import '../core/constants/app_strings.dart';

enum MediaType {
  photo,
  video,
  reel,
  album,
  unknown;

  String get label {
    switch (this) {
      case MediaType.photo:
        return AppStrings.typePhoto;
      case MediaType.video:
        return AppStrings.typeVideo;
      case MediaType.reel:
        return AppStrings.typeReel;
      case MediaType.album:
        return AppStrings.typeAlbum;
      case MediaType.unknown:
        return AppStrings.typePhoto;
    }
  }

  bool get isVideoLike => this == MediaType.video || this == MediaType.reel;
}

enum VideoQuality { hd, sd }

enum FbErrorType {
  invalidLink,
  unsupportedLink,
  privateOrDeleted,
  network,
  formatChanged,
  permissionDenied,
  storageSave,
  unknown,
}

class FbSaverException implements Exception {
  const FbSaverException(this.type, [this.debugDetail]);

  final FbErrorType type;
  final String? debugDetail;

  String get userMessage {
    switch (type) {
      case FbErrorType.invalidLink:
        return AppStrings.errInvalidLink;
      case FbErrorType.unsupportedLink:
        return AppStrings.errUnsupportedLink;
      case FbErrorType.privateOrDeleted:
        return AppStrings.errPrivateOrDeleted;
      case FbErrorType.network:
        return AppStrings.errNetwork;
      case FbErrorType.formatChanged:
        return AppStrings.errFormatChanged;
      case FbErrorType.permissionDenied:
        return AppStrings.permissionDenied;
      case FbErrorType.storageSave:
        return AppStrings.errStorageSave;
      case FbErrorType.unknown:
        return AppStrings.errUnknown;
    }
  }

  @override
  String toString() =>
      'FbSaverException($type${debugDetail != null ? ': $debugDetail' : ''})';
}

class FbMediaInfo {
  const FbMediaInfo({
    required this.sourceUrl,
    required this.mediaType,
    this.title,
    this.thumbnailUrl,
    this.hdVideoUrl,
    this.sdVideoUrl,
    this.photoUrls = const [],
    this.fileSizeBytes,
  });

  final String sourceUrl;
  final MediaType mediaType;
  final String? title;
  final String? thumbnailUrl;
  final String? hdVideoUrl;
  final String? sdVideoUrl;
  final List<String> photoUrls;
  final int? fileSizeBytes;

  bool get hasHd => hdVideoUrl != null && hdVideoUrl!.isNotEmpty;
  bool get hasSd => sdVideoUrl != null && sdVideoUrl!.isNotEmpty;

  String? videoUrlForQuality(VideoQuality quality) {
    if (quality == VideoQuality.hd && hasHd) return hdVideoUrl;
    if (hasSd) return sdVideoUrl;
    if (hasHd) return hdVideoUrl;
    return null;
  }

  FbMediaInfo copyWith({
    int? fileSizeBytes,
    String? title,
    String? thumbnailUrl,
  }) {
    return FbMediaInfo(
      sourceUrl: sourceUrl,
      mediaType: mediaType,
      title: title ?? this.title,
      thumbnailUrl: thumbnailUrl ?? this.thumbnailUrl,
      hdVideoUrl: hdVideoUrl,
      sdVideoUrl: sdVideoUrl,
      photoUrls: photoUrls,
      fileSizeBytes: fileSizeBytes ?? this.fileSizeBytes,
    );
  }
}

class DownloadHistoryItem {
  const DownloadHistoryItem({
    required this.id,
    required this.fileName,
    required this.filePath,
    required this.mediaType,
    required this.downloadedAt,
    this.thumbnailPath,
    this.thumbnailUrl,
    this.fileSizeBytes,
    this.sourceUrl,
  });

  final String id;
  final String fileName;
  final String filePath;
  final MediaType mediaType;
  final DateTime downloadedAt;
  final String? thumbnailPath;
  final String? thumbnailUrl;
  final int? fileSizeBytes;
  final String? sourceUrl;

  Map<String, dynamic> toJson() {
    return {
      'id': id,
      'fileName': fileName,
      'filePath': filePath,
      'mediaType': mediaType.name,
      'downloadedAt': downloadedAt.toIso8601String(),
      'thumbnailPath': thumbnailPath,
      'thumbnailUrl': thumbnailUrl,
      'fileSizeBytes': fileSizeBytes,
      'sourceUrl': sourceUrl,
    };
  }

  factory DownloadHistoryItem.fromJson(Map<String, dynamic> json) {
    final typeName = json['mediaType'] as String? ?? 'photo';
    final type = MediaType.values.firstWhere(
      (e) => e.name == typeName,
      orElse: () => MediaType.photo,
    );
    return DownloadHistoryItem(
      id: json['id'] as String? ?? '',
      fileName: json['fileName'] as String? ?? 'fb_media',
      filePath: json['filePath'] as String? ?? '',
      mediaType: type,
      downloadedAt: DateTime.tryParse(json['downloadedAt'] as String? ?? '') ??
          DateTime.now(),
      thumbnailPath: json['thumbnailPath'] as String?,
      thumbnailUrl: json['thumbnailUrl'] as String?,
      fileSizeBytes: json['fileSizeBytes'] as int?,
      sourceUrl: json['sourceUrl'] as String?,
    );
  }
}
