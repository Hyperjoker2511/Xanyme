import java.util.zip.ZipFile

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

// ---- No built-in sources (1.22.45) ----
// Owner: "remove our sources we have source APK".
// Zero sources ship inside the app in EVERY build —
// proof and public alike, public-clean by
// construction, no strip mode. Our sources arrive via
// the sources pack / single-source file the viewer
// installs from Manage sources; already-extracted
// copies from older builds are preserved by migration.
// The old proof/public flags are still accepted (CI
// passes -Pxanyme.proofBuild=true) but neither mode
// includes built-ins. The verification tasks below
// are armed unconditionally: any builtin-repo asset
// or .apk.enc reaching merged assets / the APK fails
// the build.
val publicRelease: Boolean =
    listOf(
        providers.gradleProperty("xanyme.publicRelease").orNull,
        providers.gradleProperty("publicRelease").orNull,
        System.getenv("XANYME_PUBLIC_RELEASE")
    ).any { it?.trim().equals("true", ignoreCase = true) }
val proofBuild: Boolean =
    listOf(
        providers.gradleProperty("xanyme.proofBuild").orNull,
        System.getenv("XANYME_PROOF_BUILD")
    ).any { it?.trim().equals("true", ignoreCase = true) }
val releaseTasks = setOf(
    "assembleRelease", "packageRelease", "bundleRelease",
    "assemble", "build"
)
if (!publicRelease && !proofBuild &&
    gradle.startParameter.taskNames.any {
        it.substringAfterLast(':') in releaseTasks
    }
) {
    throw GradleException(
        "Refusing release build with no explicit mode: " +
            "pass -Pxanyme.publicRelease=true or " +
            "-Pxanyme.proofBuild=true (both ship zero " +
            "built-in sources since 1.22.45)."
    )
}
println(
    "Xanyme build mode: " +
        (if (publicRelease) "PUBLIC" else "PROOF") +
        " — zero built-in sources in the app " +
        "(verified by verifyNoBuiltinSourcesInApk)"
)

// kotlin-stdlib comes from the Kotlin Gradle plugin itself (2.2.21;
// the extensions-lib v17 host contract asks hosts for stdlib 2.4.0
// and 2.2.21 is the highest this AGP/KSP pairing ships — see the
// root build file). Up to 1.1.4 the stdlib was forced DOWN to
// 2.0.21 because the old compiler could not read newer libraries'
// metadata; with the 2.2.21 compiler that constraint is gone, and
// forcing 2.0.21 would strip stdlib members the extensions link
// against.

android {
    namespace = "com.xanyme.app"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.xanyme.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 169
        versionName = "1.23.38"
        // ARM only (owner's ruling 2026-12-15: "Remove x86"):
        // arm64-v8a for phones, armeabi-v7a for the Jio box.
        // x86/x86_64 removed before the 1.18.0 build.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
        // No built-ins in ANY build (1.22.45): always
        // false — RepoIndex.builtinRows() returns
        // nothing and bundled-asset installs are
        // refused, even if a stale catalogue cache or
        // an installed record from an older build
        // survives the upgrade. Preserved/pack copies
        // load from private storage, never the APK.
        buildConfigField(
            "boolean", "BUILTIN_SOURCES_INCLUDED", "false"
        )
    }

    // Zero built-in assets exist in the tree since
    // 1.22.45; the verify tasks below are armed in
    // EVERY build (proof and public) and fail the
    // build if a builtin-repo/.apk.enc file ever
    // reappears in merged assets or the APK. The
    // strip task is now only a belt-and-braces
    // delete of anything that should not exist.

    buildTypes {
        release {
            // Minification OFF (owner's ruling 2026-12-15 ~05:48
            // IST: "Remove r8 minification", after 1.18.0 crashed
            // on launch — R8 optimization merged the anonymous
            // FullTypeReference subclasses Injekt's reified
            // addSingleton creates, so registration died with
            // "TypeReference constructed without actual type
            // information"). Resource shrink depends on minify,
            // so it is off too. proguard-rules.pro stays in the
            // tree unused until/unless minification returns.
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    // Legacy .apk.enc assets no longer ship (1.22.45);
    // kept so a stray one would fail verification
    // stored as-is, never silently compressed in.
    androidResources {
        noCompress += "enc"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }


    buildFeatures {
        compose = true
        buildConfig = true
    }

    // AniList client secret (1.22.1, owner decision): injected at
    // CI build time ONLY from the ANILIST_CLIENT_SECRET Actions
    // secret the owner types himself. Never in the repo, never
    // printed. XOR-obfuscated into BuildConfig so it is not a
    // plain string in the APK (honest note: still extractable
    // by anyone who unpacks and reads the decode — same as
    // every app that bundles it). Local builds without the env
    // var get an empty secret and sign-in stops plainly.
    val anilistSecret = System.getenv("ANILIST_CLIENT_SECRET").orEmpty()
    val xorKey = "xanyme-al-58835"
    val obfuscated = anilistSecret.toByteArray(Charsets.UTF_8)
        .mapIndexed { i, b -> (b.toInt() xor xorKey[i % xorKey.length].code) }
        .joinToString(",")
    defaultConfig {
        buildConfigField("String", "ANILIST_SECRET_XOR", "\"$obfuscated\"")
        buildConfigField("String", "ANILIST_SECRET_KEY", "\"$xorKey\"")
        buildConfigField("boolean", "ANILIST_SECRET_PRESENT", if (anilistSecret.isNotEmpty()) "true" else "false")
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
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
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
    // Brotli + Zstd content-encoding interceptors — part of the
    // extensions-lib v17 host contract (Aniyomi ships both in its
    // okhttp bundle); extension network stacks link against them.
    implementation("com.squareup.okhttp3:okhttp-brotli:5.4.0")
    implementation("com.squareup.okhttp3:okhttp-zstd:5.4.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    // Jsoup — HTML parsing used by the extension runtime (keiyoushi
    // utils). Version aligned to Aniyomi's catalog / the v17 host
    // contract (1.22.2).
    implementation("org.jsoup:jsoup:1.22.2")
    // kotlinx-serialization family at the v17 host contract version
    // (1.9.0): json + json-okio + protobuf (protobuf below). The
    // -json-okio module was MISSING up to 1.1.4 — extensions do not
    // bundle any serialization module (0 of 350 catalogue APKs define
    // one) and 334 of them call OkioStreamsKt.decodeFromBufferedSource,
    // which is exactly the NoClassDefFoundError AniDB died with on
    // the owner's box in 1.1.4.
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json-okio:1.9.0")
    // Coroutines at the v17 host contract version (1.10.2), pinned
    // explicitly — up to 1.1.4 it arrived transitively at an older
    // version than the extensions are compiled against.
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    // Media3 / ExoPlayer — playback for the extension sources' streams
    // (HLS / MP4). LibVLC was removed on the owner's call (2026-11-30):
    // its bundled codecs were ~85% of the APK and the sources' standard
    // web streams do not need them.
    // Media3 is at 1.7.1 because the FFmpeg decoder below is compiled
    // against exactly that version (its POM declares media3 1.7.1) —
    // the whole stack moves together so the pairing is the one
    // Jellyfin ships in production.
    implementation("androidx.media3:media3-exoplayer:1.7.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.7.1")
    // DASH (1.1.9, missing-pieces sweep): the HLS module shipped
    // but the DASH module never did — a source serving a .mpd
    // manifest had no media source to play it with at all. Same
    // 1.7.1 pin as the rest of the stack.
    implementation("androidx.media3:media3-exoplayer-dash:1.7.1")
    // SmoothStreaming + RTSP (universal link support): .ism/.isml
    // manifests and rtsp:// live/VOD links play natively alongside
    // HLS, DASH, and progressive containers. Same 1.7.1 pin.
    implementation("androidx.media3:media3-exoplayer-smoothstreaming:1.7.1")
    implementation("androidx.media3:media3-exoplayer-rtsp:1.7.1")
    implementation("androidx.media3:media3-ui:1.7.1")
    // Playback streams ride the same OkHttp client as everything
    // else (1.1.4) — including its DNS-over-HTTPS resolver — instead
    // of a separate HTTP stack on the system resolver.
    implementation("androidx.media3:media3-datasource-okhttp:1.7.1")
    // FFmpeg AUDIO decoder (1.1.6 — the "no sound" fix). The owner's
    // box proof of 1.1.5: video plays, no sound at all. Stock Media3
    // decodes audio only through the device's platform codecs; the
    // files the sources serve (direct MP4/MKV from file hosts) very
    // often carry AC-3 / E-AC-3 / DTS / TrueHD audio, which the Jio
    // box's platform decoders do not offer — the audio renderer has
    // nothing to decode with and playback runs silent. This is the
    // Jellyfin project's prebuilt media3 FFmpeg decoder (a single
    // audio-only libffmpegJNI.so per ABI, ~1.4 MB — not the full
    // LibVLC codec world that was removed): it software-decodes the
    // FFmpeg audio codec set (AC-3, E-AC-3, DTS, TrueHD, FLAC, Opus,
    // Vorbis, MP3, AAC…) and DefaultRenderersFactory picks it up in
    // EXTENSION_RENDERER_MODE_ON (wired in PlayerScreen). Video stays
    // on the box's hardware decoders — the jar's video renderer is
    // the Experimental class, which the factory never auto-loads.
    implementation("org.jellyfin.media3:media3-ffmpeg-decoder:1.6.1+2")
    // Extension-host completeness: real extensions link against these
    // at runtime. androidx.preference backs ConfigurableAnimeSource's
    // settings contract; the other two are runtime-only — extension
    // code references them, host code never calls them directly.
    implementation("androidx.preference:preference:1.2.1")
    // kotlinx-serialization-protobuf is an implementation dep (not
    // runtimeOnly): host code registers ProtoBuf in the Injekt module
    // at compile time (see di/XanymeAppModule.kt).
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-protobuf:1.9.0")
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
    // ZXing core (Apache-2.0, 1.22.10): draws the TV sign-in QR only.
    implementation("com.google.zxing:core:3.5.3")
    // QuickJS — the real app.cash.quickjs JNI engine; one sampled
    // extension calls QuickJs.create/evaluate/set without bundling it.
    // The 0.9.2 AAR ships jni/armeabi-v7a/libquickjs.so, so the 32-bit
    // box is covered (verified by inspecting the AAR from Maven Central).
    implementation("app.cash.quickjs:quickjs-android:0.9.2")
    // RxJava 1 — backs the deprecated Call.asObservable /
    // asObservableSuccess bridges in eu.kanade.tachiyomi.network
    // (upstream OkHttpExtensions), kept for older extensions.
    implementation("io.reactivex:rxjava:1.3.8")

    implementation("dev.chrisbanes.haze:haze:1.5.1")

    // Baseline profile (row 307): profileinstaller ships
    // the hand-listed startup/navigation classes in
    // src/main/baselineProfiles/baseline-prof.txt as an
    // AOT-compiled profile, so first entry to Home /
    // Details / Sources stops paying JIT-cold composition.
    // No R8/minify change (owner rule stands — profile
    // rules name unobfuscated classes, which is exactly
    // what this unminified build ships). The AAR's own
    // manifest merges its installer receiver/provider.
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    // Haze RE-ADDED (1.18.1, owner ruling 2026-12-13 +
    // 2026-12-15): frosted/blurred nav bars, tiered — full
    // liquid glass (real backdrop blur) on high devices,
    // light frosted translucency on low ones (see
    // ui/components/NavGlass.kt). 1.5.1 is the last line
    // built against Compose UI 1.7 (this tree's BOM
    // 2024.12.01); 1.6+ pulls Compose 1.8 and would drag
    // the whole Compose stack with it. Removed in 1.15.0
    // when the TV frame dropped glass; back for the nav.

    // Hero rendering proof (1.1.4): Robolectric + Compose ui-test
    // render the TV Home composition off-device and sample real
    // pixels, so "the art reaches the bottom edge" is measured, not
    // claimed. Test-only — none of this ships in the APK.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
}

// ---- Robolectric android-all jars: Gradle-resolved, offline ----
// CI run 51015252541 (67731db5) failed 317 of 936 unit tests,
// every one with "Failed to fetch maven artifact
// org.robolectric:android-all-instrumented:..." caused by
// Maven Central answering HTTP 429. Robolectric normally
// downloads its android-all runtime jars itself, at test
// runtime, outside Gradle's dependency cache — so both
// workflows (Build + Hero proof, running in parallel on
// every push) re-fetched the same large jars from Maven
// Central on every run, and a 429 failed every Robolectric
// test while the other 619 tests passed.
//
// Fix: Gradle resolves the two android-all jars this suite
// needs as ordinary dependencies (setup-gradle caches them
// between runs; settings.gradle.kts serves the
// org.robolectric group from Google's Maven Central mirror,
// away from the rate-limited repo1), a Sync task stages
// them, and the test JVMs run Robolectric offline against
// that directory — no runtime fetch, ever.
//
// The two SDK levels in use: @Config(sdk = [30]) classes
// need the Android 11 jar; classes with no @Config run at
// targetSdk 35 and need the Android 15 jar. Bump these
// versions together with the Robolectric version above
// (and if targetSdk or an @Config sdk level changes, the
// jar set changes with it — a missing jar fails offline
// with "Path is not a file: ..." naming the jar it wanted).
//
// One configuration PER JAR — do not merge these into one.
// Both jars are the same module
// (org.robolectric:android-all-instrumented) at two
// versions, so in a single configuration Gradle's conflict
// resolution keeps only the newest (the Android 15 jar)
// and silently drops the Android 11 jar. That is exactly
// what CI 7f655524 did: Build 51016751731 failed 253 of
// 936 tests and Hero proof 51016751768 failed 202 of 321,
// every failure "Path is not a file:
// .../android-all-instrumented-11-robolectric-6757853-i7.jar"
// (LocalDependencyResolver) — every @Config(sdk = [30])
// test, while the Android 15 jar staged and ran fine.
// Separate configurations resolve independently, so both
// jars stage side by side.
val robolectricAndroidAll11 by configurations.creating {
    isTransitive = false
}
val robolectricAndroidAll15 by configurations.creating {
    isTransitive = false
}

dependencies {
    add(
        "robolectricAndroidAll11",
        "org.robolectric:android-all-instrumented:11-robolectric-6757853-i7"
    )
    add(
        "robolectricAndroidAll15",
        "org.robolectric:android-all-instrumented:15-robolectric-12650502-i7"
    )
}

val robolectricJarDir = layout.buildDirectory.dir("robolectric-jars")

val stageRobolectricAndroidAll =
    tasks.register<org.gradle.api.tasks.Sync>(
        "stageRobolectricAndroidAll"
    ) {
        description = "Stages the Gradle-resolved Robolectric " +
            "android-all jars for offline unit tests."
        from(robolectricAndroidAll11, robolectricAndroidAll15)
        into(robolectricJarDir.get().asFile)
    }

tasks.withType<org.gradle.api.tasks.testing.Test>()
    .configureEach {
        dependsOn(stageRobolectricAndroidAll)
        inputs.files(stageRobolectricAndroidAll)
        systemProperty("robolectric.offline", "true")
        systemProperty(
            "robolectric.dependency.dir",
            robolectricJarDir.get().asFile.absolutePath
        )
    }

// ---- Built-in exclusion verification (all builds) ----
// Two independent guards, armed unconditionally
// since 1.22.45 (zero built-ins proof and public):
//
// 1. verifyNoBuiltinAssetsMerged runs BEFORE packaging
//    (packageRelease/bundleRelease depend on it, it depends
//    on mergeReleaseAssets) and fails the build if any
//    builtin-repo file or .apk.enc survived into the merged
//    release assets — so a broken exclude pattern can never
//    quietly produce a leaking APK.
// 2. verifyNoBuiltinSourcesInApk scans the finished
//    APK/AAB zip entries and fails if any built-in entry is
//    present; it is wired as a finalizer of
//    assembleRelease/bundleRelease in every mode, and can
//    also be run by hand against an already-built artifact:
//      gradle :app:verifyNoBuiltinSourcesInApk
//    Run by hand it refuses to pass vacuously: no artifact
//    found is a failure, not a pass.
val stripBuiltinAssetsPublic = tasks.register("stripBuiltinAssetsPublic") {
    group = "build"
    description = "Deletes any merged private " +
        "built-in source assets before packaging."
    dependsOn("mergeReleaseAssets")
    doLast {
        val mergedAssets = layout.buildDirectory
            .dir("intermediates/assets").get().asFile
        if (mergedAssets.isDirectory) {
            mergedAssets.walkTopDown()
                .filter { it.isDirectory && it.name == "builtin-repo" }
                .filter { "/release/" in it.invariantSeparatorsPath }
                .toList()
                .forEach { it.deleteRecursively() }
            mergedAssets.walkTopDown()
                .filter { it.isFile && it.name.endsWith(".apk.enc", true) }
                .filter { "/release/" in it.invariantSeparatorsPath }
                .toList()
                .forEach { it.delete() }
        }
        logger.lifecycle(
            "stripBuiltinAssetsPublic: private built-in assets " +
                "removed from merged release assets."
        )
    }
}

val verifyNoBuiltinAssetsMerged = tasks.register("verifyNoBuiltinAssetsMerged") {
    group = "verification"
    description = "Fails the build if private " +
        "built-in sources survived into the merged release assets."
    dependsOn(stripBuiltinAssetsPublic)
    doLast {
        val mergedAssets = layout.buildDirectory
            .dir("intermediates/assets").get().asFile
        val leaks = if (mergedAssets.isDirectory) {
            mergedAssets.walkTopDown()
                .filter { it.isFile }
                .filter {
                    val path = it.invariantSeparatorsPath
                    "/release/" in path &&
                        ("/builtin-repo/" in path ||
                            path.endsWith(".apk.enc", ignoreCase = true))
                }
                .map { it.relativeTo(mergedAssets).invariantSeparatorsPath }
                .toList()
        } else {
            emptyList()
        }
        if (leaks.isNotEmpty()) {
            throw GradleException(
                "BUILT-IN LEAK: private built-in sources " +
                    "are in the merged release assets and would " +
                    "ship in the APK: $leaks. The " +
                    "stripBuiltinAssetsPublic task in " +
                    "app/build.gradle.kts is not taking effect — " +
                    "do not publish this build."
            )
        }
        logger.lifecycle(
            "verifyNoBuiltinAssetsMerged: merged release assets " +
                "contain no builtin-repo files."
        )
    }
}

val verifyNoBuiltinSourcesInApk = tasks.register("verifyNoBuiltinSourcesInApk") {
    group = "verification"
    description = "Fails if a built release APK/AAB contains " +
        "any private built-in source file (assets/builtin-repo/*)."
    mustRunAfter("assembleRelease", "bundleRelease")
    doLast {
        val artifactDirs = listOf(
            layout.buildDirectory.dir("outputs/apk/release").get().asFile,
            layout.buildDirectory.dir("outputs/bundle/release").get().asFile
        )
        val artifacts = artifactDirs
            .filter { it.isDirectory }
            .flatMap { dir ->
                dir.walkTopDown()
                    .filter {
                        it.isFile &&
                            (it.extension.equals("apk", true) ||
                                it.extension.equals("aab", true))
                    }
                    .toList()
            }
        if (artifacts.isEmpty()) {
            throw GradleException(
                "verifyNoBuiltinSourcesInApk: no release APK/AAB " +
                    "found under ${artifactDirs.map { it.path }} — " +
                    "build first (gradle assembleRelease). " +
                    "Refusing to " +
                    "pass without an artifact to inspect."
            )
        }
        val leaks = mutableListOf<String>()
        for (artifact in artifacts) {
            ZipFile(artifact).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val name = entries.nextElement().name
                    if (name.startsWith("assets/builtin-repo/") ||
                        "/assets/builtin-repo/" in name ||
                        name.endsWith(".apk.enc", ignoreCase = true)
                    ) {
                        leaks += "${artifact.name}: $name"
                    }
                }
            }
        }
        if (leaks.isNotEmpty()) {
            throw GradleException(
                "BUILT-IN LEAK: private built-in sources " +
                    "are inside the release artifact: $leaks. " +
                    "Remove the built-in assets and do " +
                    "not publish this artifact."
            )
        }
        logger.lifecycle(
            "verifyNoBuiltinSourcesInApk: ${artifacts.map { it.name }} " +
                "contain no builtin-repo entries. Safe to publish " +
                "on the built-in-sources rule."
        )
    }
}

tasks.matching { it.name == "packageRelease" || it.name == "bundleRelease" }
    .configureEach { dependsOn(verifyNoBuiltinAssetsMerged) }
tasks.matching { it.name == "assembleRelease" || it.name == "bundleRelease" }
    .configureEach { finalizedBy(verifyNoBuiltinSourcesInApk) }
