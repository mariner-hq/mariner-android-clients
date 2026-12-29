plugins {
    alias(libs.plugins.mariner.android.library)
}

android {
    namespace = "blue.mariner.mariner.core.testing"
}

dependencies {
    api(project(":core:session"))
    implementation(project(":core:design"))
    api(libs.androidx.navigationevent)
    api(libs.junit)
    api(libs.kotlinx.coroutines.test)
    implementation(libs.okhttp.mockwebserver)
}
