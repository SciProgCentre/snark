# R0-10. Командная строка (`snark-cli`)

Функции карты: 11.5 «CLI и автоматизация», 1.3 «Шаблон журнала», 1.5 «Предпросмотр». Требования: СБ-04, НФ-01.
Новый модуль `snark-cli`, пакет `space.kscience.snark.cli`.

## Назначение

Четыре команды, которыми пользуются автор и технический редактор: создать пакет, проверить, собрать, посмотреть.
Те же команды вызываются из CI репозитория статьи и из плагина Gradle.

## Текущее состояние

CLI нет. `snark-gradle-plugin` даёт задачи `snarkMcpServer`, `snarkMcpStd`, `writeBuildDate` и помощники SFTP.
Чтобы собрать документ, сейчас нужно написать приложение Ktor, как `examples/document`.

## Решения

- `snark-cli` — JVM-приложение (`application`-дистрибутив со скриптами запуска `snark` и `snark.bat`).
  Автору нужен только JRE, Gradle не нужен. Сборка образа без установленной JVM (jlink/jpackage) — R1.
- Логика команд лежит в библиотечных функциях (`SnarkCommands`), CLI — тонкая оболочка разбора аргументов.
  Плагин Gradle получает задачи `snarkCheck`, `snarkBuild`, вызывающие те же функции.
- Разбор аргументов — библиотека Clikt (Apache 2.0).
- Команды `import` (СБ-08) и `submit` (ПР-01) — R1 и R2; в R0 не реализуются и в справке не показываются.
- Команды для агентов — `snark mcp`, `snark agent validate`, `snark agent trace-report` — и флаг `--json`
  описаны в [R0-11-agent-tools.md](R0-11-agent-tools.md). Функции `SnarkCommands` должны возвращать
  структурированный результат, а не печатать в консоль. Команды `check` и `build` вызывают их не напрямую,
  а как операции каталога через `OperationRunner` (R0-11 T1–T3): так CLI и MCP-сервер используют один путь
  и пишут один журнал событий. Поэтому задачи R0-11 T1–T3 выполняются до задач T2–T4 этой спецификации.

## Команды

### `snark init [DIR] --profile <id|path> [--id <package-id>] [--lang ru]`

Создаёт пакет из `template/` профиля (R0-03): копирует файлы, подставляет `id`, `profile`, `language`
в `document.yaml`, создаёт `.gitignore` (`build/`, `.snark/`), `.gitattributes`, `.snarkignore`.
Отказывается работать в непустом каталоге без `--force`. Печатает следующие шаги.

### `snark check [DIR] [--profile <path>] [--offline] [--report <dir>] [--format json,html]`

Читает пакет, отрисовывает документ в строгом режиме со всеми проходами, запускает каталог проверок (R0-07).
Пишет `check-report.json` и `check-report.html` в `--report` (по умолчанию `build/snark/`), в консоль —
сводку и ошибки с местом и подсказкой.

### `snark build [DIR] --format html,pdf,jats [--out <dir>] [--profile <path>] [--strict/--no-strict]`

По умолчанию строгая сборка всех трёх форматов в `build/snark/`:

```text
build/snark/
  html/index.html, figures/…, assets/…     # self-contained static article (ExportPageContext)
  article.pdf
  article.xml                               # JATS
  MANIFEST.sha256                           # canonical file list of the package (R0-02)
  build-manifest.json
```

`build-manifest.json`:

```json
{
  "schemaVersion": 1,
  "package": { "id": "…", "version": 1, "versionHash": "sha256:…" },
  "profile": { "id": "…", "version": 1 },
  "tools": { "snark": "0.3.0", "pandoc": "3.x", "pdf": "chromium-131", "mmdc": null },
  "outputs": [ { "path": "html/index.html", "sha256": "…" } ],
  "diagnostics": { "ERROR": 0, "WARNING": 2 }
}
```

Файл не содержит времени сборки. При ошибке в одном формате остальные всё равно собираются; код возврата
отражает худший результат.

### `snark preview [DIR] [--port 8080] [--profile <path>]`

Поднимает локальный сервер Ktor со статьёй, следит за файлами пакета и перезагружает страницу при изменении.

- Чтение каталога с наблюдением: `SnarkHtml.parseDirectory(path, observe = true)`.
- Сборка нестрогая; диагностика показывается панелью на странице (только в предпросмотре).
- Перезагрузка: конечная точка Server-Sent Events и небольшой встроенный скрипт, который вставляется только
  в режиме предпросмотра. Скрипт локальный.
- Целевое время от сохранения файла до обновления страницы на статье-примере — до 2 секунд при прогретом кеше
  формул; замер записать в отчёт по задаче.

### Общие параметры и коды возврата

`--verbose`, `--quiet`, `--version`, `--help`. Сообщения — на английском.

| Код | Значение |
|-----|----------|
| 0 | Успех, ошибок нет |
| 1 | Проверка или сборка выявила `ERROR` |
| 2 | Неверные аргументы |
| 3 | Внутренняя ошибка или недоступный обязательный внешний инструмент |

## API (эскиз)

```kotlin
public object SnarkCommands {
    public suspend fun init(target: Path, profile: JournalProfile, options: InitOptions): Path
    public suspend fun check(root: Path, options: CheckOptions): CheckReport
    public suspend fun build(root: Path, options: BuildOptions): BuildResult
    public suspend fun preview(root: Path, options: PreviewOptions): Job
}

/** Creates a DataForge context with all SNARK plugins needed for packages. */
public fun snarkContext(): Context     // SnarkHtml, SnarkMath, SnarkCite, SnarkCheck, PDF exporter
```

## Задачи

- **T1.** Модуль `snark-cli` с плагином `application`; `snarkContext()`; команда `--version`; дистрибутив
  `./gradlew :snark-cli:installDist` даёт запускаемый `snark`.
- **T2.** `SnarkCommands.build` для HTML: отдельный статический каталог статьи через `ExportPageContext`;
  `MANIFEST.sha256`; `build-manifest.json`. Тест двойной сборки: файлы побайтно равны.
- **T3.** Подключить PDF и JATS к `build`; выбор форматов; независимость форматов при ошибках.
- **T4.** `SnarkCommands.check` и команда `check`; вывод в консоль; коды возврата. Тест на испорченных
  пакетах из R0-07.
- **T5.** `init` из шаблона профиля. Тест: `init` → `check` → `build` на пустом каталоге проходит без ошибок
  уровня `ERROR`, кроме ожидаемых незаполненных обязательных полей (их список проверяется).
- **T6.** `preview`: сервер, наблюдение, SSE, панель диагностики. Тест: изменение файла приводит к событию
  перезагрузки.
- **T7.** Плагин Gradle: задачи `snarkCheck`, `snarkBuild` поверх `SnarkCommands`; README-шаблон плагина.
- **T8.** Шаблон CI для репозитория статьи в профиле-примере (`template/.github/workflows/snark.yml` или
  эквивалент): `snark check --offline`, `snark build`, публикация `build/snark/` как артефакта.
- **T9.** Руководство автора `docs/authoring.md` (английский и русский): установка, четыре команды, структура
  пакета, метки и ссылки, формулы, цитирование, типичные ошибки из отчёта проверки.
- **T10.** Прогон гейта G0 (см. `README.md`) скриптом `scripts/g0.sh`; результат — в `docs/specs/notes/g0.md`.

## Приёмка

- Все команды, кроме сетевых проверок, работают без сети.
- `snark build` на статье-примере создаёт HTML, PDF, JATS и оба манифеста; повторный запуск даёт те же хеши
  HTML и JATS.
- При ошибках проверки код возврата 1; при неверных аргументах — 2.
- `examples/document` можно заменить вызовом `snark preview examples/document/data/article` — страница
  совпадает по содержанию.

## Вне объёма

`snark import`, `snark submit`, установщики под ОС, автодополнение оболочки, локализация сообщений.
