# ProGuard / R8 rules for hAudio

# Keep JNI entry points and native classes
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}
-keep class com.haudio.core.audioengine.NativeAudioEngine { *; }
-keep class com.haudio.core.tags.NativeTagBridge { *; }

# Hilt / Dagger
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }
-keep class * extends dagger.hilt.android.internal.managers.ViewComponentManager$FragmentContextWrapper { *; }
-dontwarn dagger.hilt.**

# Room
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-dontwarn androidx.room.paging.**

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.haudio.core.model.**$$serializer { *; }
-keepclassmembers class com.haudio.core.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.haudio.core.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# AndroidX Media3
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# Optional desktop/JVM references in SMBJ, Sardine, Ktor, BouncyCastle, and Netty
-dontwarn org.ietf.jgss.**
-dontwarn javax.naming.**
-dontwarn javax.security.sasl.**
-dontwarn javax.xml.stream.**
-dontwarn java.lang.management.**
-dontwarn java.beans.**
-dontwarn org.slf4j.**
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn sun.misc.Unsafe
