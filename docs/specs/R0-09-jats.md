# R0-09. JATS XML (`snark-jats`)

Функция карты: 5.6. Требования: СБ-01, СБ-09. Новый модуль `snark-jats`, пакет `space.kscience.snark.jats`.

## Назначение

Записать статью в JATS 1.4 (ANSI/NISO Z39.96-2024), набор тегов Journal Publishing — для архивов, агрегаторов,
депозита в Crossref и выгрузки в РИНЦ (R1). Источник — `ResolvedDocument`, манифест пакета и профиль журнала.

## Решение

Собственный писатель на Kotlin поверх `javax.xml.stream.XMLStreamWriter`: вход — канонический HTML (jsoup),
выход — XML. Внешних зависимостей нет. Pandoc для JATS не используется: он читал бы исходный Markdown
и не знал бы номеров и идентификаторов SNARK.

Принцип: **ничего не теряется молча.** Элемент HTML, для которого нет правила, даёт диагностику
`jats.unmapped` (`WARNING`) с тегом и фрагментом; его текст сохраняется в `<p>`.

## Отображение

### front

| Источник | JATS |
|----------|------|
| `profile.journal` | `journal-meta`: `journal-id`, `journal-title-group` (+ `trans-title-group`), `issn`, `publisher` |
| `id` пакета | `article-id pub-id-type="publisher-id"`; DOI — `article-id pub-id-type="doi"`, если задан в `documentMeta.doi` |
| `type` | атрибут `article-type` у `article` |
| `title` | `title-group/article-title` на основном языке; остальные — `trans-title-group xml:lang` |
| `contributors` | `contrib-group/contrib contrib-type="author"`: `name-alternatives` для двуязычного имени, `contrib-id contrib-id-type="orcid"`, `email`, `xref ref-type="aff"`, `role` со словарём CRediT; `corresp="yes"` |
| `affiliations` | `aff id="aff-N"` с `institution`, `institution-id institution-id-type="ror"` |
| `abstract` | `abstract` на основном языке; `trans-abstract xml:lang`; `plainSummary` — `abstract abstract-type="plain-language-summary"` |
| `keywords` | `kwd-group xml:lang` |
| `license` | `permissions/license` с `ali:license_ref` (URL лицензии по SPDX) |
| `declarations` | `funding-group`; заявления о конфликте, данных, коде, ИИ — `notes` / `sec` в `back` с типами по рекомендациям JATS4R |
| дата из манифеста | `pub-date`, `history` (заполняется журналом в R1) |
| `artifacts` | `back/sec sec-type="data-availability"` + `ref` с `element-citation publication-type="data"` или `"software"` |

### body

| HTML | JATS |
|------|------|
| заголовок с меткой раздела и последующее содержимое до следующего заголовка того же уровня | `sec id="KEY"` с `label` и `title`, вложенность по уровню |
| `p` | `p` |
| `em`, `strong`, `code`, `sub`, `sup` | `italic`, `bold`, `monospace`, `sub`, `sup` |
| `a` внешняя | `ext-link ext-link-type="uri" xlink:href` |
| `a.snark-ref` | `xref rid="KEY" ref-type` по счётчику: `fig`, `table`, `disp-formula`, `sec`, `bibr`, `statement`, `other` |
| `a.snark-cite-ref` | `xref ref-type="bibr" rid="ref-KEY"` |
| `figure` с меткой | `fig id="KEY"`: `label`, `caption`, `graphic xlink:href` |
| `table` с меткой | `table-wrap id="KEY"`: `label`, `caption`, `table` (модель XHTML-таблиц JATS) |
| `pre > code` с меткой | `code id="KEY"` внутри `boxed-text` с `label` и `caption`; без метки — `code` |
| `.math` строчная | `inline-formula` с `mml:math` |
| `.snark-equation` | `disp-formula id="KEY"` с `label` и `mml:math` |
| абзац с меткой `definition`, `proposition` | `statement id="KEY"` с `label`, `title`, `p` |
| `ul`, `ol`, `li` | `list list-type="bullet|order"`, `list-item` |
| `blockquote` | `disp-quote` |
| `figure.snark-diagram` | `fig` с `graphic` на SVG |
| `details.snark-diagram-source` | пропускается (исходник диаграммы есть в пакете) |

MathML переносится с префиксом `mml:`; аннотация с TeX сохраняется.

### back

`ref-list`: для каждой записи `ResolvedDocument.bibliography` — `ref id="ref-KEY"` с `label`,
`mixed-citation` (текст оформленной записи без разметки HTML) и `element-citation` из данных CSL
(`person-group`, `article-title`, `source`, `year`, `volume`, `issue`, `fpage`, `lpage`,
`pub-id pub-id-type="doi"`). Соответствие типов CSL → `publication-type`: `article-journal` → `journal`,
`book` → `book`, `chapter` → `book`, `paper-conference` → `confproc`, `webpage` → `web`, `software` → `software`,
`dataset` → `data`, прочее → `other`.

Для документов с ручным списком литературы (без `snark-cite`) — только `mixed-citation`.

## API (эскиз)

```kotlin
public class JatsOptions(
    public val graphicBase: String = "",      // prefix for graphic hrefs
    public val validate: Boolean = true,
)

public fun writeJats(
    document: ResolvedDocument,
    pkg: ResearchPackage,
    profile: JournalProfile,
    target: Path,
    options: JatsOptions = JatsOptions(),
): List<Diagnostic>

public fun validateJats(file: Path): List<Diagnostic>     // against the bundled JATS 1.4 schema
```

Вывод детерминирован: фиксированный порядок атрибутов, отступ два пробела, `UTF-8`, перевод строки `\n`.

## Задачи

- **T1.** Модуль; каркас писателя; `front` из манифеста и профиля. Тест на минимальном пакете: эталонный XML.
- **T2.** Схема JATS 1.4 Journal Publishing (с MathML 3) в ресурсах тестов и `validateJats` через
  `javax.xml.validation`. Проверить условия распространения файлов схемы NISO/NLM; если включать нельзя —
  загрузка при первом запуске в `~/.snark/schemas/` с проверкой контрольной суммы. Валидация в тестах обязательна.
- **T3.** Блочные элементы `body`: разделы с вложенностью, абзацы, списки, цитаты; диагностика `jats.unmapped`.
- **T4.** Помеченные объекты через `ownerOf`: рисунки, таблицы, листинги, определения; `xref` с типами.
- **T5.** Формулы: `inline-formula`, `disp-formula`, пространство имён `mml`.
- **T6.** `back`: список литературы из CSL, заявления, артефакты.
- **T7.** Двуязычные метаданные: `trans-title-group`, `trans-abstract`, `kwd-group xml:lang`,
  `name-alternatives`.
- **T8.** Тест соответствия на статье-примере: каждый `xref/@rid` разрешается; множество `id` помеченных
  объектов равно ключам `LabelIndex`; подписи `label` равны номерам из `LabelIndex`; текст `mixed-citation`
  равен тексту записи в HTML.
- **T9.** Документация: таблица отображения в README-шаблоне модуля; `CHANGELOG.md`.

## Приёмка

- JATS статьи-примера валиден по схеме 1.4.
- Диагностик `jats.unmapped` на статье-примере нет (или каждая обоснована в отчёте по задаче).
- Две сборки дают побайтно одинаковый XML.
- Идентификаторы элементов равны логическим именам и не зависят от порядка сборки.

## Вне объёма

Рецензии и ответы автора как `sub-article` (R2), профиль JATS для РИНЦ и депозит Crossref (R1),
JATS4R-валидатор как внешний шаг (R1).
