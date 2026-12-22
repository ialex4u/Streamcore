# ProGuard / R8 Rules for StreamCore

# Preserve line numbers and source files for clean crash logs
-keepattributes SourceFile,LineNumberTable
-keepattributes Signature,InnerClasses,EnclosingMethod
-keepattributes RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,AnnotationDefault

# 1. Moshi & Data Models
-keep class com.streamcore.app.data.model.** { *; }
-keep class com.squareup.moshi.** { *; }
-keepclassmembers class * {
    @com.squareup.moshi.Json *;
    @com.squareup.moshi.JsonClass *;
}
-keep class * extends com.squareup.moshi.JsonAdapter { *; }
-keep class com.streamcore.app.data.model.*JsonAdapter { *; }

# 2. Room Database & Local Cache
-keep class com.streamcore.app.data.local.** { *; }
-keep class * extends androidx.room.RoomDatabase { *; }

# 3. Google Cast Framework
-keep class com.streamcore.app.cast.** { *; }
-keep class * extends com.google.android.gms.cast.framework.OptionsProvider { *; }
-keep class com.google.android.gms.cast.framework.** { *; }

# 4. Local Proxy Server (LocalMovieBoxServer)
-keep class com.streamcore.app.data.network.LocalMovieBoxServer** { *; }
-keep class fi.iki.elonen.** { *; }

# 5. Retrofit & OkHttp
-dontwarn okhttp3.**
-dontwarn retrofit2.**
-keep class retrofit2.** { *; }
-keepclasseswithmembers class * {
    @retrofit2.http.* <methods>;
}

# 6. Coil & Coil SVG
-keep class coil.** { *; }
-keep class com.caverock.androidsvg.** { *; }

# 7. Media3 / ExoPlayer
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# 8. Kotlin & Coroutines
-dontwarn kotlin.reflect.**

# 9. Anti-Decompilation & Maximum Obfuscation
-repackageclasses ''
-allowaccessmodification
-overloadaggressively
-renamesourcefileattribute SourceFile

# Protect SecurityGuard from being stripped
-keep class com.streamcore.app.util.SecurityGuard { *; }

# 12. Supabase Auth (supabase-kt) & Ktor client
-keep class io.github.jan.supabase.** { *; }
-keep class io.ktor.** { *; }
-dontwarn io.ktor.**
-dontwarn io.github.jan.supabase.**
-dontwarn org.slf4j.**
-keep class kotlinx.serialization.** { *; }
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class io.github.jan.supabase.**$$serializer { *; }
-keepclassmembers class io.github.jan.supabase.** {
    *** Companion;
}
-keepclasseswithmembers class io.github.jan.supabase.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepattributes *Annotation*, InnerClasses, Signature, Exceptions
