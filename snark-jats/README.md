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

The front matter comes from the profile (`journal.title`, `journal.issn`, `journal.publisher`) and the manifest
(`id`, `doi`, `type`, `title`, `contributors` with their affiliations, `date`, `license`, `abstract`,
`plainSummary`, `keywords`), in the package language. Texts in other languages are translations:
`trans-title-group`, `trans-abstract` with `xml:lang`, a `kwd-group` per language, and `name-alternatives` for a
contributor name given in several languages. A contributor name written as `Family, Given` becomes a
structured name; other forms are kept as one string. CRediT roles get the CRediT vocabulary; the license is linked
by its SPDX page.

The same package gives the same bytes: attributes in a fixed order, an indent of two spaces, UTF-8 and `\n` line
ends. What is missing for a valid article is reported: `jats.issn.missing` (the profile has no ISSN) and
`jats.metadata` (the manifest `date` is not `YYYY-MM-DD`).

## Validation

`writeJats` validates the file it writes and returns the problems as `jats.schema` diagnostics with line and
column; pass `JatsOptions(validate = false)` to skip it. `validateJats(file)` validates any file. The schema is
the JATS 1.4 Journal Publishing XSD with MathML 3, bundled with the module (public domain; MathML under the W3C
license), so validation needs no network.

## Body

The body is converted from the rendered HTML. Headings of the top level open sections (`sec`), nested by their
level; a section heading of SNARK gives the section its `id` (the label key) and its `label` (the number).
Content before the first heading stands in the body itself.

| HTML | JATS |
|------|------|
| `p` | `p` |
| `em`/`i`, `strong`/`b`, `code`, `sub`, `sup` | `italic`, `bold`, `monospace`, `sub`, `sup` |
| external `a` | `ext-link ext-link-type="uri"` |
| `ul`, `ol`, `li` | `list list-type="bullet"`/`"order"`, `list-item` |
| `blockquote` | `disp-quote` |
| `div`, `section`, `span` | their content only |
| `figure` with a label | `fig` (`table-wrap` for a table, `boxed-text` for a listing) with `id`, `label` and `caption` |
| `img` in a figure, elsewhere | `graphic` with `alt-text`, `inline-graphic` |
| `table` | `table-wrap` with the XHTML table model of JATS |
| `pre > code`, `pre` | `code` with `language`, `preformat`; boxed if labelled |
| `.math` (inline formula) | `inline-formula` with `mml:math` |
| `.math-block`, `.snark-equation` | `disp-formula` with `id` and `label` if labelled, and `mml:math` |
| a labelled paragraph (definition, proposition, …) | `statement` with `id`, `label` and `title` |
| `a.snark-ref`, `a.snark-cite-ref` | `xref` with `ref-type` by the object: `fig`, `table`, `sec`, `statement`, `disp-formula`, `bibr`, `other` |
| `script`, `style`, elements with `hidden` | left out |
| `details.snark-diagram-source` | left out (the source is in the package) |

Nothing is lost silently: an element without a rule gives the warning `jats.unmapped` with its tag, an excerpt and
the fragment, and its text is kept (in a `p` for a block).

The `id` of an object is its label key and its `label` is the number of the `LabelIndex`; the visible caption prefix
(`**Figure 1.**`) is left out of the `caption`. A paragraph that opens a `div` makes the whole `div` its statement,
and a title in parentheses after the label (`**Definition 1** (Tree).`) becomes the `title`; a block of a statement other than a paragraph (a display formula) stands in its own `p`, as
JATS requires. A figure with a
`.figure-static` view is written with that view only. Graphic links are the image paths with
`JatsOptions.graphicBase` before them.

The MathML of `snark-math` is copied with the `mml` prefix, with its TeX annotation, on one line. A formula without
MathML (no math pass, or a formula that could not be rendered) is written as TeX in `tex-math`.

## Back matter

The reference list of `snark-cite` moves from the body to `back/ref-list`, with the heading before it as the
`title`. Each entry is `ref id="ref-KEY"` with its number, `mixed-citation` (the formatted entry as text) and
`element-citation` from its CSL data: authors and editors, title, source, year, volume, issue, pages, publisher,
DOI and URL. CSL types map to `publication-type`: `article-journal` → `journal`, `book` and `chapter` → `book`,
`paper-conference` → `confproc`, `webpage` → `web`, `software`, `dataset` → `data`, others → `other`. A list
written by hand (items numbered with the `reference` counter) gives `mixed-citation` only.

The declarations of the manifest, in the package language:

| Manifest | JATS |
|----------|------|
| `declarations.funding` | `article-meta/funding-group/funding-statement` |
| `declarations.conflicts` | `back/fn-group/fn fn-type="coi-statement"` |
| `declarations.dataAvailability`, `codeAvailability`, `artifacts` | `back/sec sec-type="data-availability"`: the statements and a `ref-list` with `element-citation publication-type="software"` (code) or `"data"` |
| `declarations.ai` | `back/notes notes-type="ai-statement"`: the statement and the tools | A reference whose target is not in the article (an unknown label) is kept as
text with the warning `jats.xref.unresolved`.
