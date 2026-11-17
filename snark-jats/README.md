# Module snark-jats

JATS 1.4 XML of an article from its rendered document, the package manifest and the journal profile

## Usage

## Artifact:

The Maven coordinates of this project are `space.kscience:snark-jats:0.3.0-dev-4`.

**Gradle Kotlin DSL:**
```kotlin
repositories {
    maven("https://repo.kotlin.link")
    mavenCentral()
}

dependencies {
    implementation("space.kscience:snark-jats:0.3.0-dev-4")
}
```

## JATS XML

`writeJats` writes the article as JATS 1.4 XML (Journal Publishing tag set) for archives, aggregators and
deposits. It is written from the same rendered document as the page, with the package manifest and the journal
profile:

```kotlin
val diagnostics = writeJats(document, pkg, profile, Path("build/snark/article.xml"))
```

The same package gives the same bytes: attributes in a fixed order, an indent of two spaces, UTF-8 and `\n` line
ends. The `id` of an object is its label key, so ids do not depend on the build.

## Validation

`writeJats` validates the file it writes and returns the problems as `jats.schema` diagnostics with line and
column; pass `JatsOptions(validate = false)` to skip it. `validateJats(file)` validates any file. The schema is
the JATS 1.4 Journal Publishing XSD with MathML 3, bundled with the module (public domain; MathML under the W3C
license), so validation needs no network.

## Front matter

Texts are written in the package language; other languages are translations.

| Source | JATS |
|--------|------|
| profile `id`, `journal.title`, `journal.issn`, `journal.publisher` | `journal-meta`: `journal-id`, `journal-title-group` with `trans-title-group`, `issn`, `publisher` |
| manifest `id`, `doi` | `article-id pub-id-type="publisher-id"`, `"doi"` |
| `type`, `language` | `article-type`, `xml:lang` of `article` |
| `title` | `title-group`: `article-title`, `trans-title-group xml:lang` |
| `contributors` | `contrib-group/contrib`: `contrib-id` (ORCID), `name` or `string-name` (`name-alternatives` for several languages), `role` with the CRediT vocabulary, `email`, `xref` to `aff`; `corresp="yes"` |
| affiliations of the contributors | `aff id="aff-N"` with `institution` and the ROR `institution-id` |
| `date` | `pub-date` (`pub-date-not-available` without it) |
| `license` | `permissions/license/ali:license_ref` with the SPDX page |
| `abstract`, `plainSummary` | `abstract`, `abstract abstract-type="plain-language-summary"`; `trans-abstract xml:lang` |
| `keywords` | `kwd-group xml:lang` per language |
| `declarations.funding` | `funding-group/funding-statement` |

A contributor name written as `Family, Given` becomes a structured name; other forms are kept as one string.

## Body

Headings of the top level open sections (`sec`), nested by their level; a section heading of SNARK gives the section
its `id` and its `label` (the number). Content before the first heading stands in the body itself.

| HTML | JATS |
|------|------|
| `p` | `p` |
| `em`/`i`, `strong`/`b`, `code`, `sub`, `sup` | `italic`, `bold`, `monospace`, `sub`, `sup` |
| external `a` | `ext-link ext-link-type="uri"` |
| `ul`, `ol`, `li` | `list list-type="bullet"`/`"order"`, `list-item` |
| `blockquote` | `disp-quote` |
| `div`, `section`, `span` | their content only |
| `figure` with a label | `fig` (`table-wrap` for a table, `boxed-text` for a listing) with `id`, `label` and `caption` |
| `img` in a figure (a diagram SVG too), elsewhere | `graphic` with `alt-text`, `inline-graphic` |
| `table` | `table-wrap` with the XHTML table model of JATS |
| `pre > code`, `pre` | `code` with `language`, `preformat`; boxed if labelled |
| `.math` (inline formula) | `inline-formula` with `mml:math` |
| `.math-block`, `.snark-equation` | `disp-formula` with `id` and `label` if labelled, and `mml:math` |
| a labelled paragraph (definition, proposition, …) | `statement` with `id`, `label` and `title` |
| `a.snark-ref`, `a.snark-cite-ref` | `xref` with `ref-type` by the object: `fig`, `table`, `sec`, `statement`, `disp-formula`, `bibr`, `other` |
| `script`, `style`, elements with `hidden` | left out |
| `details.snark-diagram-source` | left out (the source is in the package) |

The `label` of an object is the number of the `LabelIndex`; the visible caption prefix (`**Figure 1.**`) is left
out of the `caption`. A paragraph that opens a `div` makes the whole `div` its statement, and a title in parentheses
after the label (`**Definition 1** (Tree).`) becomes the `title`; a display formula of a statement stands in its
own `p`, as JATS requires. A figure with a `.figure-static` view is written with that view only. Graphic links are
the image paths with `JatsOptions.graphicBase` before them.

The MathML of `snark-math` is copied with the `mml` prefix and its TeX annotation. A formula without MathML (no
math pass, or a formula that could not be rendered) is written as TeX in `tex-math`.

## Back matter

| Source | JATS |
|--------|------|
| reference list of `snark-cite` and its heading | `ref-list` with `title`; `ref id="ref-KEY"` with `label`, `mixed-citation` and `element-citation` |
| a reference list by hand (`reference` counter) | `ref` with `label` and `mixed-citation` |
| `declarations.conflicts` | `fn-group/fn fn-type="coi-statement"` |
| `declarations.dataAvailability`, `codeAvailability`, `artifacts` | `sec sec-type="data-availability"`: the statements and a `ref-list` of `element-citation publication-type="software"` (code) or `"data"` |
| `declarations.ai` | `notes notes-type="ai-statement"`: the statement and the tools |

`element-citation` comes from the CSL data of an entry: authors and editors, title, source, year, volume, issue,
pages, publisher, DOI and URL. CSL types map to `publication-type`: `article-journal` → `journal`, `book` and
`chapter` → `book`, `paper-conference` → `confproc`, `webpage` → `web`, `software`, `dataset` → `data`, others →
`other`.

## Diagnostics

Nothing is lost silently:

| Code | Meaning |
|------|---------|
| `jats.unmapped` | an HTML element has no rule; its text is kept (in a `p` for a block) |
| `jats.xref.unresolved` | a reference has no target in the article (an unknown label); its text is kept |
| `jats.issn.missing` | the profile has no ISSN, which JATS requires |
| `jats.metadata` | the manifest `date` is not `YYYY-MM-DD` |
| `jats.schema` | the file is not valid by the bundled schema |

`jats.unmapped` and `jats.xref.unresolved` are located by the fragment of the nearest preceding label, `jats.schema`
by line and column of the file.
