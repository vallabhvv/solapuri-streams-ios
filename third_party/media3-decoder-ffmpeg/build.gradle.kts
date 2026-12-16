// Media3 FFmpeg audio extension (AC3, E-AC3, DTS, TrueHD) for devices without those decoders.
//
// Sources copied from androidx/media 1.11.1, libraries/decoder_ffmpeg (Apache License 2.0, see LICENSE and
// NOTICE.md). Only this build file and one line of CMakeLists.txt (the FFmpeg location) are ours.
// The FFmpeg static libraries are built separately with third_party/scripts/build-ffmpeg-android.sh (LGPL-2.1+).
plugins {
    alias(libs.plugins.streams.android.library)
}

val ffmpegDir: File = rootProject.file(providers.gradleProperty("streams.ffmpegDir").get())

android {
    namespace = "androidx.media3.decoder.ffmpeg"
    ndkVersion = "26.1.10909125"

    defaultConfig {
        consumerProguardFiles("proguard-rules.txt")
        externalNativeBuild {
            cmake {
                arguments += "-DFFMPEG_DIR=${ffmpegDir.absolutePath.replace('\\', '/')}"
            }
        }
        ndk {
            abiFilters += listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/jni/CMakeLists.txt")
            version = "3.22.1"
        }
    }
}

dependencies {
    api(libs.media3.decoder)
    implementation(libs.media3.exoplayer)
    implementation(libs.androidx.annotation)
    // Nullness annotations used by the Media3 sources; compile time only, as in Media3's own build.
    compileOnly(libs.checker.qual)
}
