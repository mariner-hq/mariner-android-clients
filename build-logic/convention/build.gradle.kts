plugins {
    `kotlin-dsl`
}

group = "blue.mariner.mariner.buildlogic"

dependencies {
    compileOnly(libs.android.gradlePlugin)
    compileOnly(libs.kotlin.gradlePlugin)
}

gradlePlugin {
    plugins {
        register("marinerAndroidApplication") {
            id = "mariner.android.application"
            implementationClass = "blue.mariner.buildlogic.MarinerAndroidApplicationConventionPlugin"
        }
        register("marinerAndroidLibrary") {
            id = "mariner.android.library"
            implementationClass = "blue.mariner.buildlogic.MarinerAndroidLibraryConventionPlugin"
        }
    }
}
