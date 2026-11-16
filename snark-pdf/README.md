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

`ChromiumPdfExporter` prints with Chromium headless: an installed Google Chrome, Chromium or Microsoft Edge. It
draws MathML, takes the running head and page numbers from the CSS `@page` rules of the profile and makes
bookmarks from the headings:

```kotlin
val diagnostics = ChromiumPdfExporter().export(request, Path("build/snark/article.pdf"))
```

The browser is the one named by `SNARK_CHROMIUM`, otherwise the first of Chrome, Chromium or Edge on the `PATH`
or in its usual installation place. Without a browser the export gives `pdf.engine.missing` with what to install;
a failed print gives `pdf.engine` with the last lines of the browser output. The engine id, such as `chromium-157`,
is written to the build manifest.

## Metadata

After printing, `writePdfMetadata` (Apache PDFBox) writes the metadata of the manifest into the PDF: title,
authors, abstract, keywords and language in the package language, and the same values as XMP. The creation and
modification date is the manifest `date` (`YYYY-MM-DD`); without it the PDF has no date, never the time of the
build. The document id comes from the version hash of the package, so two builds of the same version give the same
file up to what the engine itself varies (for Chromium, the ids of its structure tree).
