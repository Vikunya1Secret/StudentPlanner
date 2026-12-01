# ДЗ №2. Android SDK и инструменты

Источник требований — сохранённый владельцем оригинал `course-materials/module-02-android-sdk.txt`. Сверены базовое задание, оба усложнения, раздел сдачи и уточнения лекции 3 о доказательствах профилирования. Страница курса не загрузилась в веб-инструменте, поэтому проверка опиралась на локальный оригинал. Источник добавлен в `course-materials/SOURCES.md`.

| Требование | Реализация |
|---|---|
| Empty Activity на Compose | Модуль `app`, `MainActivity`, Material 3, имя `StudentPlanner` из `app_name`, пакет `com.klein.studentplanner`. |
| Иконка и запуск | Адаптивная иконка из двух слоёв с календарём и отметкой, а также монохромный слой. Заставка из темы и `installSplashScreen()` из AndroidX. |
| Интеграция ДЗ №1 | `app` использует `core`. При первом открытии Activity сохраняет демонстрационное задание в `context.filesDir/assignments.json`. Следующие запуски читают этот файл. На экране виден счётчик или сообщение об ошибке чтения. |
| Gradle и логирование | `FileStorage` использует SLF4J. Приложение настраивает LogcatAppender через logback-android. Логи содержат исход операции и счётчики, ошибки I/O передаются вместе с исключением. |
| Усложнение 1. Анализ штатного приложения | Записаны и проанализированы CPU-трасса и дамп кучи после четырёх пересозданий Activity и GC. [CPU после](screenshots/cpu-after.jpg) · [Куча после](screenshots/heap-after.jpg). |
| Усложнение 2. Найти и устранить тормоза и утечку | В отдельном APK воспроизведены цикл на UI-потоке и удержание Activity статической коллекцией. Эффект исправлений подтверждён повтором того же сценария на штатном APK. [CPU до](screenshots/cpu-before.jpg) · [Куча до](screenshots/heap-before.jpg) · [Анализ до и после](profiling/README.md). |
| Материалы для сдачи | Локальная версия `hw2-v1` содержит Gradle Wrapper, Version Catalog, исходники, результаты проверок и скриншоты. SDK, файлы сборки, `local.properties` и сырые трассы и дампы исключены из Git. |

## Сборка

Использованы Gradle Wrapper 8.13, AGP 8.11.1, JDK 17, Kotlin и Compose Compiler 2.2.21, Compose BOM 2025.10.01, Activity Compose 1.11.0, AndroidX SplashScreen 1.0.1, SLF4J 2.0.7, logback-android 3.0.0 и Jackson Core 2.19.4. `minSdk = 26`, `compileSdk = targetSdk = 36`, Build Tools 36.1.0. Версии библиотек закреплены в каталоге Gradle. [Матрица AGP](https://developer.android.com/build/releases/agp-8-11-0-release-notes) · [Compose BOM](https://developer.android.com/develop/ui/compose/bom).

На JDK 17 и с установленным SDK команда для проверки из корня проекта:

```powershell
.\gradlew.bat --no-daemon clean :core:build :app:assembleDebug :app:lintDebug
.\gradlew.bat --no-daemon :app:connectedDebugAndroidTest
```

Приложение для запуска на эмуляторе находится в `app/build/outputs/apk/debug/app-debug.apk`. Отчёт Lint находится в `app/build/reports/lint-results-debug.html`.

## Фактические проверки

- Владелец настроил Android Studio с существующими SDK и JDK 17 и подтвердил успешную синхронизацию Gradle. Все четыре исходные записи открылись в Android Studio Profiler. Содержимое отчёта сверено со снимками и результатами Perfetto и Shark.
- `gradlew.bat --offline --no-daemon clean :core:build :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug` завершилась `BUILD SUCCESSFUL`. Пройдено 24 JVM-теста. Android Lint проанализировал `app` и `core`. Ошибок нет. В текстовом отчёте два предупреждения о правилах резервирования для API 26 и об избыточном квалификаторе каталога `v26`.
- Штатный и тестовый APK установлены на Pixel 7 API 36. Запуск `adb shell am instrument -w com.klein.studentplanner.test/androidx.test.runner.AndroidJUnitRunner` дал `OK (3 tests)`. Тесты подтвердили запись, замену, поиск, удаление, очистку по сроку, строгий разбор и сохранение состояния при ошибке. Проверены название, `AdaptiveIconDrawable` и пересоздание `MainActivity`. [Вывод AndroidJUnit](instrumentation.txt).
- Два холодных запуска через `adb shell am start -W` дали `Status: ok`. `run-as` показал путь `files/assignments.json`. SHA-256 файла совпал после остановки процесса и повторного запуска. [Стартовый экран](screenshots/app.png) · [Адаптивная иконка](screenshots/launcher.png) · [Кадр штатной заставки](screenshots/splash.png).
- В Logcat с тегом `FileStorage` наблюдались добавление, замена, удаление, начало и завершение сохранения и загрузки, отсутствующий файл, пропуски, дубликаты, истечение срока и стеки исключений. События ошибок вызваны инструментальными тестами. [Вывод Logcat](logcat.txt).
- Исправлены повторная загрузка плагина Kotlin между модулями и несовместимый с API 26 атрибут светлой панели навигации. Android API 26 проверен статически через Lint, весь инструментальный прогон выполнен на API 36.

## Совместимость `core`

- Android предоставляет собственные `JSONObject` и `JSONArray`. Из зависимости `app` → `core` исключён JVM-артефакт `org.json:json`. JVM-тесты продолжают использовать его. Поля `Assignment.parse(JSONObject)` и файловый парсер проверяются общей функцией.
- Jackson Core читает файл без методов JVM-варианта `org.json`, проверяет синтаксис массива, дублирующиеся ключи объектов, хвост и числовые типы. Запись осталась в прежнем формате UTF-8. У Android-теста есть отдельная проверка, что класс `org.json.JSONParserConfiguration` отсутствует в приложении.
- `apkanalyzer dex packages --defined-only` подтвердил отсутствие определений JVM-пакета `org.json` и экспериментального `ProfileDemo` в штатном DEX.
- `core` остаётся Kotlin/JVM-модулем. Используемые типы `java.time` и файловый API `java.nio.file` доступны с API 26. На текущем этапе небольшой демонстрационный файл обрабатывается при запуске Activity, полноценный фоновый поток предусмотрен на этапе корутин.

## Подготовка к сдаче

Локальная версия готова к сдаче. Снимки Android Studio Profiler и количественные результаты собраны в [отчёте о профилировании](profiling/README.md). [Шпаргалка для защиты](DEFENSE.md).

> Здравствуйте! Подготовил ДЗ №2 проекта StudentPlanner. Контрольная версия — `hw2-v1`. Приложение на Compose подключает модель и хранилище из ДЗ №1 и пишет операции в Logcat. В отчёте приложены результаты проверки и скриншоты CPU и памяти до и после исправлений.
