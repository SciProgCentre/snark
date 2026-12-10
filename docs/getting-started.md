<!-- LLM generated code: the getting-started instruction of the platform (after release R0) -->
# SNARK Journal: как запустить платформу и работать с ней

Это инструкция для всех, кто начинает работать с платформой после релиза R0: автора статьи, редакции журнала,
разработчика агента и разработчика самой платформы. Подробности разметки статьи — в
[руководстве автора](authoring.ru.md), подключение ИИ-агентов — в [руководстве по агентам](agents.md) (на
английском), устройство кода и правила разработки — в [руководстве разработчика](developing.md) (на английском),
карта ветки `journal` — в [обзоре ветки](journal.md).

## 1. Что такое платформа

SNARK Journal — набор инструментов научного журнала, в котором авторы, редакция и ИИ-агенты работают с одним
**исследовательским объектом** — пакетом статьи.

- **Пакет** — каталог статьи: манифест `document.yaml`, текст во фрагментах Markdown, рисунки, список литературы,
  заявления. Версия пакета — хеш списка его файлов (`sha256:…`).
- **Профиль журнала** — каталог, в котором журнал описывает себя: обязательные поля, нумерацию и подписи, стиль
  цитирования, оформление, проверки, шаблон новой статьи, редакционные процессы. Код платформы для журнала не меняется.
- **Операции** — всё, что можно сделать с пакетом: прочитать узел, проверить, собрать. Команды CLI, задачи Gradle и
  инструменты MCP для агентов вызывают одни и те же операции, и каждый вызов записывается в журнал событий.
- **Форматы** — из одного отрисованного документа собираются статическая HTML-статья, PDF для чтения и JATS 1.4 XML;
  номера и ссылки во всех форматах совпадают, повторная сборка даёт те же байты.

Основной инструмент — команда `snark`:

| Команда | Для чего |
|---------|----------|
| `snark init` | создать пакет статьи по шаблону журнала |
| `snark preview` | смотреть статью в браузере во время работы |
| `snark check` | проверить статью на требования журнала |
| `snark build` | собрать HTML, PDF и JATS |
| `snark mcp` | открыть пакет ИИ-агенту по протоколу MCP |
| `snark agent validate`, `snark agent trace-report` | проверить манифест агента, посчитать метрики трассы |
| `snark graph`, `snark impact`, `snark basis` | граф статьи; что заденет правка; на чём стоит узел |
| `snark compare` | что изменилось против прошлой версии и класс правки |

## 2. Установка

### 2.1. Что нужно

| Компонент | Зачем | Обязателен |
|-----------|-------|------------|
| Java 23 или новее | работа `snark` и сборка платформы | да |
| Git | получить исходники платформы | да |
| Pandoc 3 | формулы в MathML | нет: скачивается сам при первой формуле |
| Chrome, Chromium или Edge | PDF | только для PDF |
| Node.js и mermaid-cli (`mmdc`) | рисовать новые диаграммы Mermaid | только для новых диаграмм |

### 2.2. Сборка `snark`

Готового дистрибутива пока нет, команда собирается из репозитория:

```shell
git clone https://git.sciprog.center/SPC/snark.git
cd snark
git checkout journal
./gradlew :snark-cli:installDist
```

Готовая команда лежит в `snark-cli/build/install/snark/bin/`: `snark` для Linux, macOS и Git Bash, `snark.bat` для
командной строки Windows. Добавьте этот каталог в `PATH` и проверьте:

```shell
snark --version          # snark version 0.3.0-dev-4
snark --help
```

После обновления исходников (`git pull`) снова выполните `./gradlew :snark-cli:installDist`.

### 2.3. Внешние инструменты

- **Pandoc.** Если `pandoc` есть в `PATH`, используется он. Иначе при первой статье с формулами `snark` скачивает
  Pandoc в `~/.snark/tools/pandoc`. Каталог `~/.snark` меняется переменной `SNARK_HOME`. Для работы без сети
  установите Pandoc заранее или один раз соберите статью с формулами при доступной сети.
- **Браузер для PDF.** Chrome, Chromium или Edge находятся сами — в `PATH` и в обычных местах установки. Другой
  браузер задаётся переменной `SNARK_CHROMIUM=<путь к исполняемому файлу>`. Без браузера `snark build` сообщает
  `pdf.engine.missing` и завершается с кодом 3; соберите без PDF: `--format html,jats`.
- **mermaid-cli.** `npm install -g @mermaid-js/mermaid-cli`. Если Puppeteer не может запустить свой Chrome (так бывает
  на Windows с контролем приложений), укажите установленный браузер:
  `PUPPETEER_EXECUTABLE_PATH="C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe"`. Без `mmdc` используются
  уже нарисованные диаграммы из `figures/generated/` пакета.

## 3. Быстрый старт: первая статья за пять минут

Профиль журнала-примера лежит в репозитории: `examples/profiles/snark-journal-se`.

```shell
# 1. создать пакет
snark init my-article --profile examples/profiles/snark-journal-se --lang ru

# 2. открыть предпросмотр (остановить — Ctrl+C) и править файлы в my-article/
snark preview my-article --profile examples/profiles/snark-journal-se
#    страница: http://127.0.0.1:8080/ — обновляется сама при каждом сохранении

# 3. проверить
snark check my-article --offline --profile examples/profiles/snark-journal-se

# 4. собрать
snark build my-article --profile examples/profiles/snark-journal-se
#    результат: my-article/build/snark/
```

`--profile` нужен, пока пакет лежит вне репозитория SNARK: пакет ищет профиль по своему полю `profile` в каталоге
`profiles/<id>` рядом с собой или выше, затем в `~/.snark/profiles/<id>`. Скопируйте профиль журнала в
`~/.snark/profiles/snark-journal-se` — и флаг станет не нужен.

## 4. Работа автора

### 4.1. Пакет

```text
my-article/
  document.yaml        # манифест: id, журнал, язык, название, аннотация, ключевые слова, авторы, заявления,
                       # список литературы и перечень фрагментов
  summary.md           # фрагменты текста
  sections/intro.md
  figures/             # изображения; figures/generated/ — нарисованные диаграммы (коммитить)
  references.bib       # источники: BibTeX или CSL-JSON
  .snarkignore         # что не входит в статью: черновики, временные файлы, .github/
  .gitignore           # build/ и .snark/ не коммитятся
  .github/workflows/   # CI-сборка статьи (см. раздел 8)
  build/, .snark/      # результаты и кеши — не править
```

Порядок текста задаёт список `fragments` в `document.yaml`; файл во вложенном каталоге называется через точку
(`sections.intro`). Все поля, которые требует журнал, перечислены в его профиле (`required`); шаблон заполняет их
заглушками — замените их своими значениями.

### 4.2. Разметка

Номера рисунков, таблиц, формул и разделов не пишутся вручную:

```markdown
## ${section(1, "sec-method")} Метод

**${caption("definition", "def-tree")}.** Дерево контента — это …

См. определение ${ref("def-tree")}, рисунок ${ref("fig-plot")} и уравнение ${ref("eq-energy")}.

$$
E = mc^2 \tag{${label("equation", "eq-energy")}}
$$

<figure>
<img src="${documentRef("figures/plot.png")}" alt="Рост дерева">
<figcaption>${caption("figure", "fig-plot")}. Рост дерева.</figcaption>
</figure>

Источник ${cite("peng2011")}, страница ${citeAt("peng2011", "с. 12")}.

${bibliography()}
```

Таблицы с подписью пишутся как `<figure class="table">` с `<figcaption>` и таблицей Markdown внутри; диаграммы — блоком
кода `mermaid`. Полный перечень — в [руководстве автора](authoring.ru.md).

### 4.3. Рабочий цикл

1. `snark preview` — пишете текст, страница обновляется примерно за секунду, панель в углу показывает проблемы.
2. `snark check --offline` — перед коммитом; без `--offline` проверка ещё и сверяет DOI с Crossref, ищет отозванные
   статьи и проверяет внешние ссылки (нужна сеть).
3. `snark build` — когда статья готова к отправке.
4. Коммитите исходники и `figures/generated/`; `build/` и `.snark/` не коммитятся.

### 4.4. Отчёт проверки

`snark check` пишет `build/snark/check-report.json` и `build/snark/check-report.html` (другой каталог — `--report`).
HTML-отчёт можно открыть в браузере или отправить одним файлом: проблемы сгруппированы, у каждой есть место и
подсказка. В консоль выводятся ошибки и предупреждения; `--verbose` добавляет остальные результаты. В отчёте указан
уровень воспроизводимости (`U0`, `U1` или `none`) — он зависит от манифеста, заявлений и артефактов.

Что значит код и как исправить — в таблице руководства автора; ИИ-агент получает то же через инструмент
`explain_diagnostic`.

### 4.5. Сборка

```text
build/snark/
  html/index.html, figures/…, theme/…   # статическая статья: читается без сервера, JavaScript и сети
  article.pdf                           # PDF для чтения
  article.xml                           # JATS 1.4 Journal Publishing
  MANIFEST.sha256                       # список файлов версии пакета (проверяется sha256sum -c)
  build-manifest.json                   # пакет, профиль, версии инструментов, хеши файлов, число проблем,
                                        # попадания и промахи кеша формул (`cache.math`)
```

- Форматы: `--format html,pdf,jats` (по умолчанию все). Каталог: `--out <каталог>`.
- По умолчанию сборка строгая: ссылка на несуществующую метку — ошибка. `--no-strict` делает её предупреждением.
- Ошибка в одном формате не мешает остальным; код возврата отражает худший результат.
- Две сборки одного пакета теми же инструментами дают одинаковые файлы: в выходе нет времени сборки.

### 4.6. Коды возврата и машинный вывод

| Код | Значение |
|-----|----------|
| 0 | успех, ошибок нет |
| 1 | найдены ошибки |
| 2 | неверные аргументы (или каталог не является пакетом) |
| 3 | внутренняя ошибка или нет обязательного инструмента |

`init`, `check` и `build` принимают `--json`: в stdout — один JSON-документ (схемы в `docs/schemas/`), сообщения — в
stderr. Общие флаги пишутся перед командой: `snark --quiet build …`.

## 5. Работа редакции: профиль журнала

### 5.1. Устройство профиля

```text
profiles/my-journal/
  profile.yaml          # id, version, журнал (название, ISSN, издатель), required, numbering, citation, theme,
                        # checks, process
  theme/article.css     # оформление страницы
  theme/print.css       # оформление PDF
  theme/mermaid.json    # тема диаграмм
  csl/…                 # стиль цитирования CSL и локаль
  template/             # шаблон новой статьи для snark init (вместе с .github/workflows/snark.yml)
```

Начните с копии `examples/profiles/snark-journal-se` и поменяйте:

- `id` и `journal` — идентификатор, название, ISSN (без ISSN JATS не проходит схему), издателя;
- `required` — какие поля манифеста статья обязана заполнить (`title.en`, `abstract.ru`, `declarations.conflicts`, …);
- `numbering` — подписи и формат номеров: `figure: { prefix: { ru: "Рисунок", en: "Figure" } }`,
  `equation: { format: "({n})" }`;
- `citation` — файл стиля CSL и локали;
- `theme` — таблицы стилей страницы и печати;
- `checks` — серьёзность и параметры проверок: `"cite.selfcitation": { severity: warning, maxShare: 0.3 }`;
- `process` — редакционные процессы (состояния, переходы, роли, сроки). В R0 они только описываются и
  проверяются, исполнение — в R2.

### 5.2. Где профиль ищется

1. каталог из `--profile`;
2. `profiles/<id>` рядом с пакетом или в любом каталоге выше;
3. `~/.snark/profiles/<id>`;
4. встроенный профиль по умолчанию — с предупреждением `profile.notFound`.

### 5.3. Проверка присланной статьи

```shell
snark check article/ --profile profiles/my-journal          # с сетью: DOI, отзывы, ссылки
snark build article/ --profile profiles/my-journal --json > build.json
```

Отчёт проверки и манифест сборки содержат хеш версии пакета: по нему видно, какая именно версия проверена и собрана.

## 6. ИИ-агенты

### 6.1. Подключение

Пакет открывается агенту командой `snark mcp <каталог>` (протокол MCP поверх stdio). Конфигурация клиента в общем
виде:

```json
{ "mcpServers": { "article": { "command": "snark", "args": ["mcp", "/путь/к/статье"] } } }
```

`--http <порт>` открывает сервер на `http://127.0.0.1:<порт>/mcp` для локальных клиентов; `--profile` и `--events`
работают как у остальных команд.

### 6.2. Что доступно агенту

- Инструменты: `package_info`, `list_objects`, `get_object`, `find_references`, `get_graph`,
  `find_impact`, `find_basis`, `compare_versions`, `get_bibliography`, `profile_requirements`, `check`, `explain_diagnostic`, `build`,
  `event_append`.
- Ресурсы: манифест, фрагменты, метки, последний отчёт проверки.
- Подсказки (prompts): `prepare-for-submission` и `fix-diagnostic`.
- Права агента: чтение, проверка, сборка. Инструментов правки исходников нет: агент (или автор) правит файлы сам,
  сервер видит новую версию.
- Текст рукописи всегда приходит как `{ "content": …, "untrusted": true }`: это данные, а не инструкции. Пакет
  `benchmarks/packages/12-injection` показывает зачем.

### 6.3. Журнал событий и трасса

Каждый вызов из CLI, Gradle или MCP пишется в `.snark/events.jsonl` пакета: кто, что, над какой версией, с каким
итогом. Агент добавляет свои утверждения и результаты через `event_append`. Метрики трассы:

```shell
snark agent trace-report my-article/.snark/events.jsonl
```

— доля утверждений, привязанных к узлам статьи, доля утверждений с замкнутыми доказательствами, время до
результата, действия людей.

### 6.4. Манифест агента

Сторонний агент описывается файлом `agent.yaml` (формат `snark.agent/v0`, схема `docs/schemas/agent.schema.json`):
роли, запрашиваемые права, ответственный человек, подключение, модель, ограничения. Примеры — `examples/agents/`.

```shell
snark agent validate examples/agents/review-board/agent.yaml
```

В R0 манифест только проверяется; запуск агентов платформой — R1.

## 7. Gradle

Репозиторию статьи достаточно плагина:

```kotlin
plugins {
    id("space.kscience.snark") version "<версия>"
}

snark {
    packageDirectory = file(".")
    // profileDirectory = file("profiles/my-journal")
    // buildFormats = listOf("html", "jats"); checkOffline = true; failOnErrors = true
}
```

```shell
./gradlew snarkCheck snarkBuild
./gradlew -q --console=plain snarkPackageMcp      # сервер MCP пакета по stdio
```

Задачи вызывают те же операции, что `snark check` и `snark build`, и при ошибках пакета завершают сборку с ошибкой.

## 8. CI репозитория статьи

`snark init` кладёт в пакет `.github/workflows/snark.yml` (GitHub Actions; Gitea и Forgejo читают этот же каталог,
там используйте `actions/upload-artifact@v3`). На каждый push workflow собирает `snark` из репозитория SNARK,
выполняет `snark check . --offline` и `snark build .` и сохраняет `build/snark/` как артефакт `article`.

Переменные репозитория: `SNARK_REF` (ветка или тег SNARK, по умолчанию `journal`), `SNARK_PROFILE_DIR` (профиль
внутри клона SNARK), `SNARK_FORMATS` (по умолчанию `html,pdf,jats`). Репозиторий SNARK должен быть доступен раннеру
без авторизации, иначе шагу клонирования нужен токен.

## 9. Сайт журнала

Все статьи каталога данных можно отдать как сайт на Ktor — так устроен пример `examples/document`:

```shell
./gradlew :examples:document:runJvm
# http://localhost:8080/article — статья-пример с оформлением журнала
```

Пример читает пакеты из `examples/document/data`, профиль — из `examples/profiles`. Свой сайт строится так же:
`snarkApplication` с `allPackageDocuments(...)` в `HtmlSite` (см. модули `snark-ktor` и `snark-package`).

## 10. Разработка платформы

### 10.1. Сборка и тесты

```shell
./gradlew check --offline
```

Тесты, которым нужны внешние инструменты (Pandoc, браузер, сеть), помечены `external` и пропускаются, если
инструмента нет. Чтобы прошли тесты PDF, должен находиться браузер; для диаграмм на Windows задайте
`PUPPETEER_EXECUTABLE_PATH`.

### 10.2. Гейт G0

```shell
scripts/g0.sh            # Git Bash или Linux; нужны node и perl
```

Скрипт собирает и проверяет три статьи (пример, `examples/packages/cache-note`, `examples/packages/trace-review`)
по восьми условиям релиза R0 и пишет таблицу в `build/g0/result.md`. Результат последнего прогона —
`docs/specs/notes/g0.md`.

### 10.3. Где что лежит

| Место | Что там |
|-------|---------|
| `snark-*/` | модули: `snark-documents` (документ и нумерация), `snark-package` (пакет, профиль), `snark-cite`, `snark-math`, `snark-check`, `snark-pdf`, `snark-jats`, `snark-agents` (операции, MCP, сборка, предпросмотр), `snark-cli`, `snark-gradle-plugin` |
| `<модуль>/README.md` | описание модуля; генерируется из `<модуль>/docs/README-TEMPLATE.md` — правьте шаблон |
| `docs/specs/` | спецификации релизов (R0, бэклог R1–R3) |
| `docs/specs/notes/progress.md` | отчёты по задачам, решения владельца, найденные проблемы |
| `docs/schemas/` | JSON-схемы: вывод `--json`, манифест агента, события, процессы |
| `examples/` | статья-пример, пакеты-примеры (среди них статья для MDPI Technologies, `packages/snark-model`), профили журналов (`snark-journal-se`, `mdpi-technologies`), манифесты агентов |
| `benchmarks/` | пакеты с известными дефектами и `defects.yaml` |
| `CHANGELOG.md` | изменения |

Подробно — в [руководстве разработчика](developing.md). Правила разработки — в `AGENTS.md`: одна задача спецификации за раз, отчёт в `progress.md`, детерминированные
выходы, сборка без сети, новые возможности — как операции каталога.

## 11. Частые проблемы

| Симптом | Причина и решение |
|---------|-------------------|
| `warning profile.notFound` | пакет не нашёл профиль: передайте `--profile` или положите профиль в `~/.snark/profiles/<id>` |
| `pdf.engine.missing`, код 3 | нет браузера: установите Chrome/Edge, задайте `SNARK_CHROMIUM` или соберите `--format html,jats` |
| формулы остались в TeX, `math.render` | Pandoc не найден и не скачан (нет сети): установите Pandoc или задайте `SNARK_HOME` с ним |
| `diagram.missing` | для диаграммы нет SVG и нет `mmdc`: соберите один раз с mermaid-cli и закоммитьте `figures/generated/` |
| `mmdc` не запускается на Windows | Puppeteer не может запустить свой Chrome: задайте `PUPPETEER_EXECUTABLE_PATH` на Edge |
| первая сборка долгая | формулы отрисовываются в первый раз; следующие сборки берут их из `.snark/cache` |
| строки `SLF4J(W): No SLF4J providers…` | безвредное предупреждение журналирования, на результат не влияет |
| `No package manifest in '…'` или `has no id`, код 2 | в каталоге нет `document.yaml` или в нём нет поля `id` |
| PDF или JATS не обновились после ошибки формата | старый файл формата удаляется при ошибке; смотрите сообщение `build.failed` |
| сервер `snark mcp` не отвечает клиенту | в режиме stdio stdout занят протоколом: сообщения ищите в stderr; проверьте путь к пакету в конфигурации клиента |
