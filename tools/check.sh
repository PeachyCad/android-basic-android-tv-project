#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../flutter_app"
flutter pub get --enforce-lockfile
flutter analyze --no-pub
flutter test --no-pub --reporter expanded
cd android
./gradlew :app:testTvReleaseUnitTest :app:lintTvRelease -Ptarget=lib/main_shell.dart
./gradlew :app:testPhoneReleaseUnitTest :app:lintPhoneRelease -Ptarget=lib/main_remote.dart
