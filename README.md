# StudentPlanner

Учебный проект по Android-разработке УрФУ. StudentPlanner хранит задания с предметами, приоритетами, цветовыми метками и сроками.

## Модули

- `core` — модель Kotlin/JVM, JSON и файловое хранилище с очисткой по дедлайну.
- `app` — приложение Android на Jetpack Compose и Material 3. Список и редактор работают через единый поток действий. Приложение загружает задания с TodoBackend при запуске. Room сохраняет локальные изменения транзакционно. Они появляются в списке до завершения отправки. После сетевого сбоя их можно отправить повторно через кнопку «Синхронизировать».

## Сборка и запуск

Требуется JDK 17. Gradle Wrapper загружает зависимости при первом запуске. Для модуля `app` установите Android SDK Platform 36 и Build Tools 36.1.0, укажите путь к SDK через `ANDROID_HOME` или в локальном `local.properties`.

Из корня проекта в PowerShell:

```powershell
.\gradlew.bat --no-daemon clean :core:build :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
.\gradlew.bat --no-daemon :app:connectedDebugAndroidTest
```

В Linux и macOS используйте `./gradlew` с теми же аргументами. Отчёты JVM-тестов находятся в `core/build/reports/tests/test/index.html` и `app/build/reports/tests/testDebugUnitTest/index.html`.

APK находится в `app/build/outputs/apk/debug/app-debug.apk`. Для запуска из Android Studio откройте корень проекта, выберите Gradle JDK 17 и конфигурацию `app`. Для инструментальных тестов подключите устройство или запустите эмулятор.

Для подключения к серверу нужно передать токен в приватный каталог отладочного приложения. Без токена доступен локальный режим. [Инструкция ADB](docs/homework-07/README.md#локальная-настройка)

## Документация

- [Архитектура и ограничения](SPECIFICATION.md).
- [Модель, хранение и проверки ДЗ №1](docs/homework-01/README.md).
- [Приложение и проверки ДЗ №2](docs/homework-02/README.md).
- [Профилирование CPU и памяти](docs/homework-02/profiling/README.md).
- [Редактор задания, палитра и проверки ДЗ №3](docs/homework-03/README.md).
- [Список, навигация и проверки ДЗ №4](docs/homework-04/README.md).
- [Архитектура, хранение и эксперимент с гонкой ДЗ №5](docs/homework-05/README.md).
- [Корутины, репозиторий и проверка отмены ДЗ №6](docs/homework-06/README.md).
- [TodoBackend, ревизии и проверка простого варианта ДЗ №7](docs/homework-07/README.md).
- [Room, импорт данных и ручная миграция в ДЗ №8](docs/homework-08/README.md).
- [Контрольные версии](PROGRESS.md).
