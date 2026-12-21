pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "mariner-android-clients"

includeBuild("build-logic")

include(":app-mobile")
include(":app-tv")
include(":core:api")
include(":core:design")
include(":core:offline")
include(":core:playback")
include(":core:session")
include(":core:testing")
