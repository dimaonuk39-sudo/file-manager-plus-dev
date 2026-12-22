# Keep Shizuku
-keep class rikka.shizuku.** { *; }
# Keep jcifs-ng
-keep class jcifs.** { *; }
-dontwarn jcifs.**
# Keep jsch
-keep class com.jcraft.jsch.** { *; }
-dontwarn com.jcraft.jsch.**
# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
