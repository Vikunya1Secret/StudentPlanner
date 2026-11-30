# Student Planner

Учебный проект по курсу Android-разработки УрФУ. Student Planner — мобильный планировщик учебных заданий с предметами, сроками, приоритетами и цветовыми метками.

## Состояние проекта

В Kotlin/JVM-модуле `core` реализованы модель учебного задания, JSON-адаптер и файловое хранилище с очисткой по дедлайну. Android-модуль `app` открывает файл во внутреннем каталоге и показывает стартовый экран Compose. Проверки описаны в отчётах [ДЗ №1](docs/homework-01/README.md) и [ДЗ №2](docs/homework-02/README.md).

## Планируемые возможности

- Создание, редактирование, удаление и отметка выполнения заданий.
- Учебный предмет, приоритет, необязательный дедлайн, цветовая метка.
- Адаптивный интерфейс, собственный ColorPicker и навигация.
- Локальное хранение, работа без сети и синхронизация с сервером курса.
- Bearer-авторизация и дополнительный вход через Яндекс ID.

## Технологии

Kotlin 2.2.21, Gradle Wrapper 8.13, JDK 17, JUnit 4.13.2. Android-модуль планируется с API 26 (minSdk), API 36 (compileSdk), Jetpack Compose, Material 3. MVI/UDF, ручной DI, Coroutines, Retrofit/OkHttp и Room подключаются по соответствующим модулям курса.

## Сборка на этапе подготовки и ДЗ №1

Для сборки `core` требуются JDK 17 и доступ к репозиториям зависимостей при первом запуске. Настройте `JAVA_HOME` на каталог JDK 17. На рабочем компьютере проекта Temurin распакован в `.stage0-tools`, точная версия записана в [PROGRESS.md](PROGRESS.md).

В PowerShell на компьютере, где выполнялся этап 0, первые две команды выбирают подготовленный JDK и кэш. Если `JAVA_HOME` уже указывает на JDK 17, достаточно команды сборки.

```powershell
$env:JAVA_HOME = (Resolve-Path '.stage0-tools/jdk-17.0.21.1+2').Path
$env:GRADLE_USER_HOME = Join-Path (Get-Location) '.stage0-tools/gradle-home'
.\gradlew.bat --no-daemon clean :core:build
```

На Linux и macOS запустите:

```bash
./gradlew --no-daemon clean :core:build
```

Отчёт тестов находится в `core/build/reports/tests/test/index.html`. Для Android установите SDK Platform 36 и Build Tools 36.1.0, задайте `ANDROID_HOME` и выполните `gradlew.bat :app:assembleDebug`. APK находится в `app/build/outputs/apk/debug/app-debug.apk`.

Для запуска из Android Studio откройте корневую папку проекта. В настройках Gradle выберите Temurin 17 из `.stage0-tools` как Gradle JDK. Локальная IDE находится в `.stage0-tools/android-studio`, а каталог SDK — в `.stage0-tools/android-sdk`.

## Документация

- [MASTER_PLAN.md](MASTER_PLAN.md) — генеральный план и контрольные точки.
- [SPECIFICATION.md](SPECIFICATION.md) — требования, ограничения и технические решения.
- [PROGRESS.md](PROGRESS.md) — журнал выполнения и сдачи.
- `docs/homework-01/` … `docs/homework-08/` — материалы проверок, которые будут добавляться при завершении соответствующих заданий.

## Версии для проверки

Каждое ДЗ сдаётся отдельным Git-тегом `hwN-v1` (например, `hw1-v1`). Исправления — `hwN-v2` и далее. Теги создаются только для реально подготовленных версий. Секреты, токены, пользовательские данные и результаты сборки в Git не включаются.

## Источник требований

[Материалы курса — модуль 1](https://hive.mrdekk.ru/android/01-kotlin/). Ссылки на все модули приведены в спецификации.
