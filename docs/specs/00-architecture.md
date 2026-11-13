# 00. Архитектура: что есть и что строим в R0

## 1. Текущее состояние (ветка dev, 0.3.0-dev-3)

Сборка: Gradle, плагины `space.kscience.gradle.mpp` / `.jvm` (toolsVersion `0.22.1-kotlin-2.4.20`), DataForge
`0.12.0`. DataForge 0.12.0 собран под JVM 23, поэтому для сборки нужен JDK 23 или новее (см. комментарий
в корневом `build.gradle.kts`).

| Модуль | Пакет | Что делает | Ключевые объявления |
|--------|-------|------------|---------------------|
| `snark-core` | `space.kscience.snark` | Плагин `Snark`, ридеры, текстовые процессоры | `Snark`, `SnarkReader`, `TextProcessor`, `SnarkContext` |
| `snark-html` | `space.kscience.snark.html` | Разбор данных, страницы, сайты, ссылки, языки | `SnarkHtml` (`parseDirectory`, `parseMarkup`), `SiteContext`, `PageContext`, `PageFragment`, `HtmlSite`, `MarkdownReader`, `Postprocessor`, `WebPageTextProcessor`, `staticSite` |
| `snark-documents` | `space.kscience.snark.html.document` | Документ из дерева данных, нумерация, ссылки | `DocumentDescriptor`, `Author`, `DocumentFragment` (+5 подтипов), `DocumentBuilder`, `document()`, `allDocuments()`, `FtlDocumentProcessor` |
| `snark-ktor` | `space.kscience.snark.ktor`, `…snark.mcp` | Сервер Ktor, MCP-сервер дерева данных | `Route.site`, `KtorSiteContext`, `snarkMcpServer`, `snarkMcp`, `mcpStdIo` |
| `snark-pandoc` | `space.kscience.snark.pandoc` | Обёртка Pandoc с установщиком | `Pandoc.execute`, `PandocCommandBuilder`, `PandocInstaller` |
| `snark-gradle-plugin` | — | Задачи `snarkMcpServer`, `snarkMcpStd`, дистрибутив, SFTP | `SnarkGradlePlugin`, `SnarkExtension` |
| `examples/document` | `center.sciprog.snark.documents` | Сервер Ktor с документами из `data/` | `Application.renderAllDocuments` |

### Как сейчас собирается документ

1. `SnarkHtml.parseDirectory(path)` читает каталог в `DataTree<Any>`: Markdown и HTML становятся `PageFragment`,
   YAML и JSON — `Meta`, остальное — `Binary`.
2. `allDocuments()` находит элементы `Meta` с именем `…document` и для каждого вызывает `document()`.
3. `document()` регистрирует бинарные файлы каталога как статические (`site.static`) и одну страницу (`page`).
4. При отрисовке страницы фрагменты из `DocumentDescriptor.fragments` проходят через `postprocess`:
   `FtlDocumentProcessor` выполняет шаблоны FreeMarker (`${label(...)}`, `${section(...)}`, `${ref(...)}`,
   `${documentMeta...}`), `WebPageTextProcessor` разрешает `snark://` и `${resolveRef(...)}`.
5. `FtlDocumentProcessor.resolveReferences(html)` вторым проходом подставляет номера в `${ref("key")}`.

Разметка, которую выдаёт движок:

- метка: `<a class="snark-label" id="KEY" href="#KEY">N</a>`; раздел — дополнительно класс `snark-section`;
- ссылка: `<a class="snark-ref" href="#KEY">N</a>`;
- формула Markdown: элемент с классом `math` (строчная) или `math math-block` (выключная), внутри — TeX без `$`;
- рисунок из дескриптора: `<figure class="snark-figure"><img class="snark-image">…<figcaption class="snark-figure-caption">`.

### Известные дефекты

- `allDocuments` запускает `document()` из параллельных корутин; регистрация маршрутов Ktor не потокобезопасна,
  возможен `ConcurrentModificationException` и пропуск документа.
- Неизвестная метка в `${ref()}` даёт `??` и запись в лог, сборка не падает.
- Формулы (KaTeX) и диаграммы (Mermaid) рисуются в браузере, библиотеки грузятся с CDN.
- Значения front matter с `:` должны быть в кавычках.
- Тесты есть только в `snark-pandoc`.
- `RegexDocumentProcessor` остался в исходниках и нигде не используется.
- Фрагменты `markup` в `PageBasedDocumentBuilder` разбираются, но результат не добавляется; `layout` — `TODO`.

## 2. Целевая схема R0

```text
каталог пакета ──► snark-package ──► ResearchPackage (манифест, дерево, versionHash)
                         │                        │
профиль журнала ─────────┘                        ▼
                                   snark-documents: renderDocument()
                                   (шаблоны, нумерация, snark-cite, snark-math)
                                                  │
                                                  ▼
                                   ResolvedDocument  ← единственный источник для всех форматов
                                   (канонический HTML + индекс меток + библиография + диагностика)
                         ┌────────────────┬───────┴────────┬─────────────────┐
                         ▼                ▼                ▼                 ▼
                    сайт (HTML)      snark-pdf         snark-jats       snark-check
                  static / Ktor      PDF, PDF/A        JATS 1.4        отчёт JSON, HTML
                         └────────────────┴───────┬────────┴─────────────────┘
                                                  ▼
                                   snark-cli: init, check, build, preview
                                   (плагин Gradle вызывает те же команды)
```

Главное архитектурное решение: **PDF и JATS не читают исходный Markdown.** Они получают `ResolvedDocument` —
тот же HTML, который видит читатель, с уже проставленными номерами, ссылками, формулами и библиографией.
Поэтому совпадение номеров и ссылок между форматами (СБ-02) обеспечено конструкцией, а не проверками.

### Новые модули

| Модуль | Зависит от | Внешние зависимости (допустимые) |
|--------|-----------|-----------------------------------|
| `snark-package` | `snark-html` | — |
| `snark-math` | `snark-documents`, `snark-pandoc` | — |
| `snark-cite` | `snark-documents` | `de.undercouch:citeproc-java` 3.x (после проверки лицензии, D2), парсер BibTeX из его состава |
| `snark-check` | `snark-package`, `snark-documents`, `snark-cite` | `io.ktor:ktor-client-cio` для Crossref |
| `snark-pdf` | `snark-documents` | внешний процесс (D1) |
| `snark-jats` | `snark-documents`, `snark-package`, `snark-cite` | только JDK (`javax.xml`) |
| `snark-cli` | все перечисленные, `snark-ktor` | `com.github.ajalt.clikt:clikt` |
| `snark-agents` | `snark-package`, `snark-documents`, `snark-check` | Kotlin MCP SDK (уже используется в `snark-ktor`) |

Мультиагентная архитектура описана отдельно: [01-concept.md](01-concept.md). Она задаёт порядок
проектирования для всей платформы: **сначала операция над исследовательским объектом, затем её оболочки**.
Исследовательский объект (пакет на конкретной версии, с адресуемыми узлами) — общий предмет работы людей
и агентов; статья в HTML, PDF и JATS — одна из его проекций наравне с машинным слоем и агентом статьи.
Следствия для R0:

- любая возможность оформляется как операция каталога (R0-11) с типами входа и выхода; CLI, плагин Gradle
  и MCP-сервер пакета порождаются из каталога;
- каждый узел объекта имеет адрес `snark://<journal>/<package-id>@<versionHash>#<key>`;
- каждая выполненная операция оставляет событие в журнале, одинаково для человека и агента.

Схема из раздела 2 остаётся верной как конвейер построения проекций; каталог операций и журнал событий —
слой над ней.

Для обхода канонического HTML (формулы, JATS, проверки) разрешена зависимость `org.jsoup:jsoup` (MIT)
в `snark-documents`.

### Шаблон нового модуля

`snark-<name>/build.gradle.kts`:

```kotlin
plugins {
    id("space.kscience.gradle.mpp")
    `maven-publish`
}

kscience {
    jvm()
    useSerialization()
    jvmMain {
        api(projects.snarkDocuments)
    }
    jvmTest {
        implementation(kotlin("test"))
    }
}

readme {
    maturity = space.kscience.gradle.Maturity.EXPERIMENTAL
}
```

Дополнительно: строка в `include(...)` файла `settings.gradle.kts`; `docs/README-TEMPLATE.md` по образцу
`snark-documents/docs/README-TEMPLATE.md`; исходники в `src/jvmMain/kotlin/space/kscience/snark/<name>/`;
версии библиотек — в `gradle/libs.versions.toml`.

Расширяемые точки оформляются как плагины DataForge: интерфейс с `@DfType("snark.<kind>")`, реализации
отдаются из `content(target)` плагина и собираются через `context.gather` — так же, как `SnarkReader`
и `TextProcessor` в `snark-core`.

## 3. Сквозные соглашения

### Идентификаторы

- **Логическое имя** (ключ метки) — строка `[a-z][a-z0-9-]*`, уникальная в документе: `fig-tree`, `sec-model`,
  `def-content-tree`, `ref-peng2011`. Оно же — `id` в HTML и `id` в JATS; не меняется между версиями (ПК-02).
- **Счётчик** определяет вид объекта: `section[1..n]`, `figure`, `table`, `listing`, `equation`, `definition`,
  `proposition`, `reference`. Профиль журнала может добавить свои.

### Диагностика

Все модули сообщают о проблемах одной структурой (определяется в `snark-documents`, задача R0-04 T1):

```kotlin
public enum class Severity { ERROR, WARNING, INFO, NOT_RUN }

public data class Diagnostic(
    val code: String,          // "ref.unknown", "math.render", "cite.key.unknown"
    val severity: Severity,
    val message: String,       // English, one sentence
    val location: Location?,   // fragment name in the data tree, optional line
    val hint: String? = null,  // how to fix
)

public data class Location(val fragment: String, val line: Int? = null)
```

Сборка в строгом режиме завершается ошибкой при любом `ERROR`. Предпросмотр (`snark preview`) не падает
и показывает диагностику на странице.

### Детерминизм (СБ-04, НФ-01)

- Выходные файлы не содержат времени сборки. Дата берётся из манифеста пакета или из `SOURCE_DATE_EPOCH`.
- Коллекции, попадающие в вывод, сортируются явно.
- Кеши (`.snark/cache/`) адресуются хешем входа и версией инструмента; содержимое кеша не влияет на результат.
- `snark build` пишет `build-manifest.json`: `versionHash` пакета, версии SNARK и внешних инструментов,
  SHA-256 каждого выходного файла.

### Топологии (СБ-03)

Адреса вычисляет `PageContext.resolveRef` / `resolvePageRef`. В R0 добавляется третья топология —
«экспорт в один каталог» (`ExportPageContext`, R0-04): относительные ссылки от файла статьи. Тест соответствия
сравнивает множество пар «ключ ссылки → ключ цели» между топологиями.

### Тестовые данные

- `examples/document/data/article` — основная контрольная статья (417 формул, 5 диаграмм, 74 источника).
- `examples/document/data/simple`, `loremIpsum` — минимальные.
- Для каждого нового модуля — собственный маленький пакет в `src/jvmTest/resources/<name>/`.
- Эталонные файлы (golden) хранятся в `src/jvmTest/resources/golden/`; обновление — флагом
  `-Dsnark.updateGolden=true`, только осознанно и отдельным коммитом.

## 4. Что не входит в R0

Подача, рецензирование, роли, хранилище состояния, DOI, РИНЦ, поиск, MCP-сервер читателя, ИИ-контур, оплата,
мультижурнальность как функция. Краткие постановки — в [R1-R3-backlog.md](R1-R3-backlog.md).
