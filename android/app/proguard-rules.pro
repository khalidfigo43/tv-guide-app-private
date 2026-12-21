# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses, Signature, Exceptions
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.tvguide.app.**$$serializer { *; }
-keepclassmembers class com.tvguide.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.tvguide.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
# App data models are decoded from JSON at runtime
-keep class com.tvguide.app.data.models.** { *; }
-keep class com.tvguide.app.util.AppUpdateInfo { *; }

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
