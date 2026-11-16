# Module snark-pdf

PDF of an article from its rendered document: the print HTML and the PDF exporter interface

## Usage

## Artifact:

The Maven coordinates of this project are `space.kscience:snark-pdf:0.3.0-dev-4`.

**Gradle Kotlin DSL:**
```kotlin
repositories {
    maven("https://repo.kotlin.link")
    mavenCentral()
}

dependencies {
    implementation("space.kscience:snark-pdf:0.3.0-dev-4")
}
```

## Print HTML

The PDF of an article is printed from the same rendered document as its page, so numbers and references are the
same. `writePrintHtml` writes the page to print:

```kotlin
val request = PdfRequest(document, pkg, profile)   // document rendered for export
val file = writePrintHtml(request, buildDirectory.resolve("pdf"))   // build/pdf/print.html
```

The file has a title block from the manifest and the profile — journal, titles in every language (the package
language first), authors with numbered affiliations, abstracts, keywords, license, DOI (or a note that it is
assigned on publication) and `date` — and then the body. The style sheets of the profile (`theme.stylesheets`,
then `theme.print`) are inside the page; fonts and images they use become data URIs.

Printing needs no network: scripts and frames are removed, an image of another site becomes a link, and external
style sheets and fonts (such as an `@import` of a web font service) are dropped. Ship the fonts of the journal in
the profile (`theme/fonts/`) to have them in the PDF. Images of the document are copied next to the file.

Classes of the title block: `snark-title-block`, `snark-journal`, `snark-title`, `snark-authors`, `snark-author`,
`snark-affiliations`, `snark-abstract`, `snark-keywords`, `snark-publication` (`snark-license`, `snark-doi`,
`snark-date`); the body is in `main.snark-article`.

## Exporters

A `PdfExporter` turns the print HTML into a PDF with an external engine; a plugin provides it as `snark.pdfExporter`
content. `PdfVariant.READER` is the PDF for readers; `ARCHIVE` (PDF/A-2b) is not available in R0.
