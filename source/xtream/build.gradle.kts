plugins {
    alias(libs.plugins.streams.kmp.library)
}

kotlin {
    android {
        namespace = "top.iptv18.streams.source.xtream"
    }
    sourceSets {
        commonMain.dependencies {
            api(libs.okio)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.serialization.json.okio)
            implementation(libs.kotlinx.coroutines.core)
        }
        androidMain.dependencies {
            api(libs.okhttp)
            implementation(libs.kotlinx.coroutines.android)
        }
        getByName("androidHostTest").dependencies {
            implementation(libs.junit)
            implementation(libs.okhttp.mockwebserver3)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}