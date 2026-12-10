# MDPI citation style

MDPI journals cite by the MDPI style: numeric, in brackets (`[1,2]`). The profile uses
`multidisciplinary-digital-publishing-institute.csl` of the CSL style repository,
<https://github.com/citation-style-language/styles>, licensed under CC BY-SA 3.0 (owner decision 2026-12-10).

The copy here is changed, as its first comment says, so that the references match the reference guide of MDPI
(<https://www.mdpi.com/authors/references>) when SNARK renders them with citeproc-java: dates have spaces between
their parts, a book ends with its year, and the title of a web page ends with a period.

The style takes its terms from `locales-en-US.xml` next to it, a small locale of this project with the terms of this
style and of `snark-numeric.csl`.

For the style to give "Available online: … (accessed on …)", a web resource is an `@online` entry of BibTeX with
`url` and `urldate`; a conference paper has the name of the conference in `booktitle` without "Proceedings of the",
which the style adds.
