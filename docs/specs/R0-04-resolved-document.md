# R0-04. Разрешённый документ, индекс меток и строгие ссылки

Функции карты: 5.2 «Перекрёстные ссылки» (в HTML уже работает), 5.1. Требования: СБ-02, СБ-03, ПК-02.
Модуль: `snark-documents`.

## Назначение

Выделить из `document()` чистую функцию, которая возвращает **разрешённый документ**: канонический HTML
с проставленными номерами и ссылками, индекс меток и диагностику. Сайт, PDF, JATS и проверки используют один
и тот же результат, поэтому номера и ссылки совпадают во всех представлениях по построению.

## Текущее состояние

- `document()` в `DocumentBuilder.kt` делает всё внутри лямбды `page { … }`: собирает фрагменты, создаёт
  `FtlDocumentProcessor`, отрисовывает `div`, вызывает `resolveReferences` и вставляет результат через `unsafe`.
  Получить HTML статьи без страницы сайта нельзя.
- `FtlDocumentProcessor` хранит номера в приватной `assignedLabels: Map<String, String>`. Вид объекта (счётчик)
  и место определения не сохраняются.
- Неизвестная ссылка: `logger.error` и текст `??`.
- Повторное использование одного ключа молча перезаписывает номер.
- Топологий две: статический сайт (`StaticSiteContext`) и сервер (`KtorSiteContext`).

## Проект

### Типы

```kotlin
package space.kscience.snark.html.document

public data class Label(
    val key: String,          // logical name, equals the element id
    val counter: String,      // "figure", "section[2]", "reference", …
    val number: String,       // "3", "2.1" as shown to the reader
    val fragment: String,     // data name of the fragment that defines it
)

public class LabelIndex(public val labels: Map<String, Label>) {
    public operator fun get(key: String): Label?
    public fun byCounter(counter: String): List<Label>   // in document order
}

public class ResolvedDocument(
    public val descriptor: DocumentDescriptor,
    public val meta: Meta,                 // effective metadata (package over profile)
    public val bodyHtml: String,           // canonical HTML of the article body, no <html>/<head>
    public val labels: LabelIndex,
    public val references: List<ReferenceUse>,   // every ${ref()} with its source fragment
    public val assets: Map<String, Data<Binary>>, // files of the document directory by relative path
    public val diagnostics: List<Diagnostic>,
)

public data class ReferenceUse(val key: String, val fragment: String)
```

`Diagnostic`, `Severity`, `Location` — как в `00-architecture.md`, объявляются в этом модуле (T1).

### Функция отрисовки

```kotlin
/**
 * Renders a document once. Does not register pages or static files.
 * @param page topology used to resolve links (static site, Ktor or export)
 */
context(page: PageContextWithData)
public suspend fun renderDocument(
    dataName: Name,
    descriptor: DocumentDescriptor,
    options: RenderOptions = RenderOptions(),
    documentBlock: DocumentBuilder.() -> Unit = {},
): ResolvedDocument

public class RenderOptions(
    public val strict: Boolean = false,             // true: unknown or duplicate keys are errors
    public val passes: List<DocumentPass> = emptyList(),
)

/** A transformation of the canonical HTML after numbering: math, citations, diagrams. */
@DfType("snark.documentPass")
public interface DocumentPass {
    public val order: Int
    public suspend fun apply(document: ResolvedDocument): ResolvedDocument
}
```

`document()` после рефакторинга: регистрирует статические файлы, внутри `page { … }` вызывает `renderDocument`
и вставляет `bodyHtml`. Заголовок, авторы, `stylesheets`, `scripts` остаются в `document()`.

Проходы (`DocumentPass`) собираются из контекста через `context.gather` и из `options.passes`, сортируются
по `order`. Формулы (R0-05) и цитирование (R0-06) подключаются как проходы и не требуют правки этого модуля.

### Контракт канонического HTML

Чтобы PDF и JATS могли понять структуру, разметка меток дополняется атрибутами данных. Внешний вид не меняется.

| Объект | Разметка |
|--------|----------|
| Метка | `<a class="snark-label" id="KEY" href="#KEY" data-snark-counter="figure" data-snark-number="3">3</a>` |
| Раздел | то же, класс `snark-section snark-label`, `data-snark-counter="section[2]"`, `data-snark-number="2.1"` |
| Ссылка | `<a class="snark-ref" href="#KEY" data-snark-counter="figure">3</a>` |
| Формула | элемент с классом `math` / `math math-block` (как сейчас) |

Правило владельца метки: помеченный объект — ближайший предок метки из списка `figure`, `table`, `pre`,
`.math-block`, `h1…h6`, `li` (для `reference`), `p` (для `definition`, `proposition` и прочих). Это правило
реализуется один раз функцией `ResolvedDocument.ownerOf(label)` на jsoup и используется PDF, JATS и проверками.

Номер раздела в `data-snark-number` — составной (`2.1`), видимый текст метки остаётся прежним.

### Строгий режим

- Неизвестный ключ в `${ref()}`: диагностика `ref.unknown` (`ERROR` в строгом режиме, `WARNING` иначе) с именем
  фрагмента; в тексте остаётся `??`.
- Повтор ключа: `label.duplicate`, `ERROR` в обоих режимах; номер берётся от первого определения.
- Ключ не соответствует `[a-z][a-z0-9-]*`: `label.format`, `WARNING`.
- Ошибка шаблона FreeMarker: `template.error` с именем фрагмента вместо записи в лог.

Сайт (`document()`, `allDocuments()`) по умолчанию нестрогий; `snark build` и `snark check` — строгие.

### Топология экспорта

```kotlin
/** Resolves links relative to a single output directory: article.html, figures/a.png. */
public class ExportPageContext(/* context, pageMeta, base path */) : PageContext
```

`resolveRef("figures/a.png")` возвращает относительный путь; `resolvePageRef` для других страниц сайта возвращает
абсолютный адрес, если в метаданных задан `site.baseUrl`, иначе выдаёт диагностику `link.external.page`.

## Задачи

- **T1.** `Diagnostic`, `Severity`, `Location`. `FtlDocumentProcessor`: собирать диагностику в список вместо
  логгера; хранить `Label` с `counter` и `fragment` (имя текущего фрагмента передаётся в процессор перед
  отрисовкой каждого фрагмента); обнаруживать повтор ключа. Обновить тест R0-01 T4.4.
- **T2.** Атрибуты `data-snark-counter`, `data-snark-number` у меток и ссылок; составной номер раздела.
  Эталон R0-01 T6 обновить отдельным коммитом (меняются только атрибуты).
- **T3.** `LabelIndex`, `ResolvedDocument`, `renderDocument`; `document()` переведён на `renderDocument`.
  Вывод страницы не меняется.
- **T4.** `DocumentPass` и сбор проходов из контекста. Тест с проходом-заглушкой, меняющим один элемент.
- **T5.** `ownerOf(label)` на jsoup; тесты на рисунок, таблицу, листинг, выключную формулу, заголовок, элемент
  списка литературы, абзац с определением.
- **T6.** `ExportPageContext`; тест соответствия трёх топологий: множества пар «ссылка → цель» равны.
- **T7.** `RenderOptions.strict`; тесты на четыре вида диагностики.
- **T8.** Документация: раздел «Resolved document» в README-шаблоне `snark-documents`; `CHANGELOG.md`.

## Приёмка

- `examples/document` выглядит как раньше; страница статьи строится через `renderDocument`.
- Для статьи-примера `labels.byCounter("figure")` возвращает 6 меток, `definition` — 13, `listing` — 10.
- В строгом режиме пакет с неизвестной ссылкой не собирается; сообщение называет ключ и фрагмент.
- Тест трёх топологий проходит.

## Вне объёма

Логические имена для абзацев и утверждений (глубокие якоря 7.2, утверждения ПК-05), сравнение версий (4.3).
