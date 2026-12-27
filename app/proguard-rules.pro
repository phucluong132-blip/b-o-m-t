# Preserve line number information for readable crash stack traces
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Keep BuildConfig fields
-keep class com.example.BuildConfig { *; }

# Keep Parcelables
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}

# Kotlin Coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}
-dontwarn kotlinx.coroutines.debug.**

# WireGuard native/JNI bindings
-keep class com.wireguard.** { *; }
-dontwarn com.wireguard.**

# OkHttp / Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# App Android entry points
-keep class com.example.vpn.VeloQuickSettingsTileService { *; }
-keep class com.example.vpn.AegisVpnService { *; }
-keep class com.example.system.UpdateReleaseInfo { *; }
