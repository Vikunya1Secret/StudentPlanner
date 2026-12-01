# StudentPlanner

Учебный проект по Android-разработке УрФУ. StudentPlanner хранит задания с предметами, приоритетами, цветовыми метками и сроками.

## Модули

- `core` — модель Kotlin/JVM, JSON и файловое хранилище с очисткой по дедлайну.

## Сборка и запуск

Требуется JDK 17. Gradle Wrapper загружает зависимости при первом запуске.

Из корня проекта в PowerShell:

```powershell
.\gradlew.bat --no-daemon clean :core:build
```

В Linux и macOS используйте `./gradlew` с теми же аргументами. Отчёт JVM-тестов находится в `core/build/reports/tests/test/index.html`.

## Документация

- [Архитектура и ограничения](SPECIFICATION.md).
- [Модель, хранение и проверки ДЗ №1](docs/homework-01/README.md).
- [Контрольные версии](PROGRESS.md).
