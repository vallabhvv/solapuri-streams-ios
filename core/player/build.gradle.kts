plugins {
    alias(libs.plugins.streams.kmp.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

kotlin {
    android {
        namespace = "top.iptv18.streams.core.player"
        androidResources { enable = true } // player theme, animations
    }
    sourceSets {
        // Shared: the player overlay (controls, sheets, channel list); colours, type and motion from the design system.
        commonMain.dependencies {
            implementation(project(":core:data"))
            implementation(project(":core:designsystem"))
            implementation(libs.coil.compose)
        }
        androidMain.dependencies {
            implementation(project.dependencies.platform(libs.androidx.compose.bom))
            implementation(libs.androidx.core.ktx)
            implementation(libs.androidx.activity.ktx)
            implementation(libs.androidx.lifecycle.runtime.ktx)
            // Exposed: multi-screen (feature:catalog and the apps) works with ExoPlayer and PlayerView directly.
            api(libs.media3.exoplayer)
            implementation(libs.media3.exoplayer.hls)
            // DASH (.mpd) streams, also with DRM licences from the playlist.
            implementation(libs.media3.exoplayer.dash)
            // Video effects pipeline: the deinterlacing shader (Settings › Playback › Deinterlace).
            implementation(libs.media3.effect)
            implementation(libs.media3.datasource.okhttp)
            api(libs.media3.ui)
            implementation(libs.media3.session)
            // Chromecast: Media3 CastPlayer + Google Cast framework (works only where Google Play services exist).
            implementation(libs.media3.cast)
            implementation(libs.androidx.mediarouter)
            implementation(libs.androidx.appcompat)
            // Channel logos in the player overlay (the apps register the OkHttp network fetcher).
            implementation(libs.coil.core)
            implementation(libs.coil.network.okhttp)
            // FFmpeg audio decoders, when built (see settings.gradle.kts); used only when the device lacks a decoder.
            findProject(":third_party:media3-decoder-ffmpeg")?.let { implementation(it) }
        }
        getByName("androidHostTest").dependencies {
            implementation(libs.junit)
        }
    }
}