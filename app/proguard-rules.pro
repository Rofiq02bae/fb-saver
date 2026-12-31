# Aturan ProGuard/R8 tambahan untuk aplikasi FB Saver + Status Saver.

# Simpan model yang dipakai refleksi ringan / JSON manual
-keep class com.app.statussaver.data.model.** { *; }

# Media3 / ExoPlayer
-dontwarn androidx.media3.**
