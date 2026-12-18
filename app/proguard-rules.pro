# Gson: preserve generic signatures, annotations, and JSON-serialized model classes
-keepattributes Signature
-keepattributes *Annotation*
-keepclassmembers,allowobfuscation class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken

-keep class com.samyak.iptvminepro.model.** { *; }
-keep class com.samyak.iptvminepro.provider.FavouriteItem { *; }
-keep class com.samyak.iptvminepro.download.DownloadTask { *; }
-keep class com.samyak.iptvminepro.download.DownloadStatus { *; }
-keep class com.samyak.player.WatchHistoryEntry { *; }
-keep class com.samyak.television.model.** { *; }

# Preserve WebView @JavascriptInterface methods for Vega provider bridges and WAF helper
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Shizuku AIDL / binder IPC
-keep class moe.shizuku.** { *; }
-keep class rikka.shizuku.** { *; }

# NewPipeExtractor / Rhino / OkHttp / optional runtime checks
-dontwarn org.mozilla.javascript.**
-dontwarn javax.naming.**
-dontwarn java.awt.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
