# PDF engine spike (R0-08 T1, decision D1)

Date: 2026-11-16. Machine: Windows 11, no Python. The spike code (a throwaway test that wrote the print HTML and a
PDFBox inspection) is not in the repository, as the spec requires.

## Input

One print HTML of the example article, written from `ResolvedDocument` rendered for export with `SnarkCite` and
`SnarkMath`: a title block from the manifest (titles ru/en, author, abstract, keywords, license, DOI placeholder),
the body with **387 MathML formulas** and the two diagram SVGs, figures linked relatively. Styles: the profile's
`article.css` and `print.css` plus spike additions (`@page` margin boxes for the running head and `page / pages`,
Times New Roman and Cambria Math, `orphans`/`widows`, URLs of external links after the link text, screen-only parts
hidden).

The spec asks for three articles; only one real article exists (the other example documents are a few lines of
lorem ipsum), so the spike used one. Repeat on the partner journal's articles when they arrive (D6).

## Candidates

| Criterion | Chromium headless (Edge 157) | WeasyPrint 70.0 | Typst 0.15.1 |
|-----------|------------------------------|-----------------|--------------|
| Input | the print HTML as is | the print HTML as is | a second writer from the document tree (spike: hand-written excerpt) |
| Formulas (MathML) | all 387 drawn (Cambria Math) | **not supported**: each formula is printed as flat text followed by its TeX annotation | own math syntax: TeX must be converted to Typst math |
| Running head, page numbers | yes, CSS `@page` margin boxes, `counter(pages)` | yes | yes (template code) |
| Bookmarks from headings | yes (`--generate-pdf-document-outline`), 10 | yes, 10 | yes |
| Internal links | 105 link annotations to named destinations | 105 | yes; references are Typst's own |
| Numbering = HTML | by construction (same HTML) | by construction | no: Typst numbers itself; numbers would have to be passed explicitly |
| Fonts with Cyrillic | embedded subsets, Cyrillic correct | embedded subsets | embedded subsets |
| Diagrams (SVG) | yes | yes | yes |
| Orphans/widows, breaks | supported (`orphans`, `widows`, `break-*`) | supported | native |
| Hyphenation | `hyphens: auto` not visible for Russian in the output | supported (pyphen) | native, good |
| Tagged PDF | yes (structure tree) | partial | yes (PDF/UA-1 available) |
| PDF/A-2b | **no** | yes (`--pdf-variant pdf/a-2b`, `pdfaid` 2B in XMP) | yes (`--pdf-standard a-2b`) |
| Metadata | title from `<title>`; creation date = now; no author/keywords | title; no dates | title, author, fixed date from the document |
| Repeated build | identical after normalizing `/CreationDate`, `/ModDate`, trailer `/ID` and structure ids `(node…)` | byte-identical | byte-identical |
| Time (whole article / excerpt) | 3.8 s | 23 s (14 s on a second run) | 0.15 s (excerpt only) |
| Dependency | an installed Chromium, Chrome or Edge | one 31 MB executable (or Python + Pango) | one 22 MB executable |

Snapshots of the problem spots: [WeasyPrint prints MathML as text](pdf-engine/weasyprint-mathml.png);
[Chromium: equation number under the formula](pdf-engine/chromium-equation-number.png) and
[a diagram filling a page](pdf-engine/chromium-diagram-page.png) — both are print CSS, not the engine;
[Typst excerpt: its own reference text "рисунок Рисунок 1"](pdf-engine/typst-excerpt.png).

## Findings

- Only Chromium shows the formulas without extra work: MathML Core is its native path. WeasyPrint would need every
  formula as an SVG for the PDF only (a second math renderer); Typst would need a TeX → Typst math converter.
- Chromium (since 131) supports CSS page margin boxes, so the running head and `page / pages` come from the
  profile's print CSS, as the spec wants.
- Chromium can't write PDF/A. Its PDF is reproducible only after normalization; the normalization rule found here
  is dates, the trailer `/ID` and the `(node…)` ids of the structure tree.
- Typst gives the best typography, PDF/A and reproducibility, but needs a second writer with explicit numbers —
  the HTML/PDF agreement would no longer hold by construction.

## Decision (recommendation, to be confirmed by the owner)

- **READER PDF: Chromium headless** behind `PdfExporter` (`chromium-<version>`), found as Chrome, Chromium or Edge
  on the usual paths, the `PATH`, an environment variable or a parameter. Metadata (author, keywords, language,
  fixed date from the manifest) is written afterwards with Apache PDFBox (T5); the reproducibility test normalizes
  dates, `/ID` and structure ids (T6/acceptance).
- **ARCHIVE (PDF/A-2b): not in R0** — `supports(ARCHIVE) = false`; R1 backlog. Candidates for R1: WeasyPrint
  with formulas as SVG for the PDF, or a Typst writer.
- Print CSS work for T4: equation numbers to the right of display formulas, large diagrams scaled to the page,
  the figure caption kept with its figure.
