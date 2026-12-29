# Lumositty · светомузыка на Android TV

Телевизор анализирует звук и показывает светомузыку в реальном времени. Зритель настраивает эффекты с Android-смартфона или из браузера в той же локальной сети.

## [Скачать Lumositty 1.0.2](https://github.com/PeachyCad/android-basic-android-tv-project/releases/tag/v1.0.2)

[APK для ТВ](https://github.com/PeachyCad/android-basic-android-tv-project/releases/download/v1.0.2/app-tv-release.apk) · [APK для смартфона](https://github.com/PeachyCad/android-basic-android-tv-project/releases/download/v1.0.2/app-phone-release.apk) · [SHA256SUMS](https://github.com/PeachyCad/android-basic-android-tv-project/releases/download/v1.0.2/SHA256SUMS)

Установите `app-tv-release.apk` на Android TV. Для Android-пульта установите `app-phone-release.apk` на смартфон. Веб-пульт уже включён в APK телевизора.

1. Подключите устройства к одной доверенной локальной сети и откройте Lumositty на ТВ.
2. В Android-пульте отсканируйте QR или введите полный адрес с экрана ТВ. Для веб-пульта откройте тот же адрес в браузере, включая код после `#`.
3. Выберите «Демо» на ТВ, запустите визуализацию и измените чувствительность на пульте. Для захвата звука другого приложения нужны Android 10 или новее, поддержка источником и согласие на запись.

**Условия проверки.** Версия 1.0.2 (код 3) для Android 8.0 и новее проверена на эмуляторах. Физическая приёмка впереди. Обе сборки подписаны сертификатом Android Debug. HTTP и WebSocket работают без шифрования. Не публикуйте код подключения и не открывайте порт 8787 в интернет.

Скачайте оба APK и файл сумм в один каталог. Для проверки на macOS выполните `shasum -a 256 -c SHA256SUMS`. При несовпадении подписи с установленным приложением остановите обновление, чтобы сохранить данные.

[GitHub Wiki](https://github.com/PeachyCad/android-basic-android-tv-project/wiki/Home) · [Задачи](https://github.com/PeachyCad/android-basic-android-tv-project/issues) · [Дизайн и прототип](DESIGN.md)

[Протокол 1.0.2](docs/mvp-report.md) · [Ревью](docs/code-review.md) · [Бланк проверки](docs/device-check.md) · [Протокол и параметры](docs/protocol.md)

## Собрать и проверить

Проверено на macOS arm64 с Flutter 3.50.4, Dart 3.14.4, JDK 21 для проверок, JBR 25 для сборки Flutter, Android SDK 37.1, Build Tools 37.0.0 и NDK 28.2.13676358. Нужны bash, rsync, unzip, cmp, доступ к зависимостям при первой сборке и настроенный Android SDK для Flutter. Укажите JAVA_HOME и ANDROID_HOME, добавьте platform-tools в PATH. Команды запускаются из корня. Для системы с SDK 36 используйте [инструкцию по сборке в отдельной среде](docs/sdk-review.md).

```sh
tools/build.sh
tools/check.sh
```

Скрипты требуют зафиксированный pubspec.lock. Сборка сначала готовит Flutter Web с локальным CanvasKit и шрифтами, затем включает его в assets ТВ и собирает APK обоих вариантов. Ключевые файлы пульта сравниваются с содержимым APK ТВ. Проверки запускают статический анализ, Flutter-тесты, JVM-тесты и Android Lint. В каталоге `flutter_app/build/app/outputs/flutter-apk/` появятся `app-tv-release.apk` и `app-phone-release.apk`. Оба используют release-режим и локальный отладочный сертификат. Для обновления необходим тот же ключ. Публикация в магазине потребует отдельной конфигурации подписи и проверки совместимости.

### Проверить свою сборку

Установите APK на выделенные эмуляторы. В переменных TV и PHONE укажите их серийные номера из `adb devices`.

```sh
adb -s "$TV" install -r flutter_app/build/app/outputs/flutter-apk/app-tv-release.apk
adb -s "$PHONE" install -r flutter_app/build/app/outputs/flutter-apk/app-phone-release.apk
```

Для запуска демо на ТВ нажмите Вверх, ОК, ОК. «Назад» возвращает фокус на запуск. Проверку установки и обновления отдельного тестового пакета описывает [инструкция стенда](docs/tv-station-pro.md). Обе версии стенда собираются командой `tools/tv-stand/build.sh` с Android SDK 36 и Build Tools 36.0.0.

## Материалы

| Раздел | Для чего открыть |
|---|---|
| [Бизнес-требования и сценарии](docs/requirements.md) | Цель первой версии, пользователи, границы и шесть проверяемых требований. |
| [Архитектура и системные требования](docs/architecture.md) | Компоненты, границы моков, контракт WebSocket, звук и открытые инженерные решения. |
| [Этапы и зависимости](docs/roadmap.md) | Что можно делать параллельно, какой результат нужен для перехода к интеграции. |
| [План тестирования и приёмки](docs/acceptance.md) | Условия стенда, проверки, ожидаемые результаты и состав итоговой документации. |
| [Яндекс ТВ Станция Про](docs/tv-station-pro.md) | Установка APK, проверка звука и завершение доступа. |
| [Репозиторий GitHub](docs/github.md) | Критерии подготовки репозитория и проверки сборки из чистого клона. |

Доска в GitHub Projects доступна участникам проекта. Исходники приложения находятся в `flutter_app/`, примеры WebSocket в `contract/`, сборка и стенды в `tools/`.

[Исходная схема](Схема.md) описывает замысел проекта, включая необязательные варианты. Реализованная версия описана в [архитектуре](docs/architecture.md) и [контракте](docs/protocol.md).
