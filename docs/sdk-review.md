# Проверка перехода на Android SDK 37

Проверку проводили в изолированной копии из архива 1.0.1. Для Android SDK, Android CLI, кэшей Gradle и Pub и Flutter использовались отдельные каталоги. Профили оболочки и переменные окружения пользовательской системы не изменялись. Использованы ранее принятые лицензии Android SDK. Новые соглашения не принимались.

## Основания для проверки

- В [стабильном каталоге Android](https://dl.google.com/android/repository/repository2-3.xml) доступны платформы 37.0 и 37.1. Foundation 1.13.1 требует 37.1. Для этой платформы [минимальная версия AGP](https://developer.android.com/studio/releases#api-level-support) — 9.3.1. Для Material 3 версии 1.5.0 достаточна платформа 37.0.
- В системе установлен Flutter 3.47.7. Его Gradle-плагин использует приведение к старому AbstractAppExtension. В [плагине 3.50.4](https://github.com/flutter/flutter/blob/3.50.4/packages/flutter_tools/gradle/src/main/kotlin/FlutterPlugin.kt) используется новый Variant API. Из [официального каталога Flutter](https://storage.googleapis.com/flutter_infra_release/releases/releases_macos.json) выбрана стабильная версия 3.50.4 для macOS arm64.
- Комбинация AGP 9.3.1, Gradle 9.5.0 и Kotlin 2.4.20 соответствует [шаблону Flutter](https://github.com/flutter/flutter/blob/3.50.4/packages/flutter_tools/lib/src/android/gradle_utils.dart), [матрице Kotlin](https://kotlinlang.org/docs/gradle-configure-project.html) и [требованиям Android](https://developer.android.com/build/releases/agp-9-3-0-release-notes). Она позволяет проверить Serialization 1.13.0 с зависимостью от стандартной библиотеки Kotlin 2.4.10. Включены встроенный Kotlin и новый DSL, внешний плагин org.jetbrains.kotlin.android снят.
- Для проверки используется compileSdk 37.1 с targetSdk 36. При переходе на targetSdk 37 потребуется [разрешение на доступ к локальной сети](https://developer.android.com/privacy-and-security/local-network-permission) и отдельная проверка отказа при подключении пультов. Изменение targetSdk не входит в обновление библиотек.

## Целостность

Первая загрузка Gradle прервалась. Wrapper отклонил архив с неверной контрольной суммой. Повторная загрузка совпала с [официальной SHA-256 Gradle 9.5.0](https://services.gradle.org/distributions/gradle-9.5.0-bin.zip.sha256). Значение закреплено в настройках Wrapper. Для Flutter проверяется SHA-256 из каталога релизов. При несовпадении сборка не запускается.

## Как повторить сборку 1.0.2 на macOS arm64

Системную среду 1.0.1 с Flutter 3.47.7 и SDK 36 можно оставить без обновления. Для 1.0.2 используйте отдельный каталог. Укажите в LAB его абсолютный путь. Нужны распакованный стабильный Flutter 3.50.4 в подкаталоге flutter и отдельный Android SDK в sdk. Это требование сборочной машины. На устройстве приложение работает начиная с API 26, системный захват звука доступен с API 29 при поддержке источником и прошивкой.

- [Flutter для macOS arm64](https://storage.googleapis.com/flutter_infra_release/releases/stable/macos/flutter_macos_arm64_3.50.4-stable.zip) содержит Dart 3.14.4. SHA-256 архива — `1a2b7f8d79929ac65234d9e779f88be6f7ef94b1244abd694637c371ed72f8ed`.
- В проверенном SDK присутствуют platforms/android-37.1 и android-37.0, build-tools 37.0.0 и 36.0.0, platform-tools, cmdline-tools/latest и NDK 28.2.13676358. Одной платформы 37.0 для Foundation недостаточно. Скрипты вспомогательного стенда и проигрывателя используют прежние Platform 36 и Build Tools 36.0.0. Их запускают отдельно, в исходной среде SDK 36.
- В проверке Gradle Wrapper запускался из терминала с JDK 21, Flutter использовал JBR 25.0.4.1 из Android Studio. Целевая версия байткода — 17. Для первого запуска необходим доступ к репозиториям зависимостей. Не копируйте local.properties, папки build и кэши старого проекта.
- Клонируйте тег `v1.0.2` или распакуйте [исходники релиза](https://github.com/PeachyCad/android-basic-android-tv-project/releases/tag/v1.0.2). В корне исходников выполните блок в отдельной оболочке. Переменная JAVA_HOME должна указывать на JDK 21. Не используйте глобальную настройку Flutter для переключения SDK.

```bash
(
  set -eu
  : "${LAB:?Задайте путь к подготовленной отдельной среде}" "${JAVA_HOME:?Укажите JDK 21}"
  export HOME="$LAB/home" XDG_CONFIG_HOME="$LAB/home/.config"
  export ANDROID_HOME="$LAB/sdk" ANDROID_SDK_ROOT="$LAB/sdk"
  export ANDROID_USER_HOME="$LAB/user-home" GRADLE_USER_HOME="$LAB/gradle"
  export PUB_CACHE="$LAB/pub" FLUTTER_SUPPRESS_ANALYTICS=true
  export PATH="$LAB/flutter/bin:$LAB/sdk/platform-tools:$JAVA_HOME/bin:$PATH"
  mkdir -p "$HOME" "$XDG_CONFIG_HOME" "$ANDROID_USER_HOME"
  test -x "$LAB/flutter/bin/flutter"
  test -f "$ANDROID_HOME/platforms/android-37.1/android.jar"
  flutter --version
  flutter doctor -v
  tools/build.sh
  tools/check.sh
)
```

В выводе doctor проверьте SDK и JDK. При нескольких adb используйте один и тот же исполняемый файл для всех операций. Готовые APK окажутся в `flutter_app/build/app/outputs/flutter-apk/`, отчёты Android Lint — в `flutter_app/build/app/reports/`. При сборке с новым отладочным ключом подпись будет другой. Для обновления с сохранением данных нужен исходный ключ. Закрытый ключ не публикуется. Сравнение SHA-256 служит проверкой файлов из GitHub Releases. Побайтовое совпадение независимых сборок с другими ключами не ожидается.

## Что изменилось при проверке

При одной из первых попыток Flutter прочёл пользовательскую конфигурацию и записал в local.properties системный путь. AGP успел добавить туда платформу 37.1. Эту платформу переместили в каталог эксперимента, сверили список системных платформ по 36 включительно и содержимое лицензий. Служебный кэш менеджера SDK мог обновиться. Для последующих запусков разделены HOME и XDG_CONFIG_HOME, в gradle.properties отключена автоматическая установка SDK. После смены окружения перезапущены только процессы Gradle из отдельного GRADLE_USER_HOME.

Вместо шести устаревших импортов Flutter Material подключён [material_ui 1.14.0](https://pub.dev/packages/material_ui/versions/1.14.0). Это Dart-пакет интерфейса, независимый от AndroidX Material 3 для нативной формы подключения. Сохранили pubspec.lock. При наличии более свежих зависимостей за пределами ограничений SDK и qr_flutter принудительные overrides не применялись.

В списке задач Gradle изначально были JVM-тесты только для debug. Для release явно включены [HostTestBuilder.UNIT_TEST_TYPE](https://developer.android.com/reference/tools/gradle-api/9.3/com/android/build/api/variant/HostTestBuilder) обоих вариантов через androidComponents. Команды проверки продолжают тестировать именно release. Подробные результаты приведены в [протоколе](mvp-report.md) и [ревью](code-review.md).

При повторной сборке из тех же исходников Flutter Web может менять служебное значение в flutter_bootstrap.js. Скрипт сборки сверяет его копию внутри APK со свежим веб-пакетом, а не с предыдущей сборкой. Проверенный комплект идентифицируется контрольными суммами из протокола.
