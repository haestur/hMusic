# ProGuard / R8 rules for hAudio

# Keep JNI entry points, callbacks, and native bridges
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}
-keep class com.haudio.core.audioengine.NativeAudioEngine { *; }
-keep class com.haudio.core.audioengine.ProbedStreamMetadata { *; }
-keep class com.haudio.core.audioengine.DecodedAnalysisChunk { *; }
-keep class com.haudio.core.tags.NativeTagBridge { *; }
-keep class com.haudio.core.tags.AudioTagMetadata { *; }

# Keep Android Auto ContentProvider, MediaLibraryService, Widget, and QS Tile entry points
-keep class com.haudio.playback.HAudioPlaybackService { *; }
-keep class com.haudio.playback.AlbumArtContentProvider { *; }
-keep class com.haudio.widget.HAudioWidgetReceiver { *; }
-keep class com.haudio.widget.HAudioWidget { *; }
-keep class com.haudio.widget.Widget*Action { *; }
-keep class com.haudio.tile.HAudioTileService { *; }

# Hilt / Dagger
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }
-keep class * extends dagger.hilt.android.internal.managers.ViewComponentManager$FragmentContextWrapper { *; }
-dontwarn dagger.hilt.**

# Room Database
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-dontwarn androidx.room.paging.**

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses, Signature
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

# Haze (Liquid Glass backdrop blur)
-keep class dev.chrisbanes.haze.** { *; }
-dontwarn dev.chrisbanes.haze.**

# Jetpack Glance
-keep class androidx.glance.** { *; }
-dontwarn androidx.glance.**

# SMBJ, MBassador, Sardine-Android, SimpleXML, Ktor, OkHttp, Conscrypt, BouncyCastle
-keep class com.hierynomus.** { *; }
-keep class net.engio.mbassy.** { *; }
-keepclassmembers class * {
    @net.engio.mbassy.listener.Handler *;
}
-keep class com.thegrizzlylabs.** { *; }
-keep class org.simpleframework.xml.** { *; }
-dontwarn com.hierynomus.**
-dontwarn net.engio.mbassy.**
-dontwarn com.thegrizzlylabs.**
-dontwarn org.simpleframework.xml.**
-dontwarn javax.el.**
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
-dontwarn org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement
-dontwarn sun.misc.Unsafe
