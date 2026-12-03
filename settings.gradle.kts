pluginManagement {
    repositories {
        google()
        // Google's full mirror of Maven Central, first: repo.maven.apache.org
        // rate-limited (HTTP 429) the CI runners repeatedly on 2026-12-03,
        // failing builds during dependency resolution before any code ran.
        // Anything the mirror lacks falls through to mavenCentral().
        maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2") }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2") }
        mavenCentral()
    }
}

rootProject.name = "Foggerz"

include(":app")
include(":core-common")
include(":core-model")
include(":engine-gl")
include(":feature-canvas")
include(":feature-timeline")
include(":feature-layers")
