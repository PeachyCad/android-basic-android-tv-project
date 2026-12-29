#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
device="${1:?Pass the serial of an Android TV emulator}"
[[ "$device" == emulator-* && "$(adb -s "$device" shell getprop ro.kernel.qemu)" == 1 ]] || exit 2
bt="${ANDROID_HOME:?}/build-tools/36.0.0"
jar="$ANDROID_HOME/platforms/android-36/android.jar"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir "$work/classes"
"$JAVA_HOME/bin/javac" --release 11 -classpath "$jar" -d "$work/classes" Signal.java
"$bt/d8" --min-api 29 --lib "$jar" --output "$work" "$work"/classes/dev/peachycad/signal/*.class
"$bt/aapt2" link -I "$jar" --manifest AndroidManifest.xml --min-sdk-version 29 --target-sdk-version 36 --version-code 1 -o "$work/raw.apk"
(cd "$work" && zip -q raw.apk classes.dex)
"$bt/zipalign" -f 4 "$work/raw.apk" "$work/player.apk"
"$bt/apksigner" sign --ks "$HOME/.android/debug.keystore" --ks-key-alias androiddebugkey \
    --ks-pass pass:android --key-pass pass:android "$work/player.apk"
adb -s "$device" install -r "$work/player.apk"
adb -s "$device" shell am start -S -n dev.peachycad.signal/.Signal
