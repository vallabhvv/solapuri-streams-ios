# Placeholder brand assets: do not release as-is

The icons and banner in `src/main/res/` were **generated on 2026-11-25** by upscaling the 128 px `logo-1.png`
supplied by the brand owner (`projects\android-app\source-assets\provided\`). They are soft at launcher and TV sizes.

Replace before any release, once the original artwork arrives (SVG/PDF/AI, or PNG ≥ 1024 px with real transparency):

| Resource | Size | Notes |
|---|---|---|
| `mipmap-*/ic_launcher.png`, `ic_launcher_round.png` | 48/72/96/144/192 px | Legacy icons (API 24-25) |
| `drawable-*/ic_launcher_foreground.png` | 108/162/216/324/432 px | Adaptive foreground; mark inside the central 66 dp safe zone |
| `drawable-xhdpi/tv_banner.png` | 320×180 | Android TV launcher banner: logo + "Solapuri Streams" |
| `drawable-nodpi/brand_logo.png` | 128×128 | In-app header logo |
| (missing) `drawable/ic_launcher_monochrome` | vector | Android 13+ themed icon: single-colour silhouette of the mark |
| (Play listing, not in APK) | 512×512 PNG + 1024×500 feature graphic | Play Console |

Generator script: `projects\android-app\source-assets\tools\make-placeholder-icons.ps1`.
