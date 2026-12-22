pluginManagement {
    repositories {
        gradlePluginPortal()
        google()
        mavenCentral()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Robolectric group only, from Google's Maven Central
        // mirror: CI run 51015252541 (67731db5) lost 317 unit
        // tests to Maven Central (repo1) answering HTTP 429
        // for the android-all-instrumented jars Robolectric
        // fetched at test runtime. Those jars are now
        // Gradle-resolved (see app/build.gradle.kts) and this
        // mirror keeps that resolution off the rate-limited
        // host. Content-filtered to org.robolectric so every
        // other dependency resolves exactly as before;
        // mavenCentral() below remains the fallback.
        maven {
            url = uri(
                "https://maven-central.storage-download.googleapis.com/maven2"
            )
            content { includeGroup("org.robolectric") }
        }
        mavenCentral()
        maven { url = uri("https://www.jitpack.io") }
    }
}
rootProject.name = "AniStream"
include(":app")
