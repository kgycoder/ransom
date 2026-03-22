# XWare ProGuard 규칙

# JavascriptInterface 메서드는 난독화 제외 (JS에서 직접 호출)
-keepclassmembers class com.xware.app.XWareBridge {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.xware.app.XWareBridge { *; }

# Kotlin 코루틴
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}

# AndroidX WebKit
-keep class androidx.webkit.** { *; }
-dontwarn androidx.webkit.**

# JSON 파싱 (org.json은 Android 내장)
-keep class org.json.** { *; }
