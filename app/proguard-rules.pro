# Keep NanoHTTPD and ZXing classes intact if minification is later enabled
-keep class fi.iki.elonen.** { *; }
-keep class com.google.zxing.** { *; }
-dontwarn java.awt.**
