# R8 / ProGuard ultra-aggressive shrinking rules for TelegramLite (API 24+)
-optimizationpasses 5
-allowaccessmodification
-repackageclasses 'tl'
-dontpreverify

# Keep TDLib JNI bridge (C++ libtdjni.so reflects into org.drinkless.tdlib.*)
-keep class org.drinkless.tdlib.Client { *; }
-keep class org.drinkless.tdlib.Client$* { *; }
-keep class org.drinkless.tdlib.TdApi { *; }
-keep class org.drinkless.tdlib.TdApi$* { *; }
-dontwarn org.drinkless.tdlib.**

# Keep Android Activities & Application entry points
-keep public class * extends android.app.Activity
-keep public class * extends android.app.Application

# Strip verbose debug/trace logging from release bytecode
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
