# Third-party notice: Media3 FFmpeg extension and FFmpeg

## Media3 FFmpeg extension (Java and JNI code in this module)

- Source: https://github.com/androidx/media, tag `1.11.1` (commit `8c6678b6…`), folder `libraries/decoder_ffmpeg`.
- Copyright The Android Open Source Project. Licensed under the Apache License, Version 2.0 (`LICENSE` in this folder).
- Changes: `build.gradle.kts` replaced to fit this project, and in `src/main/jni/CMakeLists.txt` the FFmpeg location is read from the `FFMPEG_DIR` argument instead of `src/main/jni/ffmpeg`.

## FFmpeg (statically linked into `libffmpegJNI.so`)

- Version 6.0.1, from https://ffmpeg.org/releases/ffmpeg-6.0.1.tar.xz (release signature checked against the FFmpeg release signing key `B4322F04D67658D8`).
- Licensed under the **GNU Lesser General Public License, version 2.1 or later**. FFmpeg is configured without `--enable-gpl` and without `--enable-version3`; the build script stops if configure reports any other licence.
- Decoders enabled: `ac3`, `eac3`, `dca` (DTS), `truehd`, `mlp`. FFmpeg's source code is not modified.
- Build script: `projects/android-app/third_party/scripts/build-ffmpeg-android.sh` (adapted from Media3's `build_ffmpeg.sh`, Apache-2.0).
- LGPL obligations for distribution: show the FFmpeg licence notice in the app ("Open-source licences"), and make the FFmpeg source used and the build script available on request. The app's own code is not affected.
