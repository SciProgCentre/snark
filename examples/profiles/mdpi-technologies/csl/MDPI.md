# MDPI citation style

MDPI journals cite by the MDPI style (numeric, in brackets). The style file is not kept in this repository: the CSL
style repository is licensed under CC BY-SA 3.0, and the terms of redistribution are not checked yet.

To use it:

1. Download `multidisciplinary-digital-publishing-institute.csl` from the CSL style repository,
   <https://github.com/citation-style-language/styles>.
2. Put it into this directory. A style takes its terms from `locales-<locale>.xml` next to it; `locales-en-US.xml`
   here is a small locale of this project. The full one is `locales-en-US.xml` of the CSL locale repository,
   <https://github.com/citation-style-language/locales> (also CC BY-SA 3.0).
3. Set `citation.style: csl/multidisciplinary-digital-publishing-institute.csl` in `profile.yaml`.

Until then the profile uses `snark-numeric.csl`, a small numeric style of this project.
