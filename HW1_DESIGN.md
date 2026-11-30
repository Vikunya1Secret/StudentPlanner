# ДЗ №1 — проектные решения

Решения сверены с локальной копией оригинала `course-materials/module-01-kotlin.txt` и уточнениями лекций 4, 6 и 7. Результаты проверок и соответствие чек-листу приведены в [отчёте](docs/homework-01/README.md).

## Модель

Пакет `com.klein.studentplanner.model` в Kotlin/JVM-модуле `core`. Типы `AssignmentColor` и `Instant` выполняют роли `Color` и `DateTime` из учебного образца. `AssignmentColor.toArgb()` возвращает непрозрачный ARGB для будущего платформенного слоя.
- `@JvmInline value class AssignmentId(val value: UUID)`; generate() для новой записи; parse(raw: String): AssignmentId? проверяет полный канонический UUID 8-4-4-4-12, допускает верхний/нижний регистр; повреждённый ID никогда не заменяется новым.
- `enum class Importance { LOW, NORMAL, HIGH }`.
- `@JvmInline value class AssignmentColor(val rgb: Int)`; диапазон 0..0xFFFFFF, WHITE; toHex() = #RRGGBB, с ведущими нулями; parse() принимает ровно шесть HEX-цифр после #.
- `data class Assignment(val uid: AssignmentId = AssignmentId.generate(), val text: String, val subject: String, val importance: Importance, val color: AssignmentColor = AssignmentColor.WHITE, val deadline: Instant? = null, val isDone: Boolean = false)`; все поля val; text/subject не пустые и не только пробелы. Дедлайн имеет точность миллисекунд и укладывается в Long epochMillis. Прошедший дедлайн допустим в модели. Companion нужен для extension parse. copy сохраняет uid по умолчанию. Не использовать Android-типы в core.

## JSON

Пакет `serialization`, файл `AssignmentJson.kt`, публичные расширения `val Assignment.json: JSONObject` и `fun Assignment.Companion.parse(json: JSONObject): Assignment?`. `org.json:json:20260814` закреплён в Version Catalog. JVM-парсер файла использует strict mode. При Android-интеграции проверить конфликт с платформенным `org.json` и совместимость числовых типов.

- Ключи uid, text, subject, isDone записываются всегда. uid/text/subject обязательны при чтении. isDone при отсутствии false.
- importance = enum.name, color = #RRGGBB, deadline = Unix epoch milliseconds (целое Long). NORMAL, WHITE и отсутствующий deadline не записываются.
- Отсутствие или JSON `null` для `importance`, `color`, `deadline` и `isDone` восстанавливает `NORMAL`, `WHITE`, `null` и `false` соответственно. Это соответствует уточнению лекции 7. Для `uid`, `text` и `subject` оба случая означают повреждённую запись.
- Строгие типы через opt() и проверки, не optString/getString или getLong для принудительного преобразования. Дедлайн Int/Long; отвергать дробные/строковые/за пределами Long. Некорректный объект -> null. Неизвестные ключи игнорировать. Не перехватывать Throwable. Проверить round-trip через JSONObject и через строку, крайние Long, кириллицу, все комбинации полей.

## Хранилище

Пакет `storage`, `FileStorage`, `LoadResult`. Приватная `LinkedHashMap<AssignmentId, Assignment>`, независимый неизменяемый снимок `assignments`, добавление или замена через `add(assignment)` с сохранением позиции, `find(uid): Assignment?` и `delete(uid): Boolean`. Обращения выполняются последовательно. `save(file: File)` и `load(file: File): LoadResult` принимают путь через `File`. В ДЗ №2 Android-слой передаёт `File(context.filesDir, "assignments.json")`.

- Сохранение заменяет целевой файл UTF-8-массивом через временный файл в том же каталоге и атомарное перемещение. Ошибка передаётся вызывающему коду, а временный файл удаляется при выходе. Это защищает от частичной перезаписи при обычной ошибке I/O. Гарантия при аварийном отключении питания выходит за рамки задания.
- Отсутствующий файл означает первый запуск. Хранилище сохраняет текущие непросроченные записи. Валидный `[]` заменяет их пустым списком. При загрузке корректного массива отдельные повреждённые элементы пропускаются. Последняя корректная запись с одинаковым UUID побеждает, её позиция определяется первым появлением. Ошибка чтения, синтаксиса или непустой массив без корректных записей оставляют состояние прежним.
- `loadedCount` считает уникальные загруженные записи после очистки. `skippedCount` считает отброшенные элементы, `duplicateCount` — замены при повторе UUID. `expiredCount` считает удалённые записи после дедупликации, а при отсутствующем файле — удалённые из текущей коллекции. В последнем случае `fileFound` равен `false`, прочие счётчики равны нулю.

## Усложнение: самоуничтожение

Оригинал разрешает очистку на загрузке и обращениях. В StudentPlanner обычный `deadline` запускает эту очистку и для выполненных заданий. Граница включительная (`deadline <= now`), бездедлайновые задания остаются. `Clock` внедряется в конструктор, а операция очистки берёт один снимок времени. Удаление выполняется в памяти и отражается на диске при `save`. До сохранения старый снимок остаётся на диске, поэтому после отката системных часов и повторной загрузки запись из него может снова пройти проверку. Уже удалённая из памяти запись сама по себе при откате часов не восстанавливается.

## Проверки

JUnit 4.13.2, Gradle Wrapper, Kotlin DSL. Проверить модели, JSON, round-trip с текстом файла, CRUD, независимость снимков, отсутствие файла, частично повреждённые данные, дубликаты, повреждённый UTF-8, отсутствие временных файлов, реальные ошибки записи/чтения, перезапуск, дедлайны с фиксированным временем. Оценивать покрытие сценариев и фактические результаты. Запустить `gradlew.bat clean :core:build`, `:core:test`, проверить HTML-отчёт. Оформить `docs/homework-01/README.md`, обновить `PROGRESS.md` и создать локальный тег `hw1-v1` после проверок. Публикацию выполнять после отдельной команды владельца. Android-модуль появляется в ДЗ №2.
