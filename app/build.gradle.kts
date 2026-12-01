plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

// Some newer libraries (Room 2.7.0 / Navigation 2.8.x) pull kotlin-stdlib
// 2.2.10, whose metadata the Kotlin 2.0.21 compiler cannot read. Force the
// stdlib to 2.0.21 so the compiler can read it. (Do NOT force stdlib-jdk7 /
// stdlib-jdk8 — those artifacts stop at 1.9.24 in the mirror; in Kotlin 2.0
// they were merged into the main stdlib.)
configurations.all {
    resolutionStrategy {
        force("org.jetbrains.kotlin:kotlin-stdlib:2.0.21")
        force("org.jetbrains.kotlin:kotlin-stdlib-common:2.0.21")
    }
}

android {
    namespace = "com.xanyme.app"
    compileSdk = 36
    buildToolsVersion = "36.1.0"

    defaultConfig {
        applicationId = "com.xanyme.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 6
        versionName = "1.1.4"
        // Universal APK for the owner's two devices: the Jio box runs the
        // 32-bit (armeabi-v7a) code; the phone runs arm64-v8a. A 32-bit-only
        // APK is refused by 64-bit-only Android 16 ROMs. x86/x86_64 stay
        // excluded — no device he uses runs them.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            // okhttp-dnsoverhttps 5.4.0 and jspecify 1.0.0 both ship
            // this multi-release OSGi manifest; it is metadata no
            // Android runtime reads, so one copy is excluded.
            excludes += "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
        }
    }

    // Leanback (Android TV) support
    lint {
        abortOnError = false
    }

    testOptions {
        unitTests {
            // Robolectric needs the app's merged resources.
            isIncludeAndroidResources = true
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.room:room-runtime:2.7.0")
    implementation("androidx.room:room-ktx:2.7.0")
    ksp("androidx.room:room-compiler:2.7.0")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    // OkHttp aligned to the version Aniyomi and the anime extensions-lib
    // pin (both: 5.4.0). Extensions are compiled against it and call its
    // Duration-based APIs (CacheControl.Builder.maxAge(Duration),
    // OkHttpClient.Builder.readTimeout(Duration), ...), which do not
    // exist in 4.12 — AniDB's install died on exactly that. OkHttp
    // 5.4.0's POM pairs Okio 3.17.0, which Gradle resolves transitively.
    implementation("com.squareup.okhttp3:okhttp:5.4.0")
    // DNS-over-HTTPS (1.1.4): the resolver wired into every OkHttp
    // client the app and its extensions use, so domain lookups bypass
    // an ISP resolver that sinkholes source domains. Same artifact
    // and version family Aniyomi ships.
    implementation("com.squareup.okhttp3:okhttp-dnsoverhttps:5.4.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    // Jsoup — HTML parsing used by the extension runtime (keiyoushi utils).
    // Same library Aniyomi's extensions use.
    implementation("org.jsoup:jsoup:1.18.3")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    // Media3 / ExoPlayer — playback for the extension sources' streams
    // (HLS / MP4). LibVLC was removed on the owner's call (2026-11-30):
    // its bundled codecs were ~85% of the APK and the sources' standard
    // web streams do not need them.
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")
    // Playback streams ride the same OkHttp client as everything
    // else (1.1.4) — including its DNS-over-HTTPS resolver — instead
    // of a separate HTTP stack on the system resolver.
    implementation("androidx.media3:media3-datasource-okhttp:1.5.1")
    // Extension-host completeness: real extensions link against these
    // at runtime. androidx.preference backs ConfigurableAnimeSource's
    // settings contract; the other two are runtime-only — extension
    // code references them, host code never calls them directly.
    implementation("androidx.preference:preference:1.2.1")
    // kotlinx-serialization-protobuf is an implementation dep (not
    // runtimeOnly): host code registers ProtoBuf in the Injekt module
    // at compile time (see di/XanymeAppModule.kt).
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-protobuf:1.7.3")
    // Injekt runtime — the DI registry extensions resolve Json,
    // ProtoBuf, Context and SharedPreferences through at first parse.
    // injekt-core + injekt-api 1.16.1 are on Maven Central and contain
    // every class the extensions link against (InjektKt.getInjekt(),
    // InjektScope, InjektFactory, FullTypeReference, TypeReference —
    // dex-verified). com.github.mihonapp:injekt (JitPack) is the Mihon
    // patch: patchInjekt() swaps the global scope's registrar for a
    // thread-safe one.
    implementation("uy.kohesive.injekt:injekt-core:1.16.1")
    implementation("uy.kohesive.injekt:injekt-api:1.16.1")
    implementation("com.github.mihonapp:injekt:91edab2317")
    // Host-API completeness (1.1.1): libraries upstream Aniyomi ships
    // that extensions link against at runtime but do not bundle.
    // NanoHTTPD — the real embedded HTTP server (fi.iki.elonen); one
    // sampled extension calls its serve/start/newFixedLengthResponse
    // surface without bundling it.
    implementation("org.nanohttpd:nanohttpd:2.3.1")
    // QuickJS — the real app.cash.quickjs JNI engine; one sampled
    // extension calls QuickJs.create/evaluate/set without bundling it.
    // The 0.9.2 AAR ships jni/armeabi-v7a/libquickjs.so, so the 32-bit
    // box is covered (verified by inspecting the AAR from Maven Central).
    implementation("app.cash.quickjs:quickjs-android:0.9.2")
    // RxJava 1 — backs the deprecated Call.asObservable /
    // asObservableSuccess bridges in eu.kanade.tachiyomi.network
    // (upstream OkHttpExtensions), kept for older extensions.
    implementation("io.reactivex:rxjava:1.3.8")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    // Hero rendering proof (1.1.4): Robolectric + Compose ui-test
    // render the TV Home composition off-device and sample real
    // pixels, so "the art reaches the bottom edge" is measured, not
    // claimed. Test-only — none of this ships in the APK.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
}
