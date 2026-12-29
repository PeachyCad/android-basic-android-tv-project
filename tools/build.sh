#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../flutter_app"
flutter pub get --enforce-lockfile
flutter build web --release --no-pub --no-web-resources-cdn -t lib/main_remote.dart
mkdir -p build/embedded/remote
rsync -a --delete --exclude='*.symbols' --exclude='skwasm*' --exclude='wimp*' build/web/ build/embedded/remote/
flutter build apk --no-pub --release --flavor tv -t lib/main_shell.dart
flutter build apk --no-pub --release --flavor phone -t lib/main_remote.dart

# The TV must ship exactly the web controller produced by this invocation.
apk_dir=build/app/outputs/flutter-apk
for asset in index.html flutter_bootstrap.js main.dart.js canvaskit/canvaskit.wasm version.json; do
  test -s "build/web/$asset"
  unzip -p "$apk_dir/app-tv-release.apk" "assets/remote/$asset" | cmp - "build/web/$asset"
done
if unzip -Z1 "$apk_dir/app-phone-release.apk" | grep '^assets/remote/' >/dev/null; then
  echo "Phone unexpectedly contains the TV web bundle" >&2
  exit 1
fi
echo "Verified TV web assets and phone packaging"
