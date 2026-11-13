# R0-02. Пакет статьи (`snark-package`)

Функция карты: 1.1. Требования: ПК-01, ПК-02, ПК-04, ПК-09, ПК-10; поля под ПК-05, ПК-07 закладываются
необязательными. Новый модуль `snark-package`, пакет `space.kscience.snark.pkg`.

## Назначение

Пакет статьи — каталог с манифестом, текстом, рисунками, библиографией и ссылками на код и данные. Модуль читает
манифест, проверяет его структуру и вычисляет хеш версии. Существующие документы без новых полей продолжают
собираться.

## Текущее состояние

`DocumentDescriptor` (`snark-documents`) читается из `document.yaml` (или другого формата `Meta`) и содержит
`route`, `title`, `documentMeta`, `authors` (`name`, `affiliation`), `stylesheets`, `scripts`, `fragments`.
Хеширования содержимого нет.

## Решения

- **Один файл манифеста.** Манифест пакета — тот же `document.yaml`, расширенный новыми ключами верхнего уровня.
  `PackageDescriptor` читает тот же `Meta`, что и `DocumentDescriptor`; оба взгляда сосуществуют.
- **`authors` — синоним `contributors`.** Если заданы оба, используется `contributors`, а `snark check` выдаёт
  предупреждение.
- **Двуязычные поля** задаются строкой (один язык) или узлом `{ ru: …, en: … }`. Для чтения использовать
  существующий `LocalizedString` из `snark-html` (`space.kscience.snark.html.language`), если он подходит;
  иначе — собственный тип `LocalizedText`, решение зафиксировать в отчёте по T1.
- **Хеш версии** считается по файлам каталога, а не по разобранному дереву: так он проверяем обычными утилитами.

## Формат манифеста

```yaml
# document.yaml
id: snark-2026-0001                 # required: [a-z0-9-]+, unique within the journal
version: 1                          # integer, increases with each submitted version
license: CC-BY-4.0                  # SPDX identifier
profile: snark-journal-se           # journal profile id (R0-03)
language: ru                        # main language; others via localized fields
type: research-article              # article type from the profile

title: { ru: "…", en: "…" }
abstract: { ru: "…", en: "…" }
keywords: { ru: ["…"], en: ["…"] }
plainSummary: { ru: "…" }           # optional, СБ-11

contributors:
  - name: { ru: "Иванов И. И.", en: "Ivanov I. I." }
    orcid: "0000-0000-0000-0000"    # optional: absence is a warning, not an error
    email: author@example.org
    corresponding: true
    roles: [conceptualization, software, writing-original-draft]   # CRediT
    affiliations:
      - name: { ru: "…", en: "…" }
        ror: "https://ror.org/…"
    spin: "1234-5678"               # РИНЦ, ПК-10

artifacts:                          # ПК-04: immutable references only
  - kind: code                      # code | data | other
    ref: "https://github.com/org/repo/tree/0123abc…"   # commit hash or DOI
    license: Apache-2.0
    description: "…"
  - kind: data
    ref: "doi:10.5281/zenodo.0000000"

declarations:                       # function 2.5
  ai: { used: true, statement: "…" }
  conflicts: "…"
  funding: "…"
  dataAvailability: "…"
  codeAvailability: "…"

bibliography: references.bib        # BibTeX or CSL-JSON (R0-06)

rinc: { udc: "004.4", edn: null }   # ПК-10

previous:                           # ПК-09: link to the previous version
  hash: "sha256:…"
  reason: "Revision after review"

# existing keys keep working
route: article
stylesheets: [assets/style.css]
scripts: [assets/script.js]
documentMeta: { year: 2026 }
fragments:
  - { type: data, name: summary }
```

Обязательны только `id` и хотя бы один фрагмент. Обязательность остальных полей задаёт профиль журнала (R0-03)
и проверяет `snark-check` (R0-07), а не этот модуль.

## API (эскиз)

```kotlin
package space.kscience.snark.pkg

public class Affiliation : Scheme() { /* name, ror */ }

public class Contributor : Scheme() {
    public var name: LocalizedText            // required
    public var orcid: String?
    public var email: String?
    public var corresponding: Boolean
    public var roles: List<String>
    public var affiliations: List<Affiliation>
    public var spin: String?
    public companion object : SchemeSpec<Contributor>(::Contributor)
}

public class Artifact : Scheme() { /* kind, ref, license, description */ }

public class PackageDescriptor : Scheme() {
    public var id: String                      // error if absent
    public var version: Int                    // default 1
    public var license: String?
    public var profile: String?
    public var language: String?
    public var type: String?
    public var title: LocalizedText?
    public var abstract: LocalizedText?
    public var contributors: List<Contributor> // falls back to `authors`
    public var artifacts: List<Artifact>
    public var declarations: Meta?
    public var bibliography: String?
    public companion object : SchemeSpec<PackageDescriptor>(::PackageDescriptor)
}

public interface ResearchPackage {
    public val root: Path
    public val descriptor: PackageDescriptor
    public val document: DocumentDescriptor     // same Meta, document view
    public val content: DataTree<Any>           // parsed tree of the package directory
    public val versionHash: String              // "sha256:<hex>"
    public val files: List<PackageFile>         // sorted by path
}

public data class PackageFile(val path: String, val sha256: String, val size: Long)

public fun SnarkHtml.readPackage(root: Path): ResearchPackage
```

## Хеш версии

1. Обойти каталог пакета рекурсивно. Исключить: `.git/`, `.snark/`, `build/`, файлы из `.snarkignore`
   (синтаксис — простые glob-шаблоны, по строке на шаблон).
2. Для каждого файла: относительный путь с разделителем `/` в NFC и SHA-256 байтов файла.
3. Отсортировать по пути побайтно (UTF-8).
4. Канонический список: строки `<sha256-hex>  <path>\n` (два пробела, как у `sha256sum`).
5. `versionHash = "sha256:" + SHA-256(канонический список)`.

Окончания строк не нормализуются. `snark init` (R0-10) кладёт в пакет `.gitattributes` с `* text=auto eol=lf`.

Канонический список сохраняется сборкой как `MANIFEST.sha256` рядом с выходными файлами: любой может проверить
его командой `sha256sum -c`.

## Задачи

- **T1.** Модуль `snark-package` по шаблону из `00-architecture.md`; `LocalizedText` (или использование
  `LocalizedString`), `Affiliation`, `Contributor`, `Artifact`, `PackageDescriptor`. Тесты чтения полного манифеста
  и манифеста старого образца (`examples/document/data/article/document.yaml`).
- **T2.** Обход файлов, `.snarkignore`, `PackageFile`, `versionHash`. Тесты: изменение одного байта меняет хеш;
  порядок обхода не влияет; исключённые каталоги не влияют; одинаковый результат на путях с кириллицей.
- **T3.** `SnarkHtml.readPackage(root)`: собирает `ResearchPackage`, читая дерево через `parseDirectory`.
  Ошибка с понятным сообщением, если нет файла `document.*` или нет `id`.
- **T4.** Перевести `examples/document/data/article/document.yaml` на новый формат (добавить `id`, `license`,
  `language`, `contributors`, `declarations`), не меняя вывод страницы.
- **T5.** Документация: `snark-package/docs/README-TEMPLATE.md` с полным описанием формата; ссылка из корневого
  `docs/README-TEMPLATE.md`; запись в `CHANGELOG.md`.

## Приёмка

- Манифест старого образца читается; `examples/document` собирается без изменений вывода.
- Тесты T2 проходят на Linux и Windows (пути с `\`).
- Отсутствие `orcid` не является ошибкой чтения.
- `versionHash` примера статьи зафиксирован в тесте и не меняется от запуска к запуску.

## Вне объёма

Утверждения (`claims`, ПК-05), провенанс (ПК-07), типы публикаций кроме статьи (ПК-06) — R3.
Каталог `agent/` пакета (`prompts/`, `tools.yaml`) и ключ манифеста `agentAvailability` зарезервированы под
статью-агента (12.9, см. `01-concept.md`, раздел 10.9): в R0 они входят в хеш версии как обычные файлы
и не обрабатываются. Эти поля могут
присутствовать в манифесте: неизвестные ключи не являются ошибкой.

## Открытые вопросы

- Нужен ли отдельный файл `package.yaml` вместо расширения `document.yaml`. Принято «один файл»; пересмотреть,
  если в одном каталоге понадобится несколько документов.
- Формат идентификатора `id` у журнала-партнёра (D6).
