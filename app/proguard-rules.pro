# Add project specific ProGuard rules here.
# Preserve line number information for readable crash stack traces
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Keep BuildConfig fields
-keep class com.example.BuildConfig { *; }

# Keep Parcelables and Room entities/databases
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class androidx.room.RoomMasterTable { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }

# Kotlin Coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}
-dontwarn kotlinx.coroutines.debug.**

# WireGuard & OpenVPN native/JNI bindings
-keep class com.wireguard.** { *; }
-keep class com.tim.** { *; }
-keep class de.blinkt.openvpn.** { *; }
-dontwarn com.wireguard.**

# OkHttp / Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# CameraX & ML Kit Barcode Scanning
-keep class com.google.mlkit.** { *; }
-keep class androidx.camera.** { *; }
-dontwarn com.google.mlkit.**
