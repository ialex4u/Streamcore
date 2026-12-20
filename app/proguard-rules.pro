# StreamCore release rules: shrink, rename, and flatten classes aggressively.

-allowaccessmodification
-repackageclasses ''
-optimizationpasses 5

# Keep annotations, inner-class data, and generic signatures needed by
# kotlinx.serialization, Room, and the WebView bridge.
-keepattributes *Annotation*, InnerClasses, Signature, Exceptions, EnclosingMethod, RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations, AnnotationDefault, JavascriptInterface

# Remove debug and verbose log calls from release builds.
-assumenosideeffects class android.util.Log {
    public static int d(...);
    public static int v(...);
}

# kotlinx.serialization generated serializers and companions.
-keep,includedescriptorclasses class com.streamcore.app.**$$serializer { *; }
-keepclassmembers class com.streamcore.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.streamcore.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Room entities, DAOs, converters, and generated database implementation.
-keep class com.streamcore.app.data.** { *; }
-keep @androidx.room.Entity class * { *; }
-keep class * extends androidx.room.RoomDatabase { *; }
-keepclassmembers class * extends androidx.room.RoomDatabase {
    <init>();
}

# JavaScript bridge methods called from add-on WebViews.
-keepclassmembers class com.streamcore.app.engine.AddonRuntime$Bridge {
    @android.webkit.JavascriptInterface <methods>;
}

# OkHttp, Okio, and the DNS-over-HTTPS module.
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**
-keep class okhttp3.dnsoverhttps.DnsOverHttps { *; }
-keep class okhttp3.dnsoverhttps.DnsOverHttps$Builder { *; }

# Jsoup and Media3 use optional platform classes.
-dontwarn org.jsoup.**
-dontwarn androidx.media3.**
-dontwarn kotlinx.coroutines.**
