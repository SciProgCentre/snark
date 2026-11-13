# R0-03. Профиль журнала и шаблон пакета

Функции карты: 9.2 «Профиль журнала», 1.3 «Шаблон журнала»; задел под 11.4 «Мультижурнальность и white-label»
(перенесена в R2). Требования: ПК-03, СБ-07. Модуль: `snark-package`.

## Назначение

Всё, чем один журнал отличается от другого, лежит в одном версионируемом каталоге — профиле журнала: обязательные
поля, правила нумерации, стиль цитирования, оформление, настройки проверок, шаблон нового пакета. Профиль
подключается слоем метаданных, а не копированием исходников.

Профиль — единица white-label: тот же движок с другим профилем — это другой журнал. Поэтому с первого дня
профиль передаётся явно и нигде не хранится глобально.

## Текущее состояние

Профиля нет. Оформление статьи задано в `examples/document` (`main.kt` и `data/article/assets`). Слои метаданных
DataForge (`Laminate`) уже используются для страниц и сайта.

## Структура профиля

```text
profiles/snark-journal-se/
  profile.yaml            # manifest of the profile
  csl/gost-r-7-0-5-2008-numeric.csl
  theme/
    article.css           # screen
    print.css             # PDF (R0-08)
    fonts/                # optional, licensed for embedding
  template/               # copied by `snark init`
    document.yaml
    summary.md
    sections/intro.md
    references.bib
    .gitignore
    .gitattributes
    .snarkignore
```

```yaml
# profile.yaml
id: snark-journal-se
version: 1
journal:
  title: { ru: "…", en: "…" }
  issn: null
  publisher: { ru: "…", en: "…" }
  languages: [ru, en]
  defaultLicense: CC-BY-4.0

articleTypes: [research-article, review-article, software-paper]

required:                         # manifest paths that must be non-empty
  - title.ru
  - title.en
  - abstract.ru
  - abstract.en
  - keywords.ru
  - keywords.en
  - license
  - contributors
  - declarations.ai
  - declarations.conflicts

numbering:
  counters:
    figure:      { prefix: { ru: "Рисунок", en: "Figure" } }
    table:       { prefix: { ru: "Таблица", en: "Table" } }
    listing:     { prefix: { ru: "Листинг", en: "Listing" } }
    equation:    { format: "({n})" }
    definition:  { prefix: { ru: "Определение", en: "Definition" } }
    proposition: { prefix: { ru: "Предложение", en: "Proposition" } }
  sections: { depth: 3 }

citation:
  style: csl/gost-r-7-0-5-2008-numeric.csl
  locale: ru-RU

theme:
  stylesheets: [theme/article.css]
  print: theme/print.css

checks:                           # severity and parameters per check id (R0-07)
  "cite.doi.exists":      { severity: warning }
  "cite.selfcitation":    { severity: warning, maxShare: 0.3 }
  "artifacts.immutable":  { severity: error }
  "declarations.present": { severity: error }

crossref: { mailto: editor@example.org }   # polite pool for DOI checks

# placeholders for later releases; parsed, not used in R0
review: { policy: closed }                  # closed | open | publish-then-review
fees:                                       # function 9.6, R2
  currency: RUB
  review: { human: null, agent: null }      # human fee is expected to be higher than agent fee
```

## Разрешение значений (ПК-03)

Порядок слоёв, от приоритетного к общему:

```text
элемент → раздел (@meta.yaml ветви) → пакет (document.yaml) → выпуск → профиль → умолчания SNARK
```

Берётся первое непустое значение по полному пути — поведение `Laminate`. Слой «выпуск» в R0 пуст.
Умолчания SNARK лежат в ресурсах модуля (`defaults.yaml`) и содержат счётчики и правила, равные текущему
поведению `FtlDocumentProcessor`.

## API (эскиз)

```kotlin
public class JournalProfile(
    public val root: Path?,              // null for the built-in default profile
    public val meta: Meta,               // profile.yaml laminated over SNARK defaults
) {
    public val id: String
    public val version: Int
    public val requiredPaths: List<Name>
    public fun checkConfig(checkId: String): Meta
    public fun resource(relative: String): Path?      // csl, css, fonts

    public companion object {
        public val DEFAULT: JournalProfile
        public fun read(root: Path): JournalProfile
    }
}

/** Metadata of the package laminated over the profile. */
public fun ResearchPackage.effectiveMeta(profile: JournalProfile): Laminate
```

Поиск профиля по `profile: <id>` из манифеста: (1) путь, переданный явно (`--profile`); (2) каталог
`profiles/<id>` рядом с пакетом или выше по дереву; (3) каталог `~/.snark/profiles/<id>`; (4) встроенный
профиль по умолчанию с предупреждением. Загрузка профиля по URL — R1.

## Задачи

- **T1.** `defaults.yaml` в ресурсах `snark-package`; `JournalProfile.DEFAULT`; тест: значения по умолчанию
  совпадают с текущим поведением (счётчики с 1, без префиксов).
- **T2.** `JournalProfile.read(root)`, проверка структуры `profile.yaml` (обязательны `id`, `version`),
  `effectiveMeta`. Тесты порядка слоёв: значение элемента перекрывает пакет, пакет — профиль, профиль — умолчания.
- **T3.** Поиск профиля по идентификатору (четыре шага выше). Тесты на каждый шаг.
- **T4.** Связать нумерацию с профилем: `FtlDocumentProcessor` получает правила счётчиков из эффективных
  метаданных; `${label("figure", "key")}` по-прежнему выдаёт только номер, а новая функция
  `${caption("figure", "key")}` выдаёт «Рисунок 3» на языке документа. Существующие тексты не меняются.
- **T5.** Пример профиля `examples/journal-profile/snark-journal-se` со структурой выше; стили перенести
  из `examples/document/data/article/assets/style.css`; шаблон пакета в `template/`. Файл стиля ГОСТ
  не включать в репозиторий до проверки лицензии (CC BY-SA 3.0 у репозитория стилей Zotero) — положить
  инструкцию по загрузке и использовать в тестах небольшой собственный CSL-стиль.
- **T6.** Перевести пример статьи на профиль: `profile: snark-journal-se` в манифесте, стили подключаются
  из профиля. Эталон из R0-01 T6 не меняется.

## Приёмка

- Смена профиля меняет оформление и префиксы подписей без правки пакета (тест: два профиля, один пакет).
- Профиль с ошибкой структуры даёт сообщение с путём к полю.
- Пакет, собранный с версией профиля 1, после выхода версии 2 можно собрать со старой версией, указав путь.
- Ни в одном модуле нет `object` или глобальной переменной, хранящей текущий профиль (проверка поиском по коду).

## Задел под мультижурнальность (11.4, R2)

Ограничения, которые нужно соблюдать уже сейчас:

- идентификатор журнала = `profile.id`; он войдёт в ключи всех хранимых объектов (подачи, версии, рецензии);
- функции сборки, проверки и экспорта принимают `JournalProfile` параметром;
- оформление, домен и тексты интерфейса берутся из профиля, а не из кода;
- кеши разделены по `profile.id` и `profile.version`.

## Открытые вопросы

- Состав обязательных полей и типы статей собственного журнала — заполнить в профиле `snark-journal-se`.
- Размер платы за рецензию человеком и агентом (поле `fees`) — R2, но значения полезно знать раньше,
  чтобы показать их автору (функция 9.5).
