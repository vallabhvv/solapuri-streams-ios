pluginManagement {
    includeBuild("build-logic")
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "streams-app"

include(":app-mobile")
include(":app-tv")
include(":core:designsystem")
include(":core:model")
include(":core:database")
include(":core:data")
include(":core:player")
include(":source:xtream")
include(":source:m3u")
include(":source:xmltv")
include(":feature:catalog")
include(":feature:phone")
include(":brands:solapuristreams")
include(":app-ios") // iOS: Kotlin Multiplatform framework used by iosApp/ (builds only on macOS)

// Optional: FFmpeg audio decoders (AC3, E-AC3, DTS, TrueHD) for devices without them. Included only when the FFmpeg
// libraries have been built (third_party/scripts/build-ffmpeg-android.sh); otherwise the app builds without them.
val ffmpegDir = providers.gradleProperty("streams.ffmpegDir").orNull?.let { File(settingsDir, it) }
if (ffmpegDir != null && File(ffmpegDir, "android-libs/arm64-v8a/libavcodec.a").exists()) {
    include(":third_party:media3-decoder-ffmpeg")
} else {
    logger.warn("FFmpeg audio decoders not found at $ffmpegDir: building without AC3/DTS software decoding.")
}
