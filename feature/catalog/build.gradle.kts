plugins {
    alias(libs.plugins.streams.kmp.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

kotlin {
    android {
        namespace = "top.iptv18.streams.feature.catalog"
    }
    sourceSets {
        commonMain.dependencies {
            api(project(":core:data"))
            api(project(":core:player"))
            implementation(project(":core:designsystem"))
            implementation(libs.kotlinx.coroutines.core)
            api(libs.androidx.lifecycle.viewmodel)
            api(libs.androidx.lifecycle.viewmodel.compose)
        }
        androidMain.dependencies {
            api(libs.androidx.lifecycle.viewmodel.ktx)
            api(libs.androidx.lifecycle.viewmodel.compose)
            api(libs.androidx.paging.runtime)
            implementation(project.dependencies.platform(libs.androidx.compose.bom))
            implementation(libs.androidx.compose.ui)
            implementation(libs.androidx.compose.foundation)
            implementation(libs.androidx.compose.material3)
        }
        getByName("androidHostTest").dependencies {
            implementation(libs.junit)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}