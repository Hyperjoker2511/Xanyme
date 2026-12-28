// Top-level build file
plugins {
    id("com.android.application") version "9.4.1" apply false
    // Step 1 toolchain (1.23.1 proof): Kotlin 2.5.0 / AGP 9.4.1 /
    // Gradle 9.8.1 / KSP 2.3.16 — tested set, not bleeding max.
    // Extensions-lib v17 host pins (Media3/serialization/coroutines/
    // OkHttp) stay in app/build.gradle.kts unchanged.
    // AGP 9 built-in Kotlin: no kotlin-android plugin. Declaring the
    // compose/serialization Kotlin plugins at 2.5.0 selects KGP 2.5.0
    // (AGP 9.4 default would be 2.2.10).
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.5.0" apply false
    id("com.google.devtools.ksp") version "2.3.16" apply false
}
