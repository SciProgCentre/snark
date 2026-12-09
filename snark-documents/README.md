# Module snark-documents

Scientific documents built from data trees with automatic numbering

## Usage

## Artifact:

The Maven coordinates of this project are `space.kscience:snark-documents:0.3.0-dev-4`.

**Gradle Kotlin DSL:**
```kotlin
repositories {
    maven("https://repo.kotlin.link")
    mavenCentral()
}

dependencies {
    implementation("space.kscience:snark-documents:0.3.0-dev-4")
}
```

## Overview

A document is a directory in the data tree that contains a descriptor file named `document` (`document.yaml`,
`document.json` or any other format parsed to `Meta`). The descriptor lists fragments in the order they appear.
Each document is rendered as a single HTML page. Other binary files in the directory, such as images, stylesheets
and scripts, are served next to it under the same relative path: `figures/plot.png` is served at
`<route>/figures/plot.png`.

Subdirectories group fragments: `chapter/intro.md` is the data item `chapter.intro`. A `@meta.yaml` file in a
subdirectory holds the metadata of that branch.

The API is in the `space.kscience.snark.html.document` package.

## Descriptor

```yaml
route: lorem.ipsum          # page route, the directory name by default
title: Lorem Ipsum          # or { ru: "…", en: "…" }: the page shows the value for `language`
authors:
  - name: Alexander Nozik
    affiliation: SPC
stylesheets:                # linked in <head>, relative to the document directory
  - assets/style.css
scripts:                    # loaded in <head> with defer
  - assets/script.js
documentMeta:               # available to templates as documentMeta
  metaValue: Hello world!
fragments:
  - type: image
    ref: SPC-logo.png
    meta:
      caption: SPC logo
  - type: data
    name: chapter1          # chapter1.md in the same directory
  - type: data
    name: part2.methods     # part2/methods.md
```

Fragment types:

| Type     | Fields              | Result                                              |
|----------|---------------------|-----------------------------------------------------|
| `data`   | `name`              | A data item from the document directory             |
| `image`  | `ref`, meta `caption`, `alt` | A figure with an optional caption          |
| `list`   | `fragments`         | A nested list of fragments                          |
| `markup` | `text`, meta `contentType` | Inline markup, Markdown by default           |
| `layout` | `fragments`         | Not implemented yet                                 |

A `data` item must be a parsed page fragment, for example a Markdown or HTML file.

## Rendering documents

Render all documents found in the site data:

```kotlin
HtmlSite {
    allDocuments(headers = {
        // extra <head> content, for example KaTeX scripts
    })
}
```

Or a single document with an explicit descriptor:

```kotlin
HtmlSite {
    document("papers.first".parseAsName(), descriptor)
}
```

See [examples/document](../examples/document) for a complete Ktor application.

## Resolved document

`document()` is built on `renderDocument()`, which renders a document once without registering a page and returns
a `ResolvedDocument`. Every output format should be produced from it, so numbers and references agree everywhere.

```kotlin
page("article") {
    val resolved = runBlocking { renderDocument("article".asName(), descriptor) }
    body { unsafe { +resolved.bodyHtml } }
}
```

| Property      | Content                                                                          |
|---------------|----------------------------------------------------------------------------------|
| `bodyHtml`    | HTML of the fragments with numbers and references filled in; no title or `<head>` |
| `labels`      | `LabelIndex`: `labels["fig-tree"]`, `labels.byCounter("figure")` in document order |
| `references`  | Every reference with the fragment that contains it                               |
| `assets`      | Files of the document directory by relative path                                 |
| `diagnostics` | Problems found during the render                                                 |
| `meta`        | Effective document metadata                                                      |

A `Label` has a key, a counter, a number and the name of the fragment that defines it.
`resolved.ownerOf(label)` returns the element that the label numbers: the nearest `figure`, `table`, `pre`, display
formula, heading, `li` (for the `reference` counter) or `p`. A label in a figure caption (`figcaption > p`, as
Markdown writes it) numbers the whole figure. `resolved.body` is the body parsed with jsoup.
The output of each data fragment is marked in the body by the comments `<!--snark-fragment:name-->` and
`<!--/snark-fragment:name-->`; `resolved.fragmentHtml(name)` returns the HTML between them.

### Diagnostics

| Code              | Severity                    | Meaning                                         |
|-------------------|-----------------------------|-------------------------------------------------|
| `ref.unknown`     | warning, error in strict mode | A reference to a key that has no label; the text shows `??` |
| `label.duplicate` | error                       | A key is defined twice; the first definition keeps the number |
| `label.format`    | warning                     | A key is not a logical name (`[a-z][a-z0-9-]*`) |
| `template.error`  | error                       | A template expression failed                    |
| `link.external.page`, `link.external.file` | warning | An export links to a page or file outside the document and no site address is set |

Each diagnostic has a message, a hint and the fragment where it happened. A site logs them and keeps going.
A build renders in strict mode and stops on errors:

```kotlin
renderDocument(name, descriptor, RenderOptions(strict = true)).requireNoErrors()
```

### Passes

A `DocumentPass` changes the resolved document after numbering, for example to render formulas or citations.
Passes are given in `RenderOptions(passes = ...)` or provided by a context plugin as content of type
`snark.documentPass`, and run in ascending `order`. A pass returns `document.copy(bodyHtml = ...)` and must keep
label anchors intact.

### Export

`ExportPageContext` renders a document for a single output directory, without a site. Files of the document
directory are linked relative to the document file (`figures/plot.png`); links to other pages use `site.baseUrl`
from the metadata:

```kotlin
val export = ExportPageContext(context, "article".asName())
val resolved = export.renderDocument(data, "article".asName(), descriptor, RenderOptions(strict = true))
```

## Templates

Document text is processed with [FreeMarker](https://freemarker.apache.org/) after rendering. Available values:

| Expression                         | Result                                                          |
|------------------------------------|-----------------------------------------------------------------|
| `${documentName}`                  | Document route                                                  |
| `${section(level)}`, `${section(level, "key")}` | Next number of the section level, continuous through the document |
| `${label("counter")}`, `${label("counter", "key")}` | Next value of a named counter, with anchor     |
| `${caption("counter")}`, `${caption("counter", "key")}` | The same label shown by the counter rule: `Figure 3` |
| `${ref("key")}`                    | Link to a labelled section or item, showing its number          |
| `${documentRef("path")}`           | Link to a file in the document directory                        |
| `${resolveRef("path")}`, `${resolvePageRef("name")}`, `${homeRef}` | Site links, as in [snark-html](../snark-html/docs/links.md) |
| `${documentMeta.key}`, `${documentMeta.get('key')}` | Value from `documentMeta`                      |

```markdown
## ${section(1, "sec-methods")} Methods

### ${section(2)} Data

**Definition ${label("definition", "def-tree")}.** A content tree is $D = (\delta, \beta)$.

By definition ${ref("def-tree")}, see section ${ref("sec-methods")} and figure ${ref("fig-plot")}.

<figure>
<img src="${documentRef("figures/plot.png")}" alt="Plot">
<figcaption>Figure ${label("figure", "fig-plot")}. A plot.</figcaption>
</figure>
```

A key becomes the anchor of the item, so `${ref(...)}` can point to items defined later in the document. Numbering is
continuous through the document: each counter (and each section level) starts from `1` and is never reset. A reference
is filled in after the document is rendered, so the document is not rendered twice.
Text inside code blocks and inline code is not processed.

Other modules add functions through a `TemplateFunctionProvider` given by a context plugin (content type
`snark.templateFunction`); `snark-cite` adds `cite` and `bibliography` this way. A built-in function keeps its name.

In an equation, put the label into `\tag{}`: `\tag{${label("equation", "eq-key")}}`.

`${caption(...)}` writes the number with the prefix and format of its counter, so the wording is not repeated in the
text and can be changed in one place. The rules are in the document metadata; a prefix is one string or a string per
language, chosen by `language`. Without a rule a caption is the number alone. `${label(...)}` and `${ref(...)}`
always show the bare number.

```yaml
documentMeta:
  language: en
  numbering:
    default: { format: "{n}" }
    counters:
      figure: { prefix: { ru: "Рисунок", en: "Figure" } }   # ${caption("figure")} gives "Figure 3"
      equation: { format: "({n})" }                         # ${caption("equation")} gives "(3)"
```

A journal profile supplies the same rules for all its articles through `RenderOptions.meta`, which `renderDocument`
and `document` accept; see [snark-package](../snark-package/README.md). This metadata lies under the document
metadata for captions only: templates do not see it as `documentMeta`.

The generated HTML uses `snark-figure`, `snark-image`, `snark-figure-caption`, `snark-label`, `snark-section` and
`snark-ref` CSS classes, as well as `title`, `author`, `author-name` and `author-affiliation`.

Labels and references carry data attributes for tools that read the HTML. They do not change the visible text:

```html
<a class="snark-label" id="fig-tree" href="#fig-tree" data-snark-counter="figure" data-snark-number="3">3</a>
<a class="snark-section snark-label" id="sec-names" href="#sec-names" data-snark-counter="section[2]" data-snark-number="2.1">1</a>
<a class="snark-ref" href="#fig-tree" data-snark-counter="figure">3</a>
```

For a section, `data-snark-number` joins the numbers of the upper levels with its own number.

## See also

* [snark-html](../snark-html) — parsing data and building sites
