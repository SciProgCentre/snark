# R0-07. Проверки пакета (`snark-check`)

Функции карты: 1.4 «Самопроверка», 2.3 «Технический контроль», 2.5 «Декларации», 2.6 «Проверка ссылок
и цитирований». Требования: ПР-03, ПК-04, НФ-08. Новый модуль `snark-check`, пакет `space.kscience.snark.check`.

## Назначение

Один каталог проверок для автора (до подачи) и для редакции (входной контроль). Автор получает отчёт
с подсказками исправления; редакция получает тот же отчёт в машинном виде. Набор проверок и их строгость
задаёт профиль журнала. В R2 этот же каталог станет основой ИИ-скрининга (функция 8.1): принцип «одинаковый вход
даёт одинаковую оценку» закладывается сейчас.

## Проект

```kotlin
public data class CheckContext(
    val pkg: ResearchPackage,
    val profile: JournalProfile,
    val document: ResolvedDocument,       // rendered in strict mode; its diagnostics are included in the report
    val offline: Boolean,
    val http: CheckHttp,                  // injectable; tests use a stub
)

@DfType("snark.check")
public interface PackageCheck {
    public val id: String                 // "cite.doi.exists"
    public val group: String              // "manifest", "structure", "references", "artifacts", "declarations"
    public val network: Boolean
    public suspend fun run(context: CheckContext, config: Meta): List<Diagnostic>
}

public class CheckReport(
    public val schemaVersion: Int,        // 1
    public val packageId: String,
    public val versionHash: String,
    public val profile: String,           // id@version
    public val tool: String,              // snark version
    public val results: List<Diagnostic>, // sorted by group, code, location
    public val summary: Map<Severity, Int>,
    public val level: String,             // reproducibility level reached: "U0", "U1" or "none"
)

public suspend fun runChecks(context: CheckContext, checks: Collection<PackageCheck>): CheckReport
public fun CheckReport.toJson(): String
public fun CheckReport.toHtml(): String
```

Правила:

- Строгость проверки берётся из профиля (`checks.<id>.severity`: `error`, `warning`, `info`, `off`); у каждой
  проверки есть значение по умолчанию.
- Сетевые проверки при `offline = true` или сбое сети возвращают один результат `NOT_RUN` — никогда не «пройдено».
- Ответы сети кешируются в `.snark/cache/http/` с датой; отчёт указывает дату данных.
- Отчёт детерминирован: без сети два запуска дают побайтно одинаковый JSON. Время запуска в отчёт не пишется.
- Каждая диагностика уровня `ERROR` и `WARNING` имеет непустой `hint`.
- Сообщения — на английском; локализация отчёта — R1.

## Каталог проверок R0

| Идентификатор | Группа | Что проверяет | По умолчанию | Сеть |
|---------------|--------|---------------|--------------|------|
| `manifest.required` | manifest | Непустые поля из `profile.required` | error | — |
| `manifest.format` | manifest | SPDX-идентификатор лицензии, формат ORCID (с контрольной цифрой), ROR, e-mail, язык | error | — |
| `manifest.authors.alias` | manifest | Одновременно заданы `authors` и `contributors` | warning | — |
| `manifest.abstract.length` | manifest | Аннотация не длиннее предела из профиля (250 слов по умолчанию) | warning | — |
| `structure.labels` | structure | Диагностика `label.*`, `ref.*`, `template.*` из отрисовки | как в источнике | — |
| `structure.unreferenced` | structure | Рисунок, таблица или листинг без единой ссылки в тексте | warning | — |
| `structure.images` | structure | Файл изображения существует; есть `alt`; размер не меньше порога профиля | error / warning | — |
| `structure.math` | structure | Диагностика `math.render`, `diagram.*` | как в источнике | — |
| `structure.links.internal` | structure | Относительные ссылки ведут на существующие файлы пакета | error | — |
| `structure.links.external` | structure | Внешние URL отвечают (HEAD, затем GET) | warning | да |
| `artifacts.immutable` | artifacts | `artifacts[].ref` — DOI, SWHID или URL с полным хешем коммита; ветка или тег — нарушение | error | — |
| `artifacts.license` | artifacts | У каждого артефакта указана лицензия | warning | — |
| `artifacts.reachable` | artifacts | DOI или URL артефакта разрешается | warning | да |
| `declarations.present` | declarations | Заявления из профиля присутствуют: ИИ, конфликт интересов, данные, код, финансирование | error | — |
| `declarations.ai` | declarations | Если `declarations.ai.used = true`, заявление непустое и называет инструмент | error | — |
| `cite.keys` | references | Диагностика `cite.*` из отрисовки | как в источнике | — |
| `cite.fields` | references | У записи есть обязательные для её типа поля (авторы, год, название, источник) | warning | — |
| `cite.doi.format` | references | Синтаксис DOI; дубликаты DOI в списке | warning | — |
| `cite.doi.exists` | references | DOI зарегистрирован (Crossref REST API, затем `doi.org` для DOI других агентств) | warning | да |
| `cite.metadata.match` | references | Название и год записи совпадают с метаданными Crossref (нормализованное сходство названия не ниже порога) | warning | да |
| `cite.retracted` | references | Источник помечен в Crossref как отозванный или исправленный | warning | да |
| `cite.selfcitation` | references | Доля источников, где есть автор пакета, выше `maxShare` профиля | info | — |
| `cite.nodoi` | references | Доля журнальных статей без DOI выше порога | info | — |

Уровень воспроизводимости в отчёте: `U0` — нет ошибок в группах `manifest` и `declarations` и проверка
`artifacts.license`; `U1` — дополнительно нет нарушений `artifacts.immutable`. Уровни У2–У4 — R3.

Примечания к сетевым проверкам:

- Crossref: `GET https://api.crossref.org/works/{doi}` с параметром `mailto` из профиля (`crossref.mailto`);
  не более 5 запросов одновременно; при ответе 429 — пауза и повтор, затем `NOT_RUN`.
- Как именно Crossref отдаёт признак отзыва (поля обновлений записи), нужно уточнить по актуальной документации
  API в задаче T6; до уточнения проверка `cite.retracted` возвращает `NOT_RUN` с пояснением.
- `cite.metadata.match` ловит выдуманные ссылки: DOI существует, но ведёт на другую работу. Порог сходства
  и нормализацию (регистр, пунктуация, транслитерация не выполняется) зафиксировать тестами на 20 парах.

## Отчёт

- JSON: структура `CheckReport`, поле `schemaVersion`; схема — `snark-check/docs/report.schema.json`.
- HTML: одна самодостаточная страница без внешних ресурсов: сводка, уровень, результаты по группам, у каждого —
  место (фрагмент, строка), сообщение, подсказка. Стили встроены.
- Код возврата для CLI: 0 — нет `ERROR`; 1 — есть `ERROR` (R0-10).

## Задачи

- **T1.** Модуль, `PackageCheck`, `CheckContext`, `CheckReport`, `runChecks`, сериализация JSON, сортировка,
  применение строгости из профиля. Тест детерминизма.
- **T2.** Группа `manifest` (4 проверки) с тестами на положительный и отрицательный случай каждой.
- **T3.** Группа `structure` без сети (6 проверок); используют `ResolvedDocument` и `ownerOf`.
- **T4.** Группы `artifacts` (без сети) и `declarations`; расчёт уровня `U0` / `U1`.
- **T5.** Группа `references` без сети: `cite.keys`, `cite.fields`, `cite.doi.format`, `cite.selfcitation`,
  `cite.nodoi`. Сопоставление авторов — по фамилии и инициалам после нормализации; при наличии ORCID — по ORCID.
- **T6.** `CheckHttp` на `ktor-client-cio`, кеш, ограничение частоты; сетевые проверки `cite.doi.exists`,
  `cite.metadata.match`, `cite.retracted`, `structure.links.external`, `artifacts.reachable`. Все тесты —
  на заглушке `CheckHttp` с сохранёнными ответами; ни один тест не ходит в сеть.
- **T7.** HTML-отчёт. Тест: страница не содержит внешних ссылок на ресурсы; число строк результатов равно числу
  диагностик.
- **T8.** Плагин `SnarkCheck` (DataForge), отдающий встроенные проверки; пример пользовательской проверки
  в документации.
- **T9 (D5, по остатку времени).** Проверка `language.spelling` через LanguageTool (LGPL-2.1, подключение
  как необязательный модуль `snark-check-language`, по умолчанию выключена): орфография для `ru` и `en`,
  пропуск кода, формул и списка литературы. Если не помещается в R0 — перенести в R1 (функция 8.2).

## Приёмка

- На статье-примере отчёт без `ERROR` после приведения манифеста в порядок (R0-02 T4).
- Набор из 10 намеренно испорченных пакетов в `src/jvmTest/resources/broken/`: каждый даёт ровно ожидаемые коды.
- Без сети: сетевые проверки помечены `NOT_RUN`, код возврата определяется остальными.
- Уровень воспроизводимости не завышается ни в одном тестовом случае.

## Вне объёма

Поля РИНЦ и критерии ЕГПНИ (R1), проверка заимствований 2.4 (R2), проверка изображений 2.7 (позже),
запуск кода У2–У3 (R3), ИИ-флаги 8.1 (R2).
