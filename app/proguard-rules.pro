# The WebView calls these methods by name from JavaScript.
-keepclassmembers class com.kienhoang.linguatap.web.LookupBridge {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.kienhoang.linguatap.web.LookupBridge { *; }

# OkHttp / Kotlin metadata warnings are handled by the default rules.
-dontwarn okhttp3.**
-dontwarn okio.**
