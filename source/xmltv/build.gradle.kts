plugins {
    alias(libs.plugins.streams.kmp.library)
}

kotlin {
    android {
        namespace = "top.iptv18.streams.source.xmltv"
    }
    sourceSets {
        commonMain.dependencies {
            api(libs.okio)
        }
        getByName("androidHostTest").dependencies {
            implementation(libs.junit)
            implementation(libs.kxml2)
        }
    }
}