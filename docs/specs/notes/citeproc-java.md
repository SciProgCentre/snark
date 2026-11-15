# citeproc-java for `snark-cite` (decision D2)

R0-06 T1, 2026-11-15. Checked: `de.undercouch:citeproc-java:3.5.2` (the latest 3.x on Maven Central).

## Decision

**Take citeproc-java.** The engine and all its dependencies have permissive licences, it is pure Java, and it
formats the GOST style for all ten trial records with correct numbering. The fallback `PandocCiteEngine` is not
needed in R0; `CiteEngine` stays an interface so it can be added later.

Three conditions follow from the check; they are tasks for R0-06 T2–T5, not obstacles:

1. Locale files are not part of the engine and are CC BY-SA 3.0. `snark-cite` must not depend on
   `org.citationstyles:locales`; it gives the locale to the engine through its `LocaleProvider` (see Licences).
2. Given names in Cyrillic are not shortened to initials. `snark-cite` has to do it before the engine is called
   (see Trial, defect 1).
3. The entry must be taken in HTML output; the text output glues the number to the entry.

## Licences

| Artifact | Licence | Needed at run time |
|----------|---------|--------------------|
| `de.undercouch:citeproc-java:3.5.2` | Apache-2.0 | yes |
| `org.jbibtex:jbibtex:1.0.20` | BSD 3-Clause ("New BSD") | yes (BibTeX reader) |
| `org.antlr:antlr4-runtime:4.12.0` | BSD-3-Clause | yes |
| `org.apache.commons:commons-lang3:3.20.0` | Apache-2.0 | yes |
| `org.apache.commons:commons-text:1.15.0` | Apache-2.0 | yes |
| `org.yaml:snakeyaml:2.6` | Apache-2.0 | yes |
| `org.citationstyles:locales` | CC BY-SA 3.0 | optional, not a dependency of the engine |
| `org.citationstyles:styles` | CC BY-SA 3.0 | optional, not a dependency of the engine |

The licences are those declared in the POM of each artifact or of its parent POM. There is no copyleft code among
the run-time dependencies. The engine jar contains no style and no locale files.

A style needs a locale (terms such as "et al.", "ed.", month names). The engine asks a `LocaleProvider` for it;
the default one reads the `locales` artifact from the class path. Options for `snark-cite`:

- **recommended:** a provider that reads `locales-<lang>.xml` from the journal profile, next to the style file. The
  profile owner downloads both files, as `csl/GOST.md` of the example profile already describes for the style;
- for tests and the example profile: a small locale file of this project with the terms that the project style
  uses, under the project licence.

Adding `org.citationstyles:locales` as a dependency would be simpler, but it brings CC BY-SA content into every
distribution; that needs a separate decision of the owner.

## Trial

Ten records were formatted with `gost-r-7-0-5-2008-numeric.csl` (downloaded for the trial, not committed) and the
locale `ru-RU`: journal articles in English and Russian, books with an author and with editors, a chapter,
conference papers in English and Russian, a web page, software, a thesis. They were cited in a fixed order, then
three of them as one cluster.

Result: every record is formatted; the numbers follow the first mention; a cluster is sorted (`[1,2,3]`).

```text
1. Иванов Иван Иванович и др. Методы воспроизводимых вычислений в физике // Программирование. 2020. Т. 46, № 3. Сс. 15–27.
2. Peng R. D. Reproducible research in computational science // Science. 2011. Т. 334, № 6060. Сс. 1226–1227.
3. Кнут Дональд Э. Искусство программирования. Т. 1. Основные алгоритмы. 3 изд. М.: Вильямс, 2007. 720 с.
4. Implementing Reproducible Research / под ред. Stodden V., Leisch F., Peng R. D. Boca Raton: CRC Press, 2014. 448 с.
5. Xie Y. knitr: A comprehensive tool for reproducible research in R // Implementing Reproducible Research / под ред. Stodden V., Leisch F., Peng R. D. Boca Raton: CRC Press, 2014. Сс. 3–32.
6. Kluyver T., Ragan-Kelley B., Pérez F. Jupyter Notebooks — a publishing format for reproducible computational workflows // Positioning and Power in Academic Publishing: Players, Agents and Agendas. Amsterdam: IOS Press, 2016. Сс. 87–90.
7. Нозик Александр Аркадьевич. Декларативный анализ данных в физическом эксперименте // Труды 62-й Всероссийской научной конференции МФТИ. Долгопрудный: МФТИ, 2019. Сс. 101–104.
8. Citation Style Language 1.0.2 specification [Электронный ресурс]. 2024. URL: https://docs.citationstyles.org/en/stable/specification.html (дата обращения: 15.11.2026).
9. Nozik A. DataForge: a framework for automated data processing. SciProgCentre, 2025.
10. Петров П. П. Модели и методы управления научными данными: дис. … канд. физ.-мат. наук. М.: МГУ, 2018. 154 с.
```

Differences from what GOST R 7.0.5-2008 expects:

| # | Observation | Cause | What to do |
|---|-------------|-------|------------|
| 1 | Cyrillic given names stay in full (`Иванов Иван Иванович`), Latin ones become initials (`Peng R. D.`). With initials in the source the entry is right (record 10) | engine: `initialize-with` does not shorten Cyrillic names | shorten given names to initials in `snark-cite` when the style asks for initials, or require initials in the source and check it |
| 2 | `Сс. 15–27` instead of `С. 15–27` | the style and the `ru-RU` locale (plural short form of "page") | correct the term in the locale file of the profile |
| 3 | Russian terms in records in English (`Т. 334`, `под ред.`) | CSL 1.0 formats the whole list in one locale; the `language` field of a record is not used | accept in R0; GOST with the language of the source needs a style with per-language branches |
| 4 | Five authors give `Иванов … и др.` | the style (et al. rule) | accept |
| 5 | The software version is not shown | the style | accept |
| 6 | In text output the number is glued to the entry (`1.Иванов`) | the text output drops the layout of `second-field-align`; HTML output has separate blocks | use HTML output and take the entry from `csl-right-inline` |

Only the first row is a limitation of the engine. Rows 2–5 are the same in any CSL processor with this style.

The project style `examples/profiles/snark-journal-se/csl/snark-numeric.csl` is also accepted by the engine. It
has defects of its own, to correct in R0-06 T3: no full stop after an author given in full, an empty ` // ` group
for a record without a container title, a lower-case page label.

## How the check was done

A scratch Gradle project outside the repository resolved the dependency, printed the licences from the POM files
and ran the ten records through `CSL(provider, style, "ru-RU")` with `makeCitation` and `makeBibliography`. Nothing
of it is committed: the trial needs the GOST style and the locale files, which are CC BY-SA.
