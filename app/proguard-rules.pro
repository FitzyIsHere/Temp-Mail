# TempMail R8 / ProGuard rules

# Kotlin / Moshi / Retrofit / OkHttp
-keepattributes Signature, InnerClasses, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations

-keepclassmembers class * {
    @com.squareup.moshi.Json *;
    @com.squareup.moshi.FromJson *;
    @com.squareup.moshi.ToJson *;
}
-keep @com.squareup.moshi.JsonClass class * { *; }
-keep class com.example.data.remote.mailtm.** { *; }

-dontwarn retrofit2.**
-keepattributes Exceptions
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}

-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Room entities and DAOs
-keep class * extends androidx.room.RoomDatabase
-keep class com.example.data.local.db.** { *; }

# JSoup HTML parser
-keep public class org.jsoup.** { public *; }
-dontwarn org.jsoup.**
