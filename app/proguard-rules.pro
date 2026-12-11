# Xanyme R8 rules (minification enabled 2026-12-11, owner's ruling:
# "minify fine if app works super good").
#
# The load-bearing constraint: user-installed extension APKs are
# compiled against this app's HOST API and link against it at
# runtime by exact class/member name. Anything an extension can
# reference must keep its name and members, or every installed
# source breaks. That is the whole eu.kanade.tachiyomi.* and
# keiyoushi.* surface, the Injekt registry extensions resolve
# through, and the libraries the extensions-lib host contract
# says the host provides (OkHttp, Jsoup, kotlinx-serialization,
# coroutines, RxJava 1, NanoHTTPD, QuickJS).

# Extension host API — never rename, never shrink away.
-keep class eu.kanade.tachiyomi.** { *; }
-keep class keiyoushi.** { *; }
-keep class uy.kohesive.injekt.** { *; }
-keep class com.xanyme.app.di.InjektBridge { *; }

# Host-contract libraries extensions link against directly.
-keep class okhttp3.** { *; }
-keep class okio.** { *; }
-keep class org.jsoup.** { *; }
-keep class kotlinx.serialization.** { *; }
-keep class kotlinx.coroutines.** { *; }
-keep class rx.** { *; }
-keep class fi.iki.elonen.** { *; }
-keep class app.cash.quickjs.** { *; }

# Gson-reflected models (repo index parsing).
-keep class com.xanyme.app.data.RepoExtension { *; }
-keep class com.xanyme.app.data.RepoSource { *; }
-keepattributes Signature
-keepattributes *Annotation*
-keepattributes EnclosingMethod
-keepattributes InnerClasses
-keepattributes Exceptions

# kotlinx-serialization generated serializers.
-keepclassmembers class ** {
    *** Companion;
}
-keepclasseswithmembers class ** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class **$$serializer { *; }

# Room (generated implementations are looked up reflectively).
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }

# Media3 / ExoPlayer renderers and extractors are instantiated
# reflectively by the factory.
-keep class androidx.media3.** { *; }
-keep class org.jellyfin.media3.** { *; }

# Coil, Retrofit, Gson keep their own consumer rules; the
# annotation/signature attributes above cover the rest.
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
