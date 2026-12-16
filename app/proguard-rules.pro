-keep class org.jsoup.** { *; }

-keep class * extends androidx.glance.appwidget.GlanceAppWidget { *; }
-keep class * extends androidx.glance.appwidget.GlanceAppWidgetReceiver { *; }

-keep class * extends androidx.work.Worker { *; }
-keep class * extends androidx.work.CoroutineWorker { *; }
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

-keepclassmembers class br.to.seduc.sgediariowidget.** {
    public static ** ler(org.json.JSONObject);
}

-keepclassmembers class androidx.compose.** { *; }

-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keep class kotlin.coroutines.Continuation

# Ponte JS do WebView (lançamento assistido de conteúdo e chamada no SGE)
-keepattributes JavascriptInterface
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class br.to.seduc.sgediariowidget.SgeBridge { *; }

# Jsoup 1.17+ referencia anotações JSpecify só em tempo de compilação
-dontwarn org.jspecify.annotations.**
