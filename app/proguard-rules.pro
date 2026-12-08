# PocketLLM ProGuard / R8 rules.
# Only release builds apply these. Debug builds are unminified.

# Keep JNI entry points. R8 cannot see native call sites, so these must survive.
-keepclasseswithmembernames class * {
    native <methods>;
}

# Keep the inference bridge package intact. Native code resolves these by name.
-keep class com.pocketllm.app.inference.** { *; }

# Room generates implementation classes at build time. Keep their metadata.
-keep class * extends androidx.room.RoomDatabase { *; }
-dontwarn androidx.room.paging.**

# Kotlin coroutines internals referenced reflectively.
-dontwarn kotlinx.coroutines.**

# Compose keeps its own rules via consumer files. Nothing extra needed here.
