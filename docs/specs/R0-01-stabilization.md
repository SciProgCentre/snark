# R0-01. Стабилизация ядра

Функция карты: 11.6. Модули: `snark-documents`, `snark-html`, `snark-ktor`, `examples/document`.

## Назначение

Сделать существующий движок документов надёжным основанием для остальных задач R0: убрать известную гонку,
покрыть тестами то, что уже работает, и зафиксировать поведение эталонами.

## Текущее состояние

- `snark-documents/src/jvmMain/kotlin/DocumentBuilder.kt`, функция `allDocuments`: для каждого дескриптора
  вызывается `site.context.launch { … document(…) }`. `document()` вызывает `site.static(...)` и `page(...)`,
  которые в `KtorSiteContext` регистрируют маршруты Ktor. Регистрация из нескольких корутин не синхронизирована.
  В `CHANGELOG.md` это описано как известная проблема: `ConcurrentModificationException`, после старта может
  отсутствовать случайный документ.
- Тесты есть только в `snark-pandoc` (`PandocTest`).
- `snark-documents/src/jvmMain/kotlin/RegexDocumentProcessor.kt` не используется.
- В `PageBasedDocumentBuilder.fragment(...)` ветка `MarkupDocumentFragment` вызывает `snarkHtml.parseMarkup(...)`,
  но не добавляет результат в `fragments`.
- Значение front matter с двоеточием без кавычек приводит к ошибке разбора YAML без указания файла.

## Объём

Входит: исправление гонки, тесты и эталоны для существующего поведения, удаление мёртвого кода, понятная ошибка
YAML, исправление ветки `markup`.

Не входит: новые возможности, изменение разметки, перенос формул в сборку (R0-05).

## Задачи

### T1. Последовательная регистрация документов

Изменить `allDocuments` так, чтобы дескрипторы читались (при желании параллельно), а вызовы `document()`
выполнялись последовательно в вызывающем потоке, в порядке имён данных (сортировка по `Name.toString()`).

Эскиз:

```kotlin
context(site: SiteContextWithData)
public fun allDocuments(headers: MetaDataContent.() -> Unit = {}) {
    val descriptors = runBlocking {
        siteData.asSequence()
            .filter { it.type == typeOf<Meta>() && it.name.endsWith("document") }
            .sortedBy { it.name.toString() }
            .map { it.name.cutLast() to DocumentDescriptor.read(it.await() as Meta) }
            .toList()
    }
    descriptors.forEach { (directory, descriptor) ->
        val route = descriptor.route?.parseAsName(false) ?: directory
        document(dataName = directory, descriptor = descriptor, route = route, headers = headers)
    }
}
```

`runBlocking` уже используется в `document()`; замена на `suspend` — отдельное решение, в этой задаче не делать.

Приёмка: тест `AllDocumentsTest` в `snark-ktor` (есть `ktor-server-test-host`): дерево из 20 документов,
приложение стартует 30 раз подряд, каждый раз все 20 маршрутов отвечают 200. Запись «Known issues» в `CHANGELOG.md`
про гонку удалена, добавлена строка в `Fixed`.

### T2. Ветка `markup` и мёртвый код

- В `PageBasedDocumentBuilder.fragment(fragment: DocumentFragment, …)` результат `parseMarkup` добавлять через
  `fragment(pageFragment)`. Тип разметки берётся из `fragment.meta` (`contentType`), по умолчанию `text/markdown`.
- Удалить `RegexDocumentProcessor.kt`.
- В README-шаблоне `snark-documents` убрать пометку «Not rendered yet» у типа `markup`.

Приёмка: тест с дескриптором, содержащим `type: markup, text: "**bold**"`, даёт `<strong>bold</strong>` на странице.

### T3. Тесты чтения Markdown

Новый `snark-html/src/jvmTest/kotlin/MarkdownReaderTest.kt`. Один тест на каждое поведение, описанное
в `CHANGELOG.md` и `snark-html/docs/links.md`:

1. обычная ссылка `[text](https://example.org)` получает `href="https://example.org"`;
2. таблица GFM превращается в `<table>`;
3. строчная `$a^2$` и выключная `$$…$$` формулы дают элементы с классами `math` и `math math-block` без `$`;
4. `${label("figure", "fig-a")}` внутри текста и внутри `**…**` сохраняется дословно до постобработки;
5. `snark:` ссылка и `${resolveRef("x.png")}` в адресе изображения доходят до постпроцессора неизменными.

### T4. Тесты нумерации и ссылок

Новый `snark-documents/src/jvmTest/kotlin/FtlDocumentProcessorTest.kt`:

1. `label` с ключом и без ключа: значения счётчика 1, 2, 3; `id` равен ключу;
2. `section(1)`, `section(2)`: независимые счётчики уровней;
3. `ref` на метку, определённую ниже по тексту, получает номер после `resolveReferences`;
4. `ref` на неизвестный ключ: зафиксировать текущее поведение (`??`) — оно изменится в R0-04;
5. `documentMeta.get('key')` возвращает значение из `documentMeta` дескриптора;
6. начальное значение счётчика из `documentMeta` (`counter[figure]`) учитывается.

### T5. Тесты постпроцессора

`snark-html/src/jvmTest/kotlin/PostprocessorTest.kt`: текст внутри `<code>` не обрабатывается; текст экранируется
до обработки; `snark://` в `href` и `src` заменяется.

### T6. Эталон статьи и тест топологий

`examples/document/src/jvmTest/kotlin/ArticleGoldenTest.kt`:

- отрисовать `data/article` через статический сайт (`SnarkHtml.staticSite`) и через `Route.site` в тестовом хосте;
- сравнить тело статьи со статического сайта с эталоном `golden/article.html` (после нормализации пробелов);
- извлечь из обоих HTML множество пар (`href` ссылки `a.snark-ref` → существует ли элемент с таким `id`) и сравнить:
  множества равны, все цели существуют;
- проверить число меток по счётчикам: определения 1–13, предложения 1–5, рисунки 1–6, листинги 1–10
  (значения из `docs/changes/2026-11-10-article/index.md`).

### T7. Понятная ошибка YAML

При ошибке разбора front matter или `document.yaml` исключение должно содержать имя элемента данных и исходное
сообщение парсера. Место — `SnarkHtml.parseAction` / чтение `Meta`. Запись «Front matter values with `:` must be
quoted» остаётся в документации (`snark-html/docs/data.md`), но ошибка называет файл.

Приёмка: тест с `title: a: b` в front matter — сообщение исключения содержит имя файла.

### T8. Версия и CI

- Версия `0.3.0-dev-4` в корневом `build.gradle.kts`.
- Команда проверки для агента и CI: `./gradlew check`. Если репозиторий размещён на GitHub — добавить
  `.github/workflows/check.yml` (JDK 23, `./gradlew check`); при другом хостинге — эквивалент (решение D7).

## Приёмка спецификации

- `./gradlew check` проходит; в `snark-html`, `snark-documents`, `snark-ktor`, `examples/document` есть тесты.
- 30 запусков примера подряд: все документы на месте.
- `examples/document` визуально не изменился (эталон T6).
- `CHANGELOG.md` обновлён.

## Риски

- Эталон HTML хрупок к изменениям kotlinx.html и kotmark: сравнивать после нормализации и только тело статьи.
- Тест на 30 запусков не доказывает отсутствие гонки; основная гарантия — последовательный код T1.
