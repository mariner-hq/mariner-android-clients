plugins {
    alias(libs.plugins.mariner.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "blue.mariner.mariner.core.design"

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)

    testImplementation(libs.junit)
}
