// Top-level build file
plugins {
    id("com.android.application") version "8.7.3" apply false
    // Kotlin aligned to the version the anime extensions-lib v17
    // contract requires the HOST app to ship (kotlin-stdlib 2.4.0):
    // extensions are compiled against it and call stdlib members
    // that do not exist in 2.0.21 (kotlin.coroutines.jvm.internal
    // .SpillingKt.nullOutSpilledVariable alone is referenced 1,562
    // times across the full extension catalogue). Same alignment
    // Aniyomi itself ships. (1.1.5)
    id("org.jetbrains.kotlin.android") version "2.4.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.0" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.0" apply false
    id("com.google.devtools.ksp") version "2.3.14" apply false
}
