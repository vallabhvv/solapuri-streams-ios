// Phone and tablet screens, shared by the Android phone app (app-mobile) and the iOS app (app-ios).
plugins {
    alias(libs.plugins.streams.kmp.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

kotlin {
    android {
        namespace = "top.iptv18.streams.feature.phone"
    }
    sourceSets {
        commonMain.dependencies {
            api(project(":feature:catalog"))
            api(project(":core:designsystem"))
            api(project(":core:player"))
            api(project(":brands:solapuristreams"))
            implementation(libs.coil.compose)
            implementation(libs.androidx.lifecycle.runtime.compose)
            implementation(libs.androidx.paging.compose)
            implementation(libs.cmp.navigation.compose)
        }
        // Android keeps the BOM's Jetpack Compose versions.
        androidMain.dependencies {
            implementation(project.dependencies.platform(libs.androidx.compose.bom))
            implementation(libs.androidx.compose.ui)
            implementation(libs.androidx.compose.foundation)
            implementation(libs.androidx.compose.material3)
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.core.ktx)
        }
    }
}