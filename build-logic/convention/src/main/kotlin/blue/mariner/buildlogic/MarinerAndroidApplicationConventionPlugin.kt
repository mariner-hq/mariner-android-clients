package blue.mariner.buildlogic

import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.configure

class MarinerAndroidApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("com.android.application")

            // Leave room for Robolectric's render threads and concurrent TV variants.
            val forkLimit = if (path == ":app-tv") 2 else 3
            val forks = (Runtime.getRuntime().availableProcessors() / 4).coerceIn(1, forkLimit)
            tasks.withType(Test::class.java).configureEach {
                maxParallelForks = forks
            }

            extensions.configure<ApplicationExtension> {
                compileSdk = 37
                compileSdkMinor = 2
                buildToolsVersion = "37.0.0"

                defaultConfig {
                    versionName = target.providers.gradleProperty("mariner.versionName").get()
                    versionCode = target.providers.gradleProperty("mariner.versionCode")
                        .get().toInt()
                    minSdk = 24
                    targetSdk = 37
                    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
                }

                compileOptions {
                    sourceCompatibility = JavaVersion.VERSION_17
                    targetCompatibility = JavaVersion.VERSION_17
                }

                testOptions {
                    unitTests {
                        isIncludeAndroidResources = true
                    }
                }

                lint {
                    warningsAsErrors = true
                    abortOnError = true
                    // Versions stay pinned by the version catalog policy; the
                    // advisory upgrade reminder is not a build warning.
                    disable += setOf("NewerVersionAvailable", "GradleDependency")
                }
            }
        }
    }
}
