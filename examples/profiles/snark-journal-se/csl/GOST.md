# GOST R 7.0.5-2008 citation style

The journal cites by GOST R 7.0.5-2008 (numeric). The style file is not kept in this repository: the CSL style
repository is licensed under CC BY-SA 3.0, and the terms of redistribution are not checked yet.

To use it:

1. Download `gost-r-7-0-5-2008-numeric.csl` from the CSL style repository,
   <https://github.com/citation-style-language/styles>.
2. Put it into this directory. A style takes its terms from the locale file `locales-<locale>.xml` next to it;
   `locales-ru-RU.xml` here is a small locale of this project. The full one is `locales-ru-RU.xml` of the CSL locale
   repository, <https://github.com/citation-style-language/locales> (also CC BY-SA 3.0).
3. Set `citation.style: csl/gost-r-7-0-5-2008-numeric.csl` in `profile.yaml`.

Until then the profile uses `snark-numeric.csl`, a small numeric style of this project.
