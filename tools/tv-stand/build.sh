#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$(dirname "$(dirname "$(command -v adb)")")}}"
bt="$sdk/build-tools/36.0.0"
jar="$sdk/platforms/android-36/android.jar"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/classes" out
javac --release 8 -encoding UTF-8 -classpath "$jar" -d "$work/classes" ./*.java
"$bt/d8" --min-api 26 --lib "$jar" --output "$work" "$work"/classes/dev/peachycad/tvstand/*.class
"$bt/aapt2" compile --dir res -o "$work/res.zip"
for code in 1 2; do
    apk="out/stand-$code.apk"
    "$bt/aapt2" link -I "$jar" --manifest AndroidManifest.xml --min-sdk-version 26 --target-sdk-version 36 \
        --version-code "$code" --version-name "1.$((code-1))" -o "$work/raw.apk" "$work/res.zip"
    (cd "$work" && zip -q raw.apk classes.dex)
    "$bt/zipalign" -f 4 "$work/raw.apk" "$work/aligned.apk"
    "$bt/apksigner" sign --ks "$HOME/.android/debug.keystore" --ks-key-alias androiddebugkey \
        --ks-pass pass:android --key-pass pass:android --v4-signing-enabled false --out "$apk" "$work/aligned.apk"
    "$bt/apksigner" verify --verbose --print-certs "$apk" > "$work/cert-$code"
    grep 'certificate SHA-256 digest' "$work/cert-$code" > "$work/signer-$code"
    "$bt/aapt" dump badging "$apk" | grep "^package: name='dev.peachycad.tvstand' versionCode='$code'"
done
cmp "$work/signer-1" "$work/signer-2"
cat "$work/signer-1"
(cd out && shasum -a 256 stand-1.apk stand-2.apk > SHA256SUMS && shasum -a 256 -c SHA256SUMS)
