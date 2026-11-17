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
`plainSummary`, `keywords`), in the package language. A contributor name written as `Family, Given` becomes a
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
