# Aturan ProGuard/R8 tambahan untuk aplikasi FB Saver + Status Saver.

# Simpan model yang dipakai refleksi ringan / JSON manual
-keep class com.app.statussaver.data.model.** { *; }

# Media3 / ExoPlayer
-dontwarn androidx.media3.**

# Room / WorkManager (WorkDatabase_Impl dibuat via refleksi)
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class androidx.work.impl.WorkDatabase_Impl { <init>(); }
-keepclassmembers class androidx.work.impl.WorkDatabase_Impl {
    <init>();
    <fields>;
    <methods>;
}
-keep class * extends androidx.work.ListenableWorker { *; }
-keep class * extends androidx.work.Worker { <init>(...); }
-keep class * extends androidx.work.CoroutineWorker { <init>(...); }
-dontwarn androidx.room.paging.**

# AndroidX Startup (Initializer dipanggil via refleksi oleh App Startup)
-keep class * implements androidx.startup.Initializer { *; }
-keep class androidx.startup.** { *; }
-keep class androidx.work.WorkManagerInitializer { *; }
-keep class androidx.work.impl.WorkManagerInitializer { *; }
-keep class androidx.work.impl.background.systemjob.SystemJobService { *; }
-keep class androidx.work.impl.foreground.SystemForegroundService { *; }
-keep class androidx.work.impl.constraints.trackers.** { *; }
