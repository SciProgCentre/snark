# Measurements for section 7 of the paper (R1-14)

The numbers of section 7 of the paper "Typed Content Trees, Derivation Graphs and Late Link Binding" (MDPI
Technologies), measured on the package `examples/packages/snark-model`.

## The whole evaluation (T5)

`scripts/paper-eval.sh [runs]` runs everything below in one go and writes `build/paper-eval/result.md` (a header with
the commit and the versions of the JDK, Pandoc, the PDF browser and mermaid-cli, the conditions, and the tables for
sections 7.2–7.5) and `result.json`. Its exit code is the number of failed conditions:

1. the topology tests of R1-11 (run again): no mismatches, leaks or violations;
2. graph statistics of the paper and the three G0 articles: no cycles;
3. two builds of the paper: HTML and JATS byte-equal, PDF equal after normalizing its structure-tree ids;
4. retargeting: no source line changed, every build succeeds;
5. recomputation: every edit gets its class, `outsideImpact` and `staleFormulas` are 0.

## Retargeting (section 7.5, T3)

`node scripts/paper-retarget.mjs` builds the package as HTML, PDF and JATS five times under `mdpi-technologies` and
five times under `snark-journal-se`, the profiles taking turns, checks it offline under each and writes
`build/paper-eval/retarget.json`. The profile is chosen with `--profile`; the package names `mdpi-technologies`.

Run of 2026-12-09 (commit after `39358a5`, Windows 11, Java 23, Chromium 158):

| Metric | `mdpi-technologies` | `snark-journal-se` |
|--------|---------------------|--------------------|
| `sourceLinesChanged` | 0 | 0 |
| `profileLines` (profile, citation style, theme) | 178 (`profile.yaml` 50, CSL style 68, locale 60; no theme) | 629 (`profile.yaml` 83, CSL style 68, locale 60, stylesheets 402, Mermaid 16) |
| `profileHours` | [OWNER: hours spent on the MDPI profile] | — |
| `diagnosticsDiff` | none | 3 errors `manifest.required`: no `title.ru`, `abstract.ru`, `keywords.ru` |
| `buildTime`, median of 5 (min–max) | 7.2 s (4.3–8.1) | 7.4 s (7.2–9.1) |
| Build exit codes | 0 in all runs | 0 in all runs |

How to read them:

- **The source is not edited.** Moving the paper from one journal to the other changes no line of the package: the
  journal is a layer (problem P6).
- **Formatting moves with the profile; content is checked.** The only diagnostics that differ are requirements of the
  journal to the *content*: `snark-journal-se` wants a Russian title, abstract and keywords. A profile can't write
  them; the author does, and `snark check` says which ones. The build itself has no diagnostics under either profile;
  the errors come from the check.
- **Gaps of a profile are visible in the output, not in a diagnostic.** `snark-journal-se` has no caption prefix for
  `corollary` and `assumption`, so those three captions are the bare number (`captionsWithoutPrefix` in the JSON).
  Nothing reports this; the script counts it. It is the profile that is incomplete, not the package.
- **Build time does not depend on the profile.** The medians differ by 0.2 s, less than the spread of one profile.
  An earlier run that built all five `mdpi-technologies` builds first gave 10.2 s against 7.5 s; taking turns
  removed that difference, so it was the load of the machine.
- **The cost of a journal is paid once.** Comparing with the 14 hours per manuscript of [11] makes sense only so:
  a profile is written once per journal, and retargeting a manuscript does not edit its source.

## Recomputation (section 7.4, Table 6, T4)

`node scripts/paper-recompute.mjs` makes one edit of each revision class, builds the old version once (its formula
cache is then warm) and the new version as HTML, PDF and JATS with an empty cache and with the warm cache of the old
version, two warm-up builds and five measured ones each, taking turns, and compares the two versions with
`snark compare`. It writes `build/paper-eval/table6.csv` (the columns of Table 6 and the checks `outsideImpact`,
`numberShifts`, `staleFormulas`) and `table6.json` (the nodes and files behind the numbers) and exits with 1 if an
edit does not get its class or a check is not 0.

Owner decisions: the surface and claim edits are made in the paper; the paper has no data or code artifacts, so the
processed and observation edits are made in the reference package of R1-13
(`snark-agents/src/jvmTest/resources/revisions`) (2026-12-09). The paper has no TeX formula, so a fifth edit changes
the formula `eq-cost` of `cache-note`; the surface row of Table 6 is a reworded paragraph, not "styling of the site
layer" (2026-12-10). Both other packages are built with the profile `snark-journal-se`.

Run of 2026-12-10 (Windows 11, Java 23, Chromium 158, Pandoc 3.14); earlier runs with four edits gave the same
numbers except the times:

| Edit | Package | Class | |Δ| | |↑Δ| | Changed nodes | Formulas rendered again | Changed outputs | Cold build, s | Warm build, s |
|------|---------|-------|-----|------|---------------|-------------------------|-----------------|---------------|---------------|
| Reworded paragraph (introduction) | paper | surface | 1 | 4 | 2 | 0 | 3 | 11.1 (10.5–11.2) | 10.9 (10.8–11.2) |
| Reworded claim (Definition of the revision class) | paper | claim (interpretive) | 2 | 84 | 3 | 0 | 3 | 11.1 (10.9–11.4) | 11.0 (10.6–11.1) |
| Corrected processing parameter (`code/fit.py`) | reference | processed (computational) | 1 | 2 | 1 | 0 | 2 | 6.3 (6.2–7.0) | 6.3 (6.2–7.2) |
| Replaced measurement (`data/values.csv`) | reference | observation (empirical) | 1 | 2 | 1 | 0 | 2 | 6.1 (5.2–6.3) | 6.0 (3.4–6.4) |
| Edited formula (`eq-cost`) | cache-note | surface | 2 | 5 | 3 | 1 | 3 | 8.0 (7.7–8.3) | 7.8 (7.8–8.0) |

Times: median of five builds with the minimum and the maximum.

Checks: `outsideImpact` = 0, `numberShifts` = 0, `staleFormulas` = 0 for all five edits; every edit got the intended
class; for the formula edit `formulasRendered` = `formulasChanged` = 1. By the table "Что писать в статье" of R1-14
the first row applies: "In every edit the nodes that changed lay within ↑Δ, and only formulas whose source changed were
rendered again".

How to read the numbers:

- The formula cache: a cold build of the formula edit renders all 5 formulas of `cache-note`, a warm one only the
  edited formula. The paper and the reference package have no TeX formula, so their builds render none.
- Cold and warm builds take nearly the same time even for the formula edit: four formulas from the cache save about
  0.2 s against a build of 8 s, most of which is the PDF.
- The times of this run are higher than those of the earlier runs (11 s against 7 s for the paper) on the same
  machine; only the spread within one run is meaningful. The spread is above 20 % of the median only for the warm
  builds of the measurement edit (one build of 3.4 s). In the T4 and T5 runs one build of the processing edit stalled
  for 583 s and 829 s; the cause is not known.
- Changed outputs: for the edits of the paper and of `cache-note` the page, the PDF and the JATS; for the code and
  data edits the copied file itself and the PDF, which differs only by its identifier `/ID`, derived from the version
  hash of the package. The HTML page and the JATS of these two edits are unchanged: the article does not show the code
  or the data.
- |↑Δ| of the claim edit is 84: the definition is in the fragment `sections.model`, and every item of that fragment
  and every fragment that refers to them is in ↑Δ, while only 3 nodes change. The estimate is correct but coarse at
  the granularity of a fragment (Proposition 3(c)).
- A styling edit cannot be measured: a stylesheet of a profile is not covered by the hash of the profile layer (only
  its metadata is), so it gives Δ = 0.

## Run of `scripts/paper-eval.sh` of 2026-12-10

Commit `6eb45a2` with the T5 changes, snark 0.3.0-dev-4, OpenJDK 23.0.2, Pandoc 3.14, Chromium 158, mermaid-cli
12.2.0, Windows 11 (10.0.26300). Exit code 0: all five conditions passed. The numbers other than the times are the same
as those of the T3 and T4 runs above (topologies 0/0/0, graphs as in R1-12 T7, 0 source lines changed, Table 6).

One cold build of the processing edit took 829 s inside `package.build` (the other builds of the row took 2.9–5.0 s);
the T4 run had a stall of 583 s in the same row. The cause is not known (the machine sleeping at night or a stalled
browser); the times of a run with such a build are not published.
