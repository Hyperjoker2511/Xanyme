// Top-level build file
plugins {
    id("com.android.application") version "8.7.3" apply false
    // Kotlin aligned toward the version the anime extensions-lib
    // v17 contract requires the HOST app to ship (kotlin-stdlib
    // 2.4.0): extensions are compiled against newer stdlib and call
    // members that do not exist in 2.0.21 (kotlin.coroutines.jvm
    // .internal.SpillingKt.nullOutSpilledVariable alone is
    // referenced 1,562 times across the full extension catalogue).
    // 2.2.21 is the highest Kotlin this AGP (8.7.3) can pair with:
    // KSP for Kotlin 2.3+ (standalone 2.3.x) calls AGP 9-only APIs
    // (AndroidComponentsExtension.addKspConfigurations) and dies on
    // AGP 8.7.3 — measured in CI. The full-catalogue linkage audit
    // is the judge: it passes at 2.2.21 (see HOST-LINKAGE-AUDIT.md).
    // (1.1.5)
    id("org.jetbrains.kotlin.android") version "2.2.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.21" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.2.21" apply false
    id("com.google.devtools.ksp") version "2.2.21-2.0.5" apply false
}
