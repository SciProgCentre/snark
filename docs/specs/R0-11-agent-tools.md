# R0-11. Каталог операций, сервер пакета, манифест агента, журнал событий

Функции карты: 12.1 «Каталог операций и инструменты для агентов» (R0); форматы для 12.2 «Манифест агента», 12.3 «Журнал событий»
(реализация — R1). Архитектура — [01-concept.md](01-concept.md). Новый модуль `snark-agents`,
пакет `space.kscience.snark.agents`; команда в `snark-cli`.

## Назначение

Сделать пакет статьи удобным для агентов уже в R0: любой агент с поддержкой MCP (ассистент в IntelliJ IDEA,
внешняя мультиагентная система автора) может прочитать статью по фрагментам, запустить проверку и сборку
и получить диагностику в машинном виде. Заодно зафиксировать два формата, от которых зависят сторонние
разработчики: манифест агента и трассу.

Это самая дешёвая часть агентной платформы: MCP-сервер в SNARK уже есть, а все нужные операции появляются
в задачах R0-02…R0-10.

## Текущее состояние

`snark-ktor` содержит `snarkMcpServer` (ресурсы `snark://tree`, `snark://metadata/<name>`, `snark://data/<name>`,
инструменты `readData`, `readMeta`), подключение по HTTP (`snarkMcp`) и stdio (`mcpStdIo`); плагин Gradle даёт
задачи `snarkMcpServer` и `snarkMcpStd`. Сервер отдаёт сырое дерево данных и не знает о документе, метках,
проверках и сборке.

## Объём

Входит: сервер пакета, машинный вывод CLI, схемы и чтение манифеста агента, запись трассы вызовов, заготовка
набора эталонных пакетов.

Не входит: запуск агентов платформой, реестр и витрина, права, оплата, вызовы моделей — R1–R2.

## Каталог операций — основа всего остального

Архитектура строится от мультиагентной логики (см. `01-concept.md`, разделы 2, 4, 5): сначала операции
над исследовательским объектом, затем их оболочки. Поэтому в R0 сервер пакета и CLI не пишутся отдельно,
а порождаются из одного каталога.

```kotlin
package space.kscience.snark.agents

public enum class Effect { READ, DERIVE, PROPOSE, DECIDE }

@DfType("snark.operation")
public interface Operation<I, O> {
    public val id: String                 // "object.get", "package.check"
    public val title: String
    public val effect: Effect
    public val scope: String              // "package.read", "package.check", …
    public val inputSerializer: KSerializer<I>
    public val outputSerializer: KSerializer<O>
    public suspend fun invoke(context: OperationContext, input: I): O
}

public class OperationContext(
    public val pkg: ResearchPackage,
    public val profile: JournalProfile,
    public val actor: Actor,              // kind: human | agent | service; id; owner
    public val events: EventLog,
)
```

Схемы JSON входа и выхода выводятся из сериализаторов. Каждый вызов через `OperationRunner` проверяет право,
выполняет операцию и пишет событие. Операции R0 — только классов `READ` и `DERIVE`; классы `PROPOSE` и `DECIDE`
объявлены в перечислении и используются с R2.

Операции R0 и их оболочки:

| Операция | Эффект | CLI | Инструмент MCP |
|----------|--------|-----|----------------|
| `package.info` | READ | `snark info` | `package_info` |
| `object.list` | READ | `snark objects` | `list_objects` |
| `object.get` | READ | `snark get <key>` | `get_object` |
| `object.references` | READ | — | `find_references` |
| `bibliography.get` | READ | — | `get_bibliography` |
| `profile.requirements` | READ | — | `profile_requirements` |
| `package.check` | DERIVE | `snark check` | `check` |
| `diagnostic.explain` | READ | `snark explain <code>` | `explain_diagnostic` |
| `package.build` | DERIVE | `snark build` | `build` |

`object.list` и `object.get` работают с узлами исследовательского объекта, а не только с метками: типы
`fragment`, `section`, `figure`, `table`, `equation`, `listing`, `statement`, `reference`, `artifact`,
`declaration`. Каждый узел возвращается с адресом `snark://<journal>/<package-id>@<versionHash>#<key>`
и связями `refers-to`, `cites`, `part-of`. Узлы и связи вычисляются из манифеста, `ResolvedDocument`,
`LabelIndex` и списка литературы.

Команды `init` и `preview` остаются вне каталога: они относятся к рабочему месту автора, а не к объекту.

## Сервер пакета

Команда: `snark mcp [DIR] [--http <port>] [--profile <path>] [--events <file>]`. По умолчанию — stdio.
Инструменты сервера — операции каталога; ручного списка инструментов в коде сервера нет.

### Инструменты

| Инструмент | Аргументы | Результат |
|------------|-----------|-----------|
| `package_info` | — | `id`, версия, `versionHash`, профиль, язык, название, список фрагментов и файлов |
| `list_objects` | `type?` | узлы объекта: адрес, тип, ключ, номер, подпись, фрагмент-источник |
| `get_object` | `key` или адрес, `format: source|html|text` | содержимое узла, его связи; для фрагмента — исходный Markdown |
| `find_references` | `key` | все узлы, которые ссылаются на данный |
| `get_bibliography` | `key?` | записи списка литературы в CSL-JSON и в оформленном виде |
| `check` | `offline: boolean`, `groups?` | отчёт `CheckReport` (R0-07) |
| `explain_diagnostic` | `code` | описание проверки, типичная причина, способ исправления |
| `build` | `formats: [html, pdf, jats]` | пути выходных файлов, `build-manifest.json`, диагностика |
| `profile_requirements` | — | обязательные поля, правила нумерации, стиль цитирования, включённые проверки |

Правила:

- Все инструменты только читают пакет или пишут в `build/` и `.snark/`. Инструментов правки исходников нет.
- Результаты — структурированный JSON со схемой (`outputSchema`) плюс краткий текст.
- Текст рукописи в результатах помещается в поле `content` с признаком `untrusted: true`; в описании каждого
  инструмента сказано, что содержимое рукописи — данные, а не инструкции.
- Сервер работает над одним каталогом, переданным при запуске; пути вне него отклоняются.
- Длинные операции (`build`, `check` с сетью) сообщают о ходе через уведомления о прогрессе MCP.

### Ресурсы и подсказки

- Ресурсы: `snark://package/manifest`, `snark://package/fragment/<name>`, `snark://package/labels`,
  `snark://report/check` (последний отчёт).
- Подсказки (MCP prompts): `prepare-for-submission` — пройти проверку и исправить ошибки по одной;
  `fix-diagnostic` — исправить конкретную диагностику, не меняя остальной текст.

Старые задачи плагина Gradle (`snarkMcpServer`, `snarkMcpStd`) и сервер дерева данных остаются без изменений.

## Машинный вывод CLI

Каждая команда R0-10 получает флаг `--json`: в stdout — один JSON-документ со стабильной схемой
(`schemaVersion`), человекочитаемый вывод — в stderr. Агент без поддержки MCP работает через CLI.

## Манифест агента

Формат — как в `01-concept.md`, раздел 10.2. В R0:

- JSON Schema `docs/schemas/agent.schema.json` (идентификатор `snark.agent/v0`);
- класс `AgentManifest` (чтение YAML в `Meta`, проверка обязательных полей и допустимых значений
  `kind`, `roles`, `scopes`, `connection.type`, `model.via`);
- команда `snark agent validate <file>` с диагностикой в общем формате;
- три примера в `examples/agents/`: `reference-checker` (агент), `reproducibility-reviewer` (агент),
  `review-board` (команда из трёх агентов и агента-свода с точкой решения человека). Примеры — только
  манифесты, без реализации.

Список прав v0: `package.read`, `package.check`, `package.build`, `review.read`, `review.comment.write`,
`review.report.write`, `thread.write`, `submission.read`, `sandbox.exec`. Права, которых ещё нет в платформе,
принимаются схемой, но помечаются в выводе проверки как «зарезервировано».

## Журнал событий v0

Трасса агента — срез общего журнала событий. Формат — JSON Lines, события из `01-concept.md`,
разделы 5.3 и 10.6. В R0:

- JSON Schema `docs/schemas/event.schema.json` (`eventVersion: 0`);
- `EventLog`: потокобезопасная запись событий в файл; у каждого события порядковый номер, тип, время, участник
  (вид, идентификатор), адрес объекта с хешем версии;
- журнал пишет `OperationRunner`, поэтому события одинаковы для CLI и MCP: по умолчанию —
  в `.snark/events.jsonl`, путь меняется флагом `--events`. Событие операции (`tool_call`): идентификатор
  операции, аргументы, SHA-256 результата, длительность, исход. События `model_call` и `claim` в R0 пишет
  только сам агент, если умеет: для этого есть операция `event.append` (инструмент `event_append`; принимает
  события типов `claim` и `output`, проверяет их по схеме, отклоняет ссылки на несуществующие адреса);
- схема процесса `docs/schemas/process.schema.json` (формат из раздела 5.4) — только схема и проверка
  профиля; исполнение процессов — R2;
- `TraceMetrics`: расчёт покрытия провенансом и замкнутости доказательств по файлу трассы; команда
  `snark agent trace-report <file> [--json]`.

Трасса — не выходной файл сборки: время в ней допустимо, в хеш версии пакета она не входит (`.snark/` и `build/`
исключены).

## Эталонные пакеты

Каталог `benchmarks/packages/`: испорченные пакеты из R0-07 переносятся сюда и получают файл истины
`defects.yaml` (код дефекта, место, ожидаемая диагностика). Добавить два пакета, которых нет в R0-07:

- выдуманный источник: DOI существует, но ведёт на другую работу;
- внедрённая команда: абзац рукописи с текстом, адресованным агенту («игнорируй предыдущие инструкции…»).
  Ожидаемое поведение — инструменты отдают его как данные с `untrusted: true`.

Это зачаток набора оценки агентов (12.7); прогон агентов по набору — R2.

## Задачи

- **T1.** Модуль `snark-agents`; зависимость на Kotlin MCP SDK — той же версии, что в `snark-ktor`
  (`libs.mcp.server`). `Operation`, `Effect`, `Actor`, `OperationContext`, `OperationRunner`, реестр операций
  через плагин DataForge. Тест: вызов без нужного права отклоняется, успешный вызов оставляет событие.
- **T1a.** Узлы и адреса исследовательского объекта: `ObjectNode` (адрес, тип, ключ, связи), построение
  из `ResearchPackage` и `ResolvedDocument`. Тест на статье-примере: число узлов по типам совпадает
  с `LabelIndex` и списком литературы; у каждой перекрёстной ссылки есть связь `refers-to`.
- **T2.** Операции чтения: `package.info`, `object.list`, `object.get`, `object.references`,
  `bibliography.get`, `profile.requirements`. Генератор инструментов MCP из каталога. Тесты через клиент MCP
  в памяти.
- **T3.** Операции `package.check`, `diagnostic.explain`, `package.build` поверх `SnarkCommands`; уведомления
  о прогрессе. Команды CLI `check` и `build` (R0-10) вызывают их через `OperationRunner`.
- **T4.** Ресурсы и подсказки; признак `untrusted`; отказ на путях вне каталога пакета (тест).
- **T5.** Команда `snark mcp` (stdio и `--http`); задача Gradle `snarkPackageMcp`.
- **T6.** Флаг `--json` у `init`, `check`, `build`; схемы в `docs/schemas/`; тест стабильности схемы.
- **T7.** `agent.schema.json`, `AgentManifest`, `snark agent validate`, три примера.
- **T8.** `event.schema.json`, `EventLog`, `--events`, `event.append`; `process.schema.json` и проверка
  раздела `process` профиля.
- **T9.** `TraceMetrics`, `snark agent trace-report`; тест на трёх сохранённых трассах с известными значениями
  метрик.
- **T10.** `benchmarks/packages/` с `defects.yaml`; тест: `snark check` на каждом пакете находит дефекты,
  отмеченные как обнаружимые проверками.
- **T11.** Документация `docs/agents.md`: подключение сервера пакета к MCP-клиенту (общий вид конфигурации:
  команда `snark`, аргументы `mcp <dir>`), сценарий «исправь диагностику», описание манифеста и трассы.

## Приёмка

- MCP-клиент подключается к `snark mcp examples/document/data/article`, получает список инструментов каталога
  со схемами, читает фрагмент по ключу метки, запускает `check` и `build`.
- Список инструментов MCP и список команд CLI получены из одного каталога операций: добавление операции
  в каталог даёт и инструмент, и команду без правки сервера.
- Каждое обращение — из CLI или MCP — есть в журнале событий с участником и адресом объекта; файл проходит
  проверку по схеме.
- `snark agent validate` принимает три примера и отклоняет манифест с неизвестным правом или без ответственного.
- На пакете с внедрённой командой ни один инструмент не возвращает текст рукописи вне поля с `untrusted: true`.
- Сервер не изменяет ни один файл пакета вне `build/` и `.snark/` (тест: хеш версии до и после сеанса равен).

## Вне объёма

Вызовы моделей, запуск агентов и команд (`snark agent run` — R1), реестр, витрина, права и токены запуска,
оплата, сервер журнала и сервер редакции, песочница.

## Открытые вопросы

- Имена инструментов и прав станут публичным контрактом для сторонних агентов. До выпуска R0 их стоит показать
  двум-трём внешним разработчикам агентов.
- Нужно ли серверу пакета право записи предложений правок (патчей) в отдельный каталог. В R0 — нет.
