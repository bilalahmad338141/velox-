# Velox GPS Speedometer

A precise, minimal GPS speedometer. Live speed, trip distance, average and max speed, altitude, heading and trip time, straight from the phone's satellite positioning. It runs as a website, installs as a web app (PWA), and ships as an Android APK.

## Install on Android

Download [velox-universal.apk](https://github.com/bilalahmad338141/velox-/releases/latest/download/velox-universal.apk) on the phone, tap **Install**, open **Velox** and tap **Start**. Allow precise location. It runs on Android 8 or later, Pixel 8 included, and needs a current Android System WebView. [Checksums](https://github.com/bilalahmad338141/velox-/releases/latest/download/SHA256SUMS)

The APK bundles the web app, so it works offline from the first launch. It uses the package ID `com.hassanahmad.velox.preview`, so it installs next to the original app. An update of the original app needs its own signing key (see below).

## Files

| Path | What it is |
| --- | --- |
| `index.html` | The whole web app: markup, styles and logic, no build step |
| `sw.js` | Service worker: offline shell, network first page updates |
| `manifest.json` | PWA manifest (name, colours, icons, screenshots) |
| `icons/` | App icon (`icon.svg`), PNG sizes, maskable and Apple touch icons |
| `fonts/` | Self-hosted Bebas Neue and Barlow Condensed (SIL Open Font License) |
| `screenshots/` | Install screenshots (1080×2340) |
| `.well-known/assetlinks.json` | Digital Asset Links for the original Android app |
| `netlify.toml` | Netlify publish config and headers |
| `android/` | Android WebView shell and build script |
| `tests/` | Browser and Android emulator tests |

## Tracking

- Fixes worse than ±35 m do not count toward speed or distance.
- Distance only grows once you move further than the GPS noise, so standing still adds nothing.
- Speed comes from the GPS chip. When a phone gives none, Velox works it out from distance and time.
- If no good fix arrives for 15 seconds, speed drops to 0 and the status shows **Signal lost**.
- Average is trip distance divided by trip time, stops included.
- No IP lookup: location only comes from the device.
- The needle sleeps when it has reached the current speed, so an idle screen does no drawing work.

## Design

- Dark: AMOLED black `#000000`. Light: background `#F3F4F6`. Dial colours: Glacier, Platinum, Jade.
- Type: Barlow Condensed for text (or the system font, in Settings) and Bebas Neue for numbers. Speed, stats and the logo are slanted for an italic look, in both dial and minimal views.
- Tap the GPS pill for accuracy, fix rate, altitude and position. The Android app adds satellites used and seen, signal strength and constellations. When location is off or blocked, the pill opens the right settings.
- Motion uses one ease curve and honours reduced motion.
- Hold the main button to stop a trip, so a stray tap while driving can't end it. Swipe the dial to change units. Tap the speed for the minimal view.

## Run the web app

From the repo root run `python3 -m http.server 8000` and open `http://localhost:8000`. Use HTTPS when opening it from another device. Netlify deploys `main` from the repo root. When you change cached files, bump `VERSION` in `sw.js` so installed copies refresh.

## Build Android

Use Linux, a JDK, and the Android command line SDK tools with `ANDROID_HOME` set:

```sh
sdkmanager "platforms;android-37.2" "build-tools;37.0.0"
android/build.sh
```

The script writes a signed `build/android/velox-universal.apk` and verifies it. Local builds create or reuse a preview key at `~/.android/velox-preview.p12` (set `VELOX_PREVIEW_STORE` to move it). To sign for the original package ID, set `VELOX_KEYSTORE`, `VELOX_KEY_ALIAS`, `VELOX_STORE_PASS` and optionally `VELOX_KEY_PASS`. Keep keys and passwords out of Git.

In GitHub Actions the preview key comes from the `VELOX_PREVIEW_P12` repository secret (the base64 of the `.p12` file), so every release installs over the last one. Without it, each build gets a temporary key and you must uninstall before updating.

GitHub Actions runs the browser test, builds the APK, and installs it on an Android 17 emulator for a live GPS run. Every push to `main`, or a manual run of **Build Velox**, publishes the APK as a GitHub Release.

## License

[MIT](LICENSE)
