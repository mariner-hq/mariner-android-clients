plugins {
    alias(libs.plugins.mariner.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

android {
    namespace = "blue.mariner.mariner.tv"

    defaultConfig {
        applicationId = "blue.mariner.mariner.tv"
        versionCode = 1
        versionName = "0.1.0"
    }

    flavorDimensions += "store"
    productFlavors {
        create("playstore") {
            dimension = "store"
        }
        create("amazon") {
            dimension = "store"
        }
    }

    buildFeatures {
        compose = true
    }
}

// Both store test tasks run concurrently and produce identically named previews.
tasks.withType<Test>().configureEach {
    if (name.startsWith("testAmazon")) {
        systemProperty("mariner.tv.previewRoot", "build/outputs/amazon")
    }
}

dependencies {
    implementation(project(":core:api"))
    implementation(project(":core:design"))
    implementation(project(":core:offline"))
    implementation(project(":core:playback"))
    implementation(project(":core:session"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.tv.material)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.ui)
    // Type-only bridge: core:api and core:playback own OkHttp at runtime.
    compileOnly(libs.okhttp)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.hilt.android)
    implementation(libs.androidx.hilt.navigation.compose)
    ksp(libs.hilt.compiler)

    testImplementation(project(":core:testing"))
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
