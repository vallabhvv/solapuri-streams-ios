# streams-app (Solapuri Streams)

An independent, clean-room Android IPTV player: a phone/tablet app and an Android TV app sharing one codebase.
No code, layouts, strings or assets from any third-party APK are used. For working on the project (with or without AI), start with `AI-PROJECT-PROMPT.md`.

## Modules

| Module | Purpose |
|---|---|
| `:app-mobile` | Phone/tablet app (Jetpack Compose, Material 3): onboarding, Live/Movies/Series tabs, details, search, settings |
| `:app-tv` | Android TV app (Compose for TV / tv-material): navigation rail, category column, poster grids, details, search, settings |
| `:feature:catalog` | Shared ViewModels used by both apps (root, onboarding, browse, details, search, settings) and text formatting |
| `:core:player` | `PlayerActivity` (Media3 ExoPlayer + HLS + OkHttp data source, MediaSession): live TS/HLS with recovery and zapping, VOD resume, auto-next episode |
| `:core:data` | `AppGraph` (manual DI), playlist/catalog/playback repositories, `SyncManager`, Keystore `CredentialVault`, DataStore settings, network security config |
| `:core:database` | Room 2.8 (KSP): playlists, categories, channels, movies, series, episodes, favourites, progress. Schema in `schemas/` |
| `:core:model` | Domain models |
| `:source:xtream` | Independent Xtream Codes player-API client (streaming JSON parsing, lenient types) |
| `:source:m3u` | Streaming M3U/M3U8 parser and live/movie/episode classifier |
| `:core:designsystem` | Brand-neutral tokens (`BrandTokens`), colour maths, Inter typography, shapes, phone theme |
| `:brands:solapuristreams` | Brand module: `top.iptv18.streams.brand.Brand` (name, website tokens, logo), icons, TV banner, `app_name` |
| `build-logic` | Convention plugins (`streams.android.application/library/library.compose/room`), SDK levels and the brand registry (`StreamsBuild.kt`) |

## Testing against a mock server

`tools/mock-xtream/mock_xtream.py` is a local fake Xtream server whose streams redirect to public test media.

```
python -I tools\mock-xtream\mock_xtream.py 8085
adb reverse tcp:8085 tcp:8085
```
Then in the app: server `http://127.0.0.1:8085`, username `demo`, password `demo`.

For the M3U path, serve the bundled test playlist (public test streams only):

```
python -I -m http.server 8086 --bind 127.0.0.1 --directory tools\mock-xtream
adb reverse tcp:8086 tcp:8086
```
Then add an M3U link: `http://127.0.0.1:8086/test.m3u`.

## Variants

Flavor dimensions: `brand` (`solapuristreams`) × `distribution` (`play`, `direct`) × build type (`debug`, `release`).

- applicationId: `solapuristreams.iptv18.top` (debug adds `.debug`, so it installs next to a release build).
- `BuildConfig.DISTRIBUTION` is `"play"` or `"direct"`. The direct (sideload) build gets the version suffix `-direct`.
- The phone and TV apps share the applicationId. On Google Play the TV build goes to the Android TV form-factor track.

### Adding a brand
1. Copy `brands/solapuristreams` to `brands/<id>` and change its namespace, `Brand` values and resources. Keep the `top.iptv18.streams.brand.Brand` class name.
2. `include(":brands:<id>")` in `settings.gradle.kts`.
3. Add `BrandDef("<id>", "<applicationId>")` to `StreamsBrands.all` in `build-logic/convention/src/main/kotlin/StreamsBuild.kt`. Both apps pick up the flavor and the dependency automatically.

## Version control

Local git repository (branch `main`, no remotes). Use git through the launcher so that no system or global git config is read or written:

```
call E:\REA\tools\android-env.cmd
cd /d E:\REA\projects\android-app\source
git log --oneline
```

## Building (Windows, inside E:\REA only)

From a cmd window (PowerShell `.ps1` scripts are blocked on this machine; the `.cmd` launcher is not affected):

```
call E:\REA\tools\android-env.cmd
cd /d E:\REA\projects\android-app\source
gradlew.bat assembleDebug :brands:solapuristreams:testDebugUnitTest
gradlew.bat --stop
```

APKs land in `app-*/build/outputs/apk/<brand><Distribution>/debug/`. Copies with versioned names are kept in `..\builds\`, and earlier copies are never overwritten.

## Toolchain (pinned)

Gradle 9.9.2 (wrapper, checksum-verified) · AGP 9.5.2 · Kotlin 2.4.21 · KSP 2.3.14 · compileSdk 37.2 / targetSdk 36 / minSdk 24 · JDK 21 · Compose BOM 2026.11.01 · tv-material 1.1.0 · Media3 1.11.1 · Room 2.8.5 · OkHttp 5.5.1 · kotlinx-serialization 1.13.0 · Paging 3.5.3 · Navigation 2.10.2 · Coil 3.6.3. See `gradle/libs.versions.toml`.

## Third-party assets
- Inter font, `core/designsystem/src/main/res/font/inter_variable.ttf`: SIL Open Font License 1.1. See `core/designsystem/licenses/Inter-OFL.txt`.
- Brand icons are **placeholders** (see `brands/solapuristreams/PLACEHOLDER-ASSETS.md`).
