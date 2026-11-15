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

The API is in the `space.kscience.snark.cite` package.
