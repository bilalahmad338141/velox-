#!/usr/bin/env bash
# Linux Android SDK build, with the same signing certificate for both outputs.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK}"
: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to NDK r28c}"
sdk="$ANDROID_HOME/platforms/android-37.2/android.jar"
bt="$ANDROID_HOME/build-tools/37.0.0"
clang="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/clang"
out="${VELOX_OUT:-$PWD/build/android}"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$out" "$work"/{assets,res/drawable-nodpi,classes,dex,libs}
cp index.html manifest.json launchericon-192x192.png "$work/assets/"
cp -R ui "$work/assets/"
cp launchericon-192x192.png "$work/res/drawable-nodpi/launcher.png"
app_id=com.hassanahmad.velox.preview
if [[ -n "${VELOX_KEYSTORE:-}" ]]; then
  : "${VELOX_STORE_PASS:?Provide the keystore password}" "${VELOX_KEY_ALIAS:?Provide the key alias}"
  app_id=com.hassanahmad.velox
else
  VELOX_KEYSTORE="${VELOX_PREVIEW_STORE:-$HOME/.android/velox-preview.p12}"
  VELOX_KEY_ALIAS=velox-preview
  export VELOX_STORE_PASS=android
  if [[ ! -f "$VELOX_KEYSTORE" ]]; then
    mkdir -p "$(dirname "$VELOX_KEYSTORE")"
    keytool -genkeypair -keystore "$VELOX_KEYSTORE" -storepass:env VELOX_STORE_PASS -alias "$VELOX_KEY_ALIAS" \
      -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=Velox local preview" >/dev/null
  fi
fi
export VELOX_KEY_PASS="${VELOX_KEY_PASS:-$VELOX_STORE_PASS}"
"$bt/aapt2" compile --dir "$work/res" -o "$work/resources.zip"
"$bt/aapt2" link -I "$sdk" --manifest android/AndroidManifest.xml --rename-manifest-package "$app_id" \
  -A "$work/assets" -o "$work/base.apk" "$work/resources.zip"
sourcefile=android/src/com/hassanahmad/velox/MainActivity.java
if [[ -n "${ECJ_JAR:-}" ]]; then
  java -jar "$ECJ_JAR" -1.8 -proc:none -bootclasspath "$sdk:$bt/core-lambda-stubs.jar" -d "$work/classes" "$sourcefile"
else
  javac -source 8 -target 8 -bootclasspath "$sdk:$bt/core-lambda-stubs.jar" -d "$work/classes" "$sourcefile"
fi
mapfile -t classes < <(find "$work/classes" -name '*.class' | sort)
"$bt/d8" --min-api 26 --lib "$sdk" --output "$work/dex" "${classes[@]}"
declare -A targets=([arm64-v8a]=aarch64-linux-android [armeabi-v7a]=armv7a-linux-androideabi [x86]=i686-linux-android [x86_64]=x86_64-linux-android)
for abi in "${!targets[@]}"; do
  mkdir -p "$work/libs/lib/$abi"
  "$clang" --target="${targets[$abi]}26" -O2 -fPIC -shared android/native/segment.c -lm \
    -Wl,-soname,libvelox.so,-z,max-page-size=16384,--build-id=sha1 -o "$work/libs/lib/$abi/libvelox.so"
done
for variant in universal arm64-v8a; do
  cp "$work/base.apk" "$work/$variant.apk"
  (cd "$work/dex" && zip -q "$work/$variant.apk" classes.dex)
  libpath=lib
  if [[ "$variant" == arm64-v8a ]]; then libpath=lib/arm64-v8a; fi
  (cd "$work/libs" && zip -q -r "$work/$variant.apk" "$libpath")
  "$bt/zipalign" -P 16 -f 4 "$work/$variant.apk" "$work/aligned.apk"
  apk="$out/velox-$variant.apk"
  "$bt/apksigner" sign --v4-signing-enabled false --ks "$VELOX_KEYSTORE" --ks-key-alias "$VELOX_KEY_ALIAS" \
    --ks-pass env:VELOX_STORE_PASS --key-pass env:VELOX_KEY_PASS --out "$apk" "$work/aligned.apk"
  "$bt/apksigner" verify "$apk"
  "$bt/aapt" dump badging "$apk" | awk '/^(package:|native-code:|targetSdkVersion:)/'
done
