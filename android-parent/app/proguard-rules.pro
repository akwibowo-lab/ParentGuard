# Model DTO & serialisasi Gson
-keep class id.parentguard.admin.data.model.** { *; }
-keepattributes Signature, InnerClasses, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, RuntimeInvisibleAnnotations

# Retrofit & OkHttp
-keepattributes RuntimeVisibleParameterAnnotations, RuntimeInvisibleParameterAnnotations
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn retrofit2.**
-dontwarn org.codehaus.mojo.animal_sniffer.**

# MapLibre Android SDK
-keep class org.maplibre.android.** { *; }
-dontwarn org.maplibre.android.**

# WorkManager Workers & BroadcastReceivers
-keep class id.parentguard.admin.fcm.** { *; }
