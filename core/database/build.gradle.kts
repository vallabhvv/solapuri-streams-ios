plugins {
    alias(libs.plugins.streams.kmp.library)
    alias(libs.plugins.ksp)
}

kotlin {
    android {
        namespace = "top.iptv18.streams.core.database"
    }
    sourceSets {
        commonMain.dependencies {
            api(project(":core:model"))
            api(libs.androidx.room.runtime)
            api(libs.androidx.paging.common)
            implementation(libs.androidx.room.paging)
        }
        androidMain.dependencies {
            api(libs.androidx.paging.runtime)
        }
        iosMain.dependencies {
            implementation(libs.androidx.sqlite.bundled)
            implementation(libs.kotlinx.coroutines.core)
        }
    }
}

// Room schemas stay in <module>/schemas (migration history, shared by both platforms).
ksp {
    arg("room.schemaLocation", layout.projectDirectory.dir("schemas").asFile.absolutePath)
    arg("room.generateKotlin", "true")
}

dependencies {
    listOf("kspAndroid", "kspIosArm64", "kspIosSimulatorArm64").forEach { add(it, libs.androidx.room.compiler) }
}