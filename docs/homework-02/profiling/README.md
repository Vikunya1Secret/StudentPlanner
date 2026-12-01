# ДЗ №2. Профилирование CPU и памяти

## Условия

Android Emulator 37.3.10, Pixel 7 с Android API 36 x86_64 и аппаратным ускорением WHPX. Для двух вариантов использованы отладочные APK, один AVD, один `applicationId` и тот же файл с демонстрационным заданием. Каждая запись начиналась после запуска приложения в портретной ориентации. Четыре смены ориентации `1 → 0 → 1 → 0` с паузой по две секунды пересоздали Activity в неизменном процессе. Жизненный цикл подтверждён Logcat. После записи CPU профайлер перед дампом запускал сборку мусора через `--gc`.

Вариант «до» собран отдельно с [патчем](before.patch). Он добавляет ограниченный по времени вычислительный цикл в главный поток при `onCreate` и сохраняет ссылки на Activity в статическом списке `ProfileDemo`. Вариант «после» — штатный APK. В его DEX экспериментального класса нет. После сравнения штатный APK повторно установлен и `MainActivity` запущена на эмуляторе.

## CPU

Трассы сняты через Android Profiler CLI. Perfetto Trace Processor 55.1 применил [запрос `cpu.sql`](cpu.sql). Для оценки CPU запрос пересекает интервалы секций с интервалами планирования главного потока, измеряя отдельно время выполнения и полную длительность секции.

| Вариант и секция | Вызовы | Суммарная длительность | Время на CPU |
|---|---:|---:|---:|
| До, `ProfileDemo.busyOnCreate` | 4 | 1 800,12 мс | 1 734,41 мс |
| До, `StudentPlanner.loadAssignments` | 4 | 4,68 мс | 4,52 мс |
| После, `StudentPlanner.loadAssignments` | 4 | 3,98 мс | 3,53 мс |

В штатной трассе секции `ProfileDemo.busyOnCreate` нет. Причиной нагрузки был искусственный цикл на UI-потоке, который занимал около 450 мс при каждом пересоздании. Исправление удаляет цикл. Измерение секции хранилища относится к четырём пересозданиям с уже запущенным процессом и одним демонстрационным заданием. [CSV до](results/before-cpu.csv) · [CSV после](results/after-cpu.csv). [Android Profiler CLI](https://developer.android.com/tools/agents/android-cli/commands/profiler_systemtrace) · [Perfetto Trace Processor](https://perfetto.dev/docs/analysis/trace-processor).

## Память

Оба HPROF разобраны инструментом [InspectHeap.java](InspectHeap.java) с использованием Shark 2.14 из Android Studio. Экземпляры разделены по `Activity.mDestroyed`. При поиске сильных цепочек применены стандартные фильтры Shark для игнорируемых ссылок.

| Вариант после четырёх пересозданий и GC | Живые `MainActivity` | Уничтоженные `MainActivity` в куче |
|---|---:|---:|
| До | 1 | 4 |
| После | 1 | 0 |

В экспериментальном дампе `ProfileDemo.retained` содержит ссылки на все четыре уничтоженных экземпляра. Причина — статическая коллекция живёт столько же, сколько процесс. В штатной сборке удалены регистрация Activity и сам статический владелец. В проверенном сценарии после GC сохранился только текущий экран. [Анализ HPROF до](results/before-heap.txt) · [Анализ HPROF после](results/after-heap.txt) · [Жизненный цикл до](results/before-lifecycle.txt) · [Жизненный цикл после](results/after-lifecycle.txt). [Документация Shark](https://square.github.io/leakcanary/shark/).

## Доказательства и повторение

Сырые записи находятся в `.stage0-tools/hw2-evidence` в корне проекта. Они остаются локальными из-за размера и содержимого памяти.

| Файл | Содержимое |
|---|---|
| `after.cpu.perfetto-trace` | Системная CPU-трасса штатного APK |
| `before.cpu.perfetto-trace` | CPU-трасса с искусственным циклом |
| `after.heap.hprof` | Снимок кучи штатного APK после GC |
| `before.heap.hprof` | Снимок кучи с удерживаемыми экранами после GC |
| `before.apk` | Экспериментальный APK для повтора |

Для повтора соберите копию проекта с применённым `before.patch` в отдельном каталоге. Установите нужный APK на Pixel 7 и вызовите `capture.ps1` с `-Variant before` или `-Variant after` и с новым `-OutputDirectory`. По завершении установите штатный `app-debug.apk` из `app/build/outputs/apk/debug`.

## Скриншоты Android Studio Profiler

Владелец подключил существующие Android SDK и JDK 17 в Android Studio, подтвердил успешную синхронизацию Gradle и импортировал четыре исходные записи из `.stage0-tools/hw2-evidence` через **Past Recordings → Import recording**. Снимки сверены с результатами Perfetto и Shark.

| Снимок | Что подтверждает |
|---|---|
| [CPU до](../screenshots/cpu-before.jpg) | В **Events** видны четыре вызова `ProfileDemo.busyOnCreate`. У выделенного вызова полная длительность 450,02 мс, время на CPU 439,88 мс. В сумме Perfetto измерил 1 734,41 мс CPU на четырёх вызовах. |
| [CPU после](../screenshots/cpu-after.jpg) | На главном потоке видна `StudentPlanner.loadAssignments` внутри `MainActivity.onCreate`. У выделенного вызова полная длительность 1,24 мс, время на CPU 987 мкс. По всей трассе Perfetto нашёл четыре таких секции и не нашёл `ProfileDemo.busyOnCreate`. |
| [Куча до](../screenshots/heap-before.jpg) | В **Instance List** видны пять экземпляров Activity. Из них четыре отмечены предупреждением. В **References** видна цепочка через массив `elementData` списка и статическое поле `ProfileDemo.retained`. Проверка `mDestroyed` в HPROF подтверждает четыре уничтоженных экземпляра. |
| [Куча после](../screenshots/heap-after.jpg) | В **Instance List** один экземпляр Activity, на видимой панели `0 Leaks`. Анализ HPROF подтвердил, что после четырёх пересозданий и GC уничтоженных экземпляров не осталось. |

В строке `MainActivity` колонка **Total Count** показывает 6 до и 2 после. В обоих случаях **Instance List** включает отдельный объект `MainActivity.class`. Число экземпляров самой Activity составляет 5 до и 1 после. Вывод об освобождении относится к этому сценарию. [Импорт записей профайлера](https://developer.android.com/studio/profile) · [Просмотр дампов](https://developer.android.com/studio/profile/capture-heap-dump).
