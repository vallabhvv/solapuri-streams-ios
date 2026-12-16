plugins {
    alias(libs.plugins.streams.android.application)
}

android {
    // Same applicationId as the phone app: Play serves it through the Android TV form-factor track.
    namespace = "top.iptv18.streams.tv"

    defaultConfig {
        versionCode = 45
        versionName = "0.1.7"
    }
}

dependencies {
    implementation(project(":core:designsystem"))
    implementation(project(":feature:catalog"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.tv.material)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.paging.compose)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
}
