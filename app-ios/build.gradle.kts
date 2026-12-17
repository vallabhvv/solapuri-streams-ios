// iOS app code (Kotlin Multiplatform). Builds the "Shared" framework that iosApp/ (Xcode) shows.
// iOS targets compile only on macOS (GitHub Actions); on Windows/Linux this module is skipped.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

kotlin {
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "Shared"
            isStatic = true
            export(project(":core:player")) // Swift implements VideoEngine (iosApp/iosApp/VlcEngine.swift)
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":core:designsystem"))
            implementation(project(":feature:catalog"))
            implementation(project(":feature:phone"))
            implementation(project(":core:data"))
            api(project(":core:player"))
            implementation(libs.cmp.runtime)
            implementation(libs.cmp.foundation)
            implementation(libs.cmp.ui)
            implementation(libs.cmp.lifecycle.runtime.compose)
        }
    }
}
