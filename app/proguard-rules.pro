# Shizuku API: keep its classes so release (R8) builds do not strip or rename them.
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
-dontwarn rikka.shizuku.**
-dontwarn moe.shizuku.**

# Keep the crash reporter's uncaught-exception hook and the safe-mode screen.
-keep class com.jarvis.assistant.JarvisApplication { *; }
-keep class com.jarvis.assistant.diagnostics.** { *; }
