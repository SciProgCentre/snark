# R0-06. Цитирование и список литературы (`snark-cite`)

Функция карты: 5.4. Требование: СБ-06. Новый модуль `snark-cite`, пакет `space.kscience.snark.cite`.

## Назначение

Автор хранит источники в BibTeX или CSL-JSON и ссылается на них по ключу. Движок оформляет ссылки в тексте
и список литературы по CSL-стилю журнала, одинаково в HTML, PDF и JATS.

## Текущее состояние

В статье-примере список литературы написан вручную в `references.md`: каждая запись — элемент списка с
`${label("reference", "ref-<key>")}`, ссылки в тексте — `${ref("ref-<key>")}`. Оформление записей ручное,
стиль сменить нельзя, структурных данных об источнике нет (они нужны для JATS и проверки DOI).

## Решения

- **Движок** — `citeproc-java` 3.x (чистая Java). Первая задача — проверить лицензию библиотеки и её зависимостей
  и полноту поддержки CSL на стиле ГОСТ (решение D2). Если проверка не пройдена — реализация
  `PandocCiteEngine` через `pandoc --citeproc` за тем же интерфейсом.
- **Синтаксис** — функции шаблона, как у меток: они уже непрозрачны для Markdown
  (`TemplateExpressionExtension`):
  - `${cite("peng2011")}`, `${cite("peng2011", "baker2016")}` — ссылка в тексте;
  - `${cite("peng2011", locator="с. 12")}` — с указанием места (если FreeMarker-синтаксис именованного
    аргумента неудобен — третий позиционный вариант `${citeAt("peng2011", "с. 12")}`);
  - `${bibliography()}` — место вывода списка.
  Синтаксис Pandoc `[@key]` — R1.
- **Совместимость.** Ручные списки с `${label("reference", …)}` продолжают работать. Смешивать оба способа
  в одном документе нельзя: диагностика `cite.mixed`.
- **Стиль и локаль** берутся из профиля журнала (`citation.style`, `citation.locale`). Файл стиля ГОСТ
  не хранится в ядре (лицензия CC BY-SA 3.0 у репозитория стилей CSL); в тестах — маленький собственный стиль.

## Проект

```kotlin
public class CslItem(public val key: String, public val json: JsonObject)   // CSL-JSON item

public interface BibliographySource {
    public fun items(): Map<String, CslItem>
}
public fun readBibliography(path: Path): BibliographySource      // .bib or .json by extension

public data class FormattedEntry(
    val key: String,
    val number: Int?,          // for numeric styles
    val html: String,          // formatted entry
    val item: CslItem,         // structured data for JATS and checks
)

public interface CiteEngine {
    /** @param citations clusters of keys in document order */
    public fun format(
        items: Map<String, CslItem>,
        citations: List<CitationCluster>,
        style: Path, locale: String,
    ): CiteResult                                   // in-text strings per cluster + ordered entries
}

public class CitePass(/* engine, profile */) : DocumentPass
```

Два прохода, как у перекрёстных ссылок:

1. При отрисовке `${cite(...)}` пишет пустой маркер
   `<span class="snark-cite" data-keys="peng2011 baker2016" data-locator="…"></span>`, `${bibliography()}` —
   `<section class="snark-bibliography"></section>`.
2. `CitePass` (порядок — до `MathPass`) собирает маркеры в порядке документа, вызывает `CiteEngine`, заполняет
   маркеры ссылками `<a class="snark-cite-ref" href="#ref-KEY">[3]</a>` и строит список:

```html
<section class="snark-bibliography">
  <ol>
    <li id="ref-peng2011" data-snark-counter="reference" data-snark-number="3">
      <span class="snark-bib-entry">…formatted entry…</span>
      <a class="snark-doi" href="https://doi.org/10.1126/science.1213847">https://doi.org/10.1126/science.1213847</a>
      <span class="snark-backrefs"><a href="#cite-peng2011-1">↑</a></span>
    </li>
  </ol>
</section>
```

`CitePass` дополняет `ResolvedDocument`: `bibliography: List<FormattedEntry>` (новое поле, по умолчанию пустое)
и метки `reference` в `LabelIndex`.

Диагностика: `cite.key.unknown` (`ERROR`), `cite.unused` (`INFO`, источник есть в файле, но не процитирован —
в список не попадает), `cite.bibliography.missing` (есть `cite`, нет `${bibliography()}` — список добавляется
в конец, `WARNING`), `cite.source.parse` (ошибка в `.bib` с номером строки).

## Задачи

- **T1.** Проверка D2: лицензии `citeproc-java` и транзитивных зависимостей; пробный прогон стиля ГОСТ на 10
  записях разных типов (статья, книга, глава, труды конференции, электронный ресурс, ПО). Результат — короткая
  записка `docs/specs/notes/citeproc-java.md` с решением «берём / запасной путь».
- **T2.** Модуль `snark-cite`; чтение BibTeX и CSL-JSON в `CslItem`; тесты на кириллицу, несколько авторов,
  DOI, поле `language`.
- **T3.** `CiteEngine` и реализация по итогам T1; тест на собственном числовом стиле: порядок нумерации —
  по первому упоминанию.
- **T4.** Функции шаблона `cite`, `bibliography` в `FtlDocumentProcessor` (регистрация функций — через точку
  расширения, чтобы `snark-documents` не зависел от `snark-cite`: интерфейс `TemplateFunctionProvider`
  с `@DfType`, собираемый из контекста).
- **T5.** `CitePass`: заполнение маркеров, список, обратные ссылки, DOI-ссылки, диагностика.
- **T6.** Перевести статью-пример: `references.md` → `references.bib` (74 источника), ссылки `${ref("ref-…")}` →
  `${cite("…")}`. Эталон обновить; число записей и порядок должны совпасть с прежним списком.
- **T7.** Документация и `CHANGELOG.md`.

## Приёмка

- Смена `citation.style` в профиле меняет оформление ссылок и списка без правки пакета.
- У каждой записи с DOI есть ссылка `https://doi.org/…`.
- Неизвестный ключ останавливает строгую сборку и называет фрагмент.
- Текст списка литературы (после удаления разметки) одинаков в HTML и в JATS `mixed-citation` (R0-09).
- `ResolvedDocument.bibliography` содержит структурные данные всех процитированных источников.

## Вне объёма

Синтаксис `[@key]`, импорт из Zotero, сверка с Crossref (это проверки `cite.doi.*` в R0-07), стили
«автор–год» с устранением неоднозначности (поддерживаются движком, но не входят в приёмку R0).
