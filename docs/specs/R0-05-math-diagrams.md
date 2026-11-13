# R0-05. Формулы и диаграммы при сборке (`snark-math`)

Функция карты: 5.3. Требования: СБ-05, НФ-02. Новый модуль `snark-math`, пакет `space.kscience.snark.math`.

## Назначение

Страница статьи должна читаться без JavaScript и без обращения к внешним серверам. Формулы превращаются
в MathML, диаграммы Mermaid — в SVG, и то и другое при сборке. Те же MathML и SVG затем попадают в PDF и JATS.

## Текущее состояние

- Markdown-формулы разбирает расширение `kotmark-ext-math`; в HTML они выходят элементами с классом `math`
  (строчные) и `math math-block` (выключные), внутри — исходный TeX без `$`.
- `examples/document/src/jvmMain/kotlin/main.kt` подключает KaTeX 0.16.10 и Mermaid 11.4.1 с `cdn.jsdelivr.net`
  и рисует их скриптом в браузере. Метка уравнения ставится внутри `\tag{}`: скрипт переносит `id` ссылки
  `a.snark-label` на элемент формулы.
- Диаграммы записаны блоками кода `mermaid` и находятся скриптом по селектору `pre > code.language-mermaid`.
- В статье-примере 417 формул и 5 диаграмм.

## Решения

- Формулы и диаграммы — проходы `DocumentPass` над `ResolvedDocument` (R0-04).
- Движок формул скрыт за интерфейсом. В R0 реализация — Pandoc (`--mathml`), одним вызовом на весь документ
  (решение D3). Pandoc — внешний процесс (GPL), ядро от него не зависит по лицензии.
- Диаграммы рисует внешний инструмент `mmdc` (mermaid-cli). Результат кешируется **внутри пакета** и коммитится
  автором, поэтому редакция и CI собирают статью без Node.js (решение D4).
- Клиентский JavaScript для формул остаётся только как необязательное улучшение в предпросмотре и не грузится
  с CDN.

## Формулы

```kotlin
public data class MathSource(val tex: String, val display: Boolean)

public sealed interface MathResult {
    public data class Ok(val mathml: String) : MathResult
    public data class Failed(val message: String) : MathResult
}

@DfType("snark.mathRenderer")
public interface MathRenderer {
    public val id: String          // "pandoc-3.1.11": part of the cache key
    public suspend fun render(sources: List<MathSource>): List<MathResult>
}

public class MathPass(private val renderer: MathRenderer, private val cache: MathCache) : DocumentPass
```

Алгоритм прохода:

1. Найти в `bodyHtml` все элементы `.math`. Для каждого: TeX — текстовое содержимое; если внутри есть
   `a.snark-label`, запомнить метку и вынуть её из TeX (включая обёртку `\tag{…}`).
2. Для источников, которых нет в кеше, вызвать `renderer.render` одним пакетом.
3. Заменить содержимое элемента на `<math xmlns="http://www.w3.org/1998/Math/MathML" display="block|inline">…`
   с вложенным `<annotation encoding="application/x-tex">` — исходный TeX сохраняется.
4. Для помеченной выключной формулы: обернуть в
   `<div class="math math-block snark-equation" id="KEY">…<span class="snark-equation-number">(N)</span></div>`;
   якорь метки сохранить внутри номера. Формат номера — из профиля (`numbering.counters.equation.format`).
5. Ошибка разбора TeX: диагностика `math.render` (`ERROR` в строгом режиме) с фрагментом и текстом формулы;
   в HTML остаётся исходный TeX в `<code class="math-error">`.

Реализация `PandocMathRenderer`: сформировать один Markdown-документ, где каждая формула — отдельный абзац
с маркером-разделителем (`$…$` или `$$…$$`), вызвать через `Pandoc.execute` c `-f markdown -t html --mathml`,
разобрать вывод по маркерам. Если число результатов не совпало с числом источников — повторить для каждой
формулы отдельно, чтобы локализовать ошибку.

Кеш: `.snark/cache/math/<sha256(renderer.id + display + tex)>.mml`. Кеш не входит в хеш версии пакета.

## Диаграммы

```kotlin
@DfType("snark.diagramRenderer")
public interface DiagramRenderer {
    public val id: String
    public val language: String                    // "mermaid"
    public suspend fun render(source: String): DiagramResult   // SVG text or failure
}

public class DiagramPass(/* renderers, package root, mode */) : DocumentPass
```

1. Найти `pre > code.language-mermaid`. Ключ диаграммы — `sha256(source)`, первые 16 символов.
2. Искать готовый файл `figures/generated/<key>.svg` в каталоге пакета.
3. Если файла нет и `mmdc` доступен — отрисовать, записать файл (в режиме `snark build` и `snark preview`).
4. Если файла нет и `mmdc` недоступен — диагностика `diagram.missing` (`ERROR` в строгом режиме) с подсказкой:
   «запустите `snark build` на машине с mermaid-cli и закоммитьте `figures/generated/`».
5. Заменить блок кода на `<figure class="snark-diagram"><img src="figures/generated/<key>.svg" alt="…"></figure>`;
   если блок стоял внутри помеченного рисунка — сохранить окружающую разметку. Исходный текст диаграммы
   остаётся в `<details class="snark-diagram-source">`.
6. Лишние файлы в `figures/generated/`, на которые нет ссылок, — диагностика `diagram.orphan` (`INFO`).

SVG от `mmdc` перед записью нормализуется: удаляются случайные идентификаторы (заменой на порядковые) —
иначе повторная сборка даёт другой файл.

Тема диаграмм (цвета из `main.kt`) переносится в файл конфигурации Mermaid в профиле журнала
(`theme/mermaid.json`).

## Задачи

- **T1.** Модуль `snark-math`; `MathSource`, `MathResult`, `MathRenderer`, `MathCache`. Тест кеша.
- **T2.** `PandocMathRenderer` с пакетным вызовом и поштучным повтором. `Pandoc.execute` сам скачивает
  Pandoc при первом вызове, поэтому эти тесты требуют сети или установленного Pandoc: пометить их тегом
  `external` и пропускать через `assumeTrue`, если Pandoc недоступен. Набор из 30 формул из статьи-примера,
  включая матрицы, `\operatorname`, кириллицу в `\text{}`.
- **T3.** `MathPass`: замена элементов, перенос метки уравнения, диагностика. Тест с заглушкой `MathRenderer`
  (без Pandoc).
- **T4.** `DiagramRenderer`, `MmdcDiagramRenderer` (поиск `mmdc` в `PATH`, конфигурация темы),
  нормализация SVG. Тест нормализации на сохранённом образце SVG.
- **T5.** `DiagramPass` с кешем в пакете. Тесты: файл есть — `mmdc` не вызывается; файла нет и рендерера
  нет — диагностика.
- **T6.** Плагин `SnarkMath` (DataForge), отдающий оба прохода через `content("snark.documentPass")`.
- **T7.** Пример: удалить из `examples/document/main.kt` подключение KaTeX и Mermaid с CDN и клиентский скрипт;
  подключить `SnarkMath`; сгенерировать и закоммитить `figures/generated/*.svg` для статьи. Обновить эталон.
- **T8.** Тест НФ-02: в HTML статьи нет элементов `script` с внешним `src` и нет ссылок на внешние `link`;
  число элементов `math` равно 417; элементов `.math-error` нет.

## Приёмка

- Статья-пример открывается с отключёнными JavaScript и сетью: формулы и диаграммы на месте.
- Номера уравнений и ссылки на них совпадают с эталоном до изменения.
- Повторная сборка даёт побайтно тот же HTML.
- Сборка на машине без `mmdc` проходит, если `figures/generated/` закоммичен.

## Риски

- MathML от Pandoc может отличаться от KaTeX в сложных конструкциях; расхождения на статье-примере
  зафиксировать списком в отчёте по T2.
- Отображение MathML зависит от браузера и шрифтов. Профиль может подключить математический шрифт
  (`theme/fonts/`) через `math { font-family: … }`.
- Время: 417 формул одним вызовом Pandoc должны укладываться в секунды; замер записать в отчёт (И-09).

## Вне объёма

KaTeX на JVM (целевой вариант D3), интерактивные фигуры (7.3), фигуры из данных (1.6).
