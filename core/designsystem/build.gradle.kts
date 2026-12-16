plugins {
    alias(libs.plugins.streams.kmp.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

kotlin {
    android {
        namespace = "top.iptv18.streams.core.designsystem"
        androidResources { enable = true } // fonts, activity theme
    }
    sourceSets {
        commonMain.dependencies {
            api(libs.cmp.runtime)
            api(libs.cmp.foundation)
            api(libs.cmp.ui)
            api(libs.cmp.material3)
            api(libs.cmp.material.icons.core)
        }
        // Android keeps the exact Jetpack Compose versions of the BOM (higher than Compose Multiplatform's own).
        androidMain.dependencies {
            api(project.dependencies.platform(libs.androidx.compose.bom))
            api(libs.androidx.compose.ui)
            api(libs.androidx.compose.ui.graphics)
            api(libs.androidx.compose.foundation)
            api(libs.androidx.compose.material3)
            api(libs.androidx.compose.material.icons.core)
            api(libs.androidx.compose.ui.tooling.preview)
        }
    }
}