plugins {
    alias(libs.plugins.streams.android.library)
}

android {
    namespace = "top.iptv18.streams.brand.solapuristreams"
}

dependencies {
    implementation(project(":core:designsystem"))
}
