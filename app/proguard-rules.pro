# Project-specific R8 / ProGuard rules.
# The defaults from `proguard-android-optimize.txt` plus the consumer rules bundled
# with AndroidX, Compose, DataStore and Kotlin Coroutines already cover most cases.
# The rules below only add safety nets that are cheap and avoid common runtime breaks.

# Keep line numbers so release crash reports stay readable while names are obfuscated.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Keep the standard enum reflection helpers (values()/valueOf(String)).
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Annotations referenced only at compile time by some Kotlin/AndroidX artifacts.
-dontwarn org.jetbrains.annotations.**

# DataStore Preferences is used for all local persistence (economy, progress, settings).
# Keep its serializers reachable so shrinking never strips persistence code.
-keep class androidx.datastore.preferences.** { *; }
-keep class androidx.datastore.core.** { *; }
-dontwarn androidx.datastore.**
