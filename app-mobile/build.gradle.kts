plugins {
    alias(libs.plugins.streams.android.application)
}

android {
    namespace = "top.iptv18.streams.mobile"

    defaultConfig {
        versionCode = 45
        versionName = "0.1.7"
    }
}

dependencies {
    implementation(project(":core:designsystem"))
    implementation(project(":feature:catalog"))
    implementation(project(":feature:phone"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.paging.compose)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
}
