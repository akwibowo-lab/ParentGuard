# ParentGuard Proguard & R8 Rules

# Preserve line numbers and source file names for production crash stack traces
-keepattributes SourceFile,LineNumberTable
-keepattributes *Annotation*

# Android Architecture Components & WorkManager Workers
-keep class id.parentguard.*Worker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Device Administration & Broadcast Receivers
-keep class id.parentguard.AdminReceiver { *; }
-keep class id.parentguard.BootReceiver { *; }
-keep class id.parentguard.BatteryReceiver { *; }

# Foreground & Background Services
-keep class id.parentguard.CommandService { *; }
-keep class id.parentguard.LocationService { *; }

# UI Activities & Component Entry Points
-keep class id.parentguard.MainActivity { *; }
-keep class id.parentguard.DashboardActivity { *; }

# AndroidX Security Crypto & Google Tink
-keep class androidx.security.crypto.** { *; }
-dontwarn com.google.crypto.tink.**

# Networking & OkHttp / Okio
-dontwarn okhttp3.**
-dontwarn okio.**
