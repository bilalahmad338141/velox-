# Velox GPS Speedometer

Velox is a foreground GPS speedometer for Android and the web. Start a trip to see speed, distance, top and average speed, altitude, heading and location accuracy. Switch between km/h, mph and m/s while recording. The focus button enlarges the speed reading. Trips and preferences stay on the device.

## Install on Android

| Device | Download |
| --- | --- |
| Pixel 8 and other ARM64 phones | [velox-arm64-v8a.apk](https://github.com/bilalahmad338141/velox-/releases/latest/download/velox-arm64-v8a.apk) |
| Android phones and emulators across four ABIs | [velox-universal.apk](https://github.com/bilalahmad338141/velox-/releases/latest/download/velox-universal.apk) |

Open one APK on the phone, tap **Install**, then open **Velox → Start tracking**. Allow precise location while using the app. Android may ask for permission to install from the browser or Files app first. The two APKs are alternatives with the same package and signing certificate. Both require Android 8 or later and a current Android System WebView. Their target SDK is 37.

These preview downloads use the package ID `com.hassanahmad.velox.preview`, so they can be installed alongside the original app. A production build using the existing package ID requires its original signing key for in-place updates. The preview and original app store trips separately. [Download checksums](https://github.com/bilalahmad338141/velox-/releases/latest/download/SHA256SUMS). Every release is built and tested on an Android emulator by GitHub Actions, see [Releases](https://github.com/bilalahmad338141/velox-/releases).

## Tracking

- Only device location fixes contribute to a trip. Velox filters old, imprecise and implausible fixes. When a device omits speed, Velox estimates it from displacement and time.
- Distance accumulates above a positional noise threshold. Average speed divides accepted distance by elapsed session time, including stops. Lost signal clears live speed and heading.
- **Finish trip** saves a summary after the first accepted fix. The latest 100 summaries are kept locally. Coordinates are used in memory. The Android app keeps the screen awake during tracking and finishes the trip when it leaves the foreground.
- Settings retain the existing Velox unit, view and theme preferences on the same web origin. The web app caches its dashboard for offline use after an initial online visit. The APK bundles its dashboard for offline first launch.

## Run the web app

From the repo root, run `python3 -m http.server 8000` and open `http://localhost:8000`. Use HTTPS when opening the site from another device. The Netlify deployment serves the root directory.

## Build Android

Use Linux x86-64, a JDK, the Android command-line SDK tools, Node.js, and zip. With `ANDROID_HOME` set, run the following commands.

```sh
sdkmanager "platforms;android-37.2" "build-tools;37.0.0" "ndk;28.2.13676358"
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/28.2.13676358"
android/build-kernel.sh
node --test tests/trip.test.cjs
android/build.sh
```

The script writes signed APKs to `build/android/` and checks each signature and ABI list. The universal build includes arm64-v8a, armeabi-v7a, x86 and x86_64. The ARM64 build includes only arm64-v8a. Each packages an ABI-specific distance library with 16 KB ELF alignment. Web builds run the same C calculation as WebAssembly.

For local preview builds, the script generates or reuses `~/.android/velox-preview.p12`. Set `VELOX_PREVIEW_STORE` to keep a preview certificate at a different path. GitHub Actions builds use a temporary preview certificate. To sign for the original package, supply `VELOX_KEYSTORE`, `VELOX_KEY_ALIAS`, `VELOX_STORE_PASS`, and optionally `VELOX_KEY_PASS` through your build environment. Keep signing keys and passwords out of Git.

## Design and source

The dashboard uses translucent controls, edge highlights, a sliding unit selector and event-driven gauge animation. Reduced-motion preferences disable interpolation and transitions. The design references were [SakaniUI](https://github.com/samzydd/Sakaniui) and [Liquid Glass](https://github.com/clean99/liquid-glass). The UI, contour artwork and dial are implemented in this repo.

The source is available under the [MIT License](LICENSE).
