plugins {
    alias(libs.plugins.streams.kmp.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

kotlin {
    android {
        namespace = "top.iptv18.streams.brand.solapuristreams"
        androidResources { enable = true } // launcher icons, logo, TV banner, colours, strings
    }
    sourceSets {
        commonMain.dependencies {
            api(project(":core:designsystem"))
        }
        getByName("androidHostTest").dependencies {
            implementation(libs.junit)
        }
    }
}