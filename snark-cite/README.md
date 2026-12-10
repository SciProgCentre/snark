# Module snark-cite

Citations and reference lists: bibliography files and formatting by a CSL style

## Usage

## Artifact:

The Maven coordinates of this project are `space.kscience:snark-cite:0.3.0-dev-4`.

**Gradle Kotlin DSL:**
```kotlin
repositories {
    maven("https://repo.kotlin.link")
    mavenCentral()
}

dependencies {
    implementation("space.kscience:snark-cite:0.3.0-dev-4")
}
```

## Bibliography files

An author keeps the sources of a document in BibTeX (`.bib`) or CSL-JSON (`.json`), in UTF-8. Both are read into
CSL-JSON items:

```kotlin
val items: Map<String, CslItem> = readBibliography(packageDirectory.resolve("references.bib")).items()
val item = items.getValue("peng2011")   // sources are kept in the order of the file
item["title"]                           // a variable given as a string or a number
item["DOI"]
item["language"]                        // BibTeX `language` or `langid` (`russian` becomes `ru`)
item.json                               // the whole CSL-JSON item: authors, dates
```

A file that can't be read fails with `BibliographyParseException`, which names the file and, for BibTeX, the line.

## Citations in the text

With the `SnarkCite` plugin in the context, document templates get three functions:

| Function | Result |
|----------|--------|
| `${cite("peng2011")}`, `${cite("peng2011", "baker2016")}` | a citation of one or several sources |
| `${citeAt("peng2011", "с. 12")}` | a citation with the place in the source |
| `${bibliography()}` | the place of the reference list |

They write empty markers (`<span class="snark-cite" data-keys="…">`, `<section class="snark-bibliography">`), which
are filled when the whole document is rendered. The plugin also adds the pass that does it, `CitePass`. The pass
takes its settings from the metadata of the document: for a package these are the manifest and the journal
profile.

```yaml
# document.yaml of the package
bibliography: references.bib          # a file of the package, BibTeX or CSL-JSON

# profile.yaml of the journal
citation:
  style: csl/snark-numeric.csl        # relative to the profile directory
  locale: ru-RU                       # the locale file csl/locales-ru-RU.xml lies next to the style
```

```kotlin
val context = Context {
    plugin(SnarkHtml)
    plugin(SnarkCite)
}
// in a site: allPackageDocuments { id -> … } of snark-package passes the manifest and the profile
val document = renderDocument(name, pkg.document, pkg.renderOptions(profile))
document.bibliography           // entries with their CSL-JSON items, in the order of the list
document.labels["ref-peng2011"] // every entry is a label of the counter `reference`
```

Another profile with another `citation.style` changes the citations and the list without a change in the package.

A citation becomes a link to its entry (`[3]`); the list is an `<ol>` of entries with the id `ref-<key>`, a
`https://doi.org/…` link for a source with a DOI (unless the style prints the DOI itself) and links back to the
citations. Problems are diagnostics:

| Code | Severity | Meaning |
|------|----------|---------|
| `cite.key.unknown` | error | a cited key is not in the bibliography file; the text shows `[??]` |
| `cite.source.missing` | error | the document cites sources but names no bibliography file, or the file is absent |
| `cite.source.parse` | error | the bibliography file can't be parsed; the location has the line |
| `cite.style` | error | the style or its locale file can't be used |
| `cite.mixed` | error | the document has both citations and a hand-written list of `reference` labels |
| `cite.bibliography.missing` | warning | citations without the list function; the list is added at the end |
| `cite.unused` | info | a source of the file is not cited and is not listed |

## Formatting

A `CiteEngine` formats citations and the reference list by a CSL style. `CiteprocEngine` does it with
citeproc-java:

```kotlin
val result = CiteprocEngine().format(
    items,
    citations = listOf(CitationCluster(listOf("peng2011")), CitationCluster(listOf("knuth2007"), locator = "с. 12")),
    style = profileDirectory.resolve("csl/snark-numeric.csl"),
    locale = "ru-RU",
)
result.citations     // "[1]", "[2, с. 12]": one text per cluster
result.entries       // the list in the order of the style: key, number, formatted html, the CSL item
```

Only cited sources get into the list; a numeric style numbers them by the first mention. The terms of a style
("и др.", "С.") come from the CSL locale file `locales-<locale>.xml` in the directory of the style, so a journal
profile holds both files. Given names in Cyrillic are shortened to initials when the style uses initials. A
missing style, a missing locale file and an unknown key fail with `CiteStyleException`.

The API is in the `space.kscience.snark.cite` package.
