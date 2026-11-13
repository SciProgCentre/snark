# Статья: структура и мета-файлы

## Как snark видит каталог

`snarkApplication` читает `examples/document/data` в дерево данных. Пути каталогов становятся именами, разобранные
файлы теряют расширение, бинарные файлы его сохраняют:

| Файл                                   | Имя данных                   | Тип            |
|----------------------------------------|------------------------------|----------------|
| `article/document.yaml`                | `article.document`           | `Meta`         |
| `article/model/names.md`               | `article.model.names`        | `PageFragment` |
| `article/model/@meta.yaml`             | мета ветки `article.model`   | `Meta` ветки   |
| `article/figures/lamination.png`       | `article.figures.lamination.png` | `Binary`   |
| `article/assets/style.css`             | `article.assets.style.css`   | `Binary`       |

`allDocuments` находит все элементы с именем `…document` и типом `Meta` и строит по одной странице на дескриптор.
Имена в дескрипторе задаются относительно его каталога, поэтому `model.names` означает `article.model.names`.

## Структура

```
article/
├── document.yaml               дескриптор
├── summary.md                  данные шапки (журнал, DOI, подзаголовок) и заметка «О фрагменте»
├── model/                      Раздел 4
│   ├── @meta.yaml
│   ├── intro.md                4      Модель
│   ├── names.md                4.1    Имена и деревья контента
│   ├── lamination.md           4.2    Ламинирование
│   ├── derivation.md           4.3    Действия и граф выводимости
│   ├── evaluation.md           4.4    Вычисление
│   ├── impact.md               4.5    Влияние, объяснение и классификация ревизий
│   └── late-binding.md         4.6    Рендеринг с поздним связыванием
├── architecture/               Раздел 5
│   ├── @meta.yaml
│   ├── intro.md                5      Архитектура SNARK
│   ├── modules.md … mapping.md 5.1–5.12
├── references.md               Список литературы (74 записи)
├── figures/                    content-tree, lamination, derivation-graph, modules, pipeline, topologies (.png)
└── assets/
    ├── style.css
    └── script.js
```

Один файл — один подраздел. Заголовок главы и её введение находятся в `intro.md`. Порядок статьи задаётся только
списком `fragments` в дескрипторе, а не именами файлов.

## document.yaml

```yaml
route: article                          # маршрут страницы; по умолчанию — имя каталога
title: "SNARK: …"                       # <title> и заголовок страницы
authors:
  - name: Serhii Terentiev
    affiliation: …                      # необязательно
stylesheets: [assets/style.css]         # см. 02-snark-documents.md
scripts: [assets/script.js]
documentMeta:                           # значения для шаблонов: ${documentMeta.journal}
  journal: Technologies
  year: 2026
  volume: 14
  doi: 10.3390/xxxxx
fragments:                              # порядок статьи
  - type: data
    name: summary
  - type: data
    name: model.intro
  - type: data
    name: model.names
  # …
  - type: data
    name: references
```

| Поле           | Обязательно | Значение                                                           |
|----------------|-------------|--------------------------------------------------------------------|
| `route`        | нет         | Маршрут страницы (точки или слеши), по умолчанию — имя каталога    |
| `title`        | нет         | Заголовок страницы                                                 |
| `authors`      | нет         | Список из `name` (обязательно) и `affiliation`                     |
| `stylesheets`  | нет         | Файлы, подключаемые в `<head>`, относительно каталога документа    |
| `scripts`      | нет         | Файлы, загружаемые с `defer`, относительно каталога документа      |
| `documentMeta` | нет         | Произвольные значения для шаблонов |
| `fragments`    | да          | Список фрагментов: `data` (`name`), `image` (`ref`, мета `caption`, `alt`), `list` |

## @meta.yaml (метаданные ветки)

```yaml
title: Модель
key: sec-model
summary: Формальная модель деревьев контента, …
```

DataForge читает файл с именем `@meta.*` как метаданные его каталога; имена, начинающиеся с `@`, не являются
элементами данных. В статье он описывает главу для инструментов, читающих мета данных (сервер MCP возвращает мета
запрошенных элементов). Рендерер документов его **не** читает: заголовок главы пишется в `intro.md`. Значение `key`
должно совпадать с ключом `${section(1, "…")}` главы.

## Front matter файла Markdown

```markdown
---
title: "Ламинирование: алгебра слоистых метаданных"
---
```

| Поле          | Значение                                                                          |
|---------------|-----------------------------------------------------------------------------------|
| `title`       | Читаемое название фрагмента (используется инструментами; не отображается)         |
| `contentType` | Нужен, только если тип нельзя определить по имени файла                           |

**Берите в кавычки значения с `:`** — YAML-парсер не разбирает `title: Адресация snark://`, и останавливается весь
сервер.

## summary.md

Содержит скрытый `<div class="hero-parts">` с подзаголовком, строкой метаданных (авторы, журнал, DOI, кнопки
«поделиться») и атрибутами `data-*` со значениями `documentMeta`. `assets/script.js` переносит эти части в шапку
страницы и использует значения `data-*` для цитирования в BibTeX.

## Ключи

Ключи — это постоянные имена нумеруемых объектов, используемые для якорей и `${ref()}`:

| Префикс | Объект      | Пример                                   |
|---------|-------------|------------------------------------------|
| `sec-`  | раздел      | `sec-model`, `sec-names`, `sec-snark-uri` |
| `def-`  | определение | `def-content-tree` … `def-consistency` (13) |
| `prop-` | предложение | `prop-lamination-band` … `prop-topology-counters` (5) |
| `cor-`  | следствие   | `cor-revision-invariants`, `cor-parse-once` |
| `asm-`  | допущение   | `asm-acyclicity`                         |
| `fig-`  | рисунок     | `fig-content-tree` … `fig-topologies` (6) |
| `tab-`  | таблица     | `tab-revision-classes`, `tab-snark-uri`, `tab-model-mapping` |
| `lst-`  | листинг     | `lst-lazy-goal` … `lst-mcp-hints` (10)   |
| `eq-`   | формула     | `eq-lamination`, `eq-effective-meta`, `eq-cache-key` |
| `ref-`  | источник    | `ref-rosenthal1979` … `ref-rodrigues2020` (74), первый автор и год |
