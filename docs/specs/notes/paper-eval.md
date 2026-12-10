# Evaluation of section 7 of the paper (R1-14) — result

The numbers of section 7 of the paper "Typed Content Trees, Derivation Graphs and Late Link Binding" (MDPI
Technologies) and the source for answers to reviewers.

Run: 2026-12-10, `scripts/paper-eval.sh` on branch `journal` at `812edea`. Machine: Windows 11 (10.0.26300),
OpenJDK 23.0.2, Pandoc 3.14, Chromium 158 for the PDF, mermaid-cli 12.2.0. `snark` 0.3.0-dev-4. The run took
15 minutes.

**Result: all five conditions pass.** The script exits with the number of failed conditions: 0.

## Packages

| Package | Path | Used for |
|---------|------|----------|
| the paper | `examples/packages/snark-model` (profile `mdpi-technologies`) | graphs, byte comparison, retargeting, two edits of Table 6 |
| reference package of R1-13 | `snark-agents/src/jvmTest/resources/revisions/base` (profile `snark-journal-se`) | the processing and measurement edits of Table 6: it has a data file and a code file, the paper has neither |
| `cache-note` | `examples/packages/cache-note` (profile `snark-journal-se`) | the formula edit of Table 6 (the paper writes its formulas in Unicode and has no TeX formula); graphs |
| example article, `trace-review` | the other two G0 articles | graphs |

The choice of packages for Table 6 is the owner's (2026-12-09, 2026-12-10).

## Conditions

| # | Condition | Result | Evidence |
|---|-----------|--------|----------|
| 1 | Topologies (R1-11): the static site and the Ktor server agree | PASS | `TopologyConformanceTest` run again: 10 pages, 30 locator positions; 0 mismatches, 0 leaks, 0 violations in either topology |
| 2 | Every graph is acyclic | PASS | the paper and the three G0 articles: 0 cycles |
| 3 | Two builds of the paper are byte-equal | PASS | HTML, JATS and PDF equal (the PDF without normalizing its structure-tree ids) |
| 4 | Retargeting changes no source line | PASS | 0 lines changed; every build under both profiles exits with 0 |
| 5 | Recomputation: the changed nodes lie within ↑Δ; formulas are rendered again only when their source changed | PASS | five edits, each of the intended class; `outsideImpact` 0, `numberShifts` 0, `staleFormulas` 0 |

## Result by section of the paper

### 7.2 Graphs

| Package | Nodes | Links | N | d | L | Cycles |
|---------|-------|-------|---|---|---|--------|
| the paper | 185 | 405 | 12 | 2 | 1 | 0 |
| example article | 62 | 99 | 10 | 2 | 1 | 0 |
| `cache-note` | 21 | 25 | 6 | 2 | 1 | 0 |
| `trace-review` | 19 | 22 | 6 | 2 | 1 | 0 |

N counts the files of the version that are data items, d the most tokens in a name, L the longest path over
`derived-from` and `transcludes`.

### 7.3 Topologies

| Metric | Before R1-11 (`8edd512`) | Now |
|--------|--------------------------|-----|
| mismatches (pages / nodes) | 5 / 9 | 0 / 0 |
| leaks | 10 | 0 |
| violations, static (missing / wrong page / missing anchor) | 13 / 2 / 0 | 0 / 0 / 0 |
| violations, Ktor | 5 / 0 / 0 | 0 / 0 / 0 |

### 7.4 Recomputation (Table 6)

| Edit | Package | Class | \|Δ\| | \|↑Δ\| | Changed nodes | Formulas rendered again | Changed outputs | Cold build, s | Warm build, s |
|------|---------|-------|-----|------|---------------|-------------------------|-----------------|---------------|---------------|
| Reworded paragraph (introduction) | paper | surface | 1 | 4 | 2 | 0 | 3 | 8.8 (8.0–14.2) | 9.1 (8.7–16.4) |
| Reworded claim (Definition of the revision class) | paper | interpretive | 2 | 84 | 3 | 0 | 3 | 8.8 (8.6–11.5) | 8.8 (8.2–10.7) |
| Corrected processing parameter (`code/fit.py`) | reference | computational | 1 | 2 | 1 | 0 | 2 | 5.0 (3.4–5.3) | 4.8 (3.3–20.0) |
| Replaced measurement (`data/values.csv`) | reference | empirical | 1 | 2 | 1 | 0 | 2 | 5.6 (4.6–7.4) | 4.9 (4.6–5.1) |
| Edited formula (`eq-cost`) | `cache-note` | surface | 2 | 5 | 3 | 1 | 3 | 6.0 (5.8–8.3) | 6.1 (5.6–8.2) |

Times: median of five builds after two warm-up builds, with the minimum and the maximum. Each edit was made in a copy
of its package; the old version was built once, and the new one with an empty formula cache and with the cache of the
old version, taking turns.

- **↑Δ is an upper bound.** In every edit the nodes whose rendered HTML changed lie within ↑Δ; no node outside it
  changed, not even by a number.
- **↑Δ is coarse at the granularity of a fragment.** The claim edit has |↑Δ| = 84 against 3 changed nodes: the
  definition lies in the fragment `sections.model`, and every item of that fragment and every fragment that refers
  to them is in ↑Δ (Proposition 3(c)).
- **The formula cache is exact.** A cold build of the formula edit renders all 5 formulas of `cache-note`, a warm
  one only the edited formula (`formulasRendered` = `formulasChanged` = 1), and its MathML is the same as with an
  empty cache (`staleFormulas` = 0).
- **The cache does not make the build faster here.** Cold and warm builds take the same time: SNARK renders the whole
  page again and caches only formulas, and most of a build is the PDF. The paper must say so.
- **Changed outputs.** For edits of the text the page, the PDF and the JATS change. For the code and data edits the
  copied file and the PDF change; the PDF differs only by its identifier `/ID`, which is derived from the version
  hash of the package. The page and the JATS do not change: the article does not show the code or the data.

### 7.5 Retargeting

The paper was built five times under `mdpi-technologies` and five times under `snark-journal-se`, the profiles taking
turns, and checked offline under each. The numbers are those of a run of `scripts/paper-retarget.mjs` on 2026-12-10 after the
MDPI citation style replaced `snark-numeric.csl` in the profile (owner decision 2026-12-10); the citation style is the
CSL file of the CSL style repository with the three changes marked in it.

| Metric | `mdpi-technologies` | `snark-journal-se` |
|--------|---------------------|--------------------|
| Source lines changed | 0 | 0 |
| Profile lines (profile, citation style, theme) | 382 (`profile.yaml` 50, MDPI CSL style 270, locale 62; no theme) | 629 (`profile.yaml` 83, CSL style 68, locale 60, stylesheets 402, Mermaid 16) |
| Hours to write the profile | 14 (owner, 2026-12-10) | — |
| Diagnostics only under this profile | none | 3 errors `manifest.required`: no `title.ru`, `abstract.ru`, `keywords.ru` |
| Build, s, median of 5 (min–max) | 9.0 (8.3–15.3) | 8.7 (8.3–14.1) |

- **The source is not edited.** Moving the paper from one journal to the other changes no line of the package: the
  journal is a layer (problem P6).
- **Formatting moves with the profile; content is checked.** The only diagnostics that differ are requirements of
  the journal to the *content*: `snark-journal-se` wants a Russian title, abstract and keywords. A profile can't
  write them; the author does, and `snark check` says which ones.
- **Gaps of a profile show in the output, not in a diagnostic.** `snark-journal-se` has no caption prefix for
  `corollary` and `assumption`, so three captions are the bare number (`captionsWithoutPrefix` in `retarget.json`).
  It is the profile that is incomplete, not the package.
- **Build time does not depend on the profile.** The medians differ by 0.3 s, less than the spread of either profile
  (78 % and 67 % of the median, from single slow builds), so the times are given with their spread and not compared.
- **The cost of a journal is paid once.** Comparing with the 14 hours per manuscript of [11] makes sense only so: a
  profile is written once per journal, and retargeting a manuscript does not edit its source.

## What the paper may say

By the table "Что писать в статье" of R1-14 the first row applies: `outsideImpact` = 0 and `staleFormulas` = 0 for
every edit. Section 7.4 may say: "In every edit the nodes that changed lay within ↑Δ, and only formulas whose source
changed were rendered again". Section 7.5 may say: "Retargeting the paper from one profile to the other changed no
line of its sources; the MDPI profile has 382 lines and took 14 hours to write, once per venue".

The spread of the build times is above 20 % of the median in every cell but the warm builds of the replaced
measurement (10 %); it comes from single slow builds (up to 20 s against a median of 4.8 s): the times are given with
their spread and not compared.

## Notes and limits

- **Three packages for one table.** Table 6 is measured on the paper and two smaller packages; the paper alone has
  no data, no code and no TeX formula. The `Package` column must stay in the published table.
- **No styling row.** A stylesheet of a profile is not covered by the hash of `layer/profile` (only the profile
  metadata is), so a styling edit gives Δ = 0 and no class. The surface row is a reworded paragraph instead.
- **Times depend on the machine and its state.** The builds of the paper took about 7 s in the earlier runs and 11 s
  in this one on the same machine, so only the times of one run are compared. In two earlier runs one build of the
  processing edit stalled for 583 s and 829 s inside `package.build`; the cause is not known (the machine sleeping or
  a stalled browser). The times of such a run are not published.
- **L = 1 everywhere.** No package has a derivation chain longer than one link, so deep closures are not exercised.
- **Repeated runs.** Three runs of the whole script and three of the recomputation alone (2026-12-09, 2026-12-10)
  gave the same numbers except the times.

## Running the evaluation

```shell
export SNARK_CHROMIUM=…        # if no Chrome, Chromium or Edge is found
scripts/paper-eval.sh [runs]   # tables in build/paper-eval/result.md, data in result.json
```

The script builds `snark`, runs the topology tests, computes the graphs, builds the paper twice and runs
`scripts/paper-retarget.mjs` and `scripts/paper-recompute.mjs` with `runs` measured builds each (default 5). These two
can also be run alone with `node`; they write `build/paper-eval/retarget.json`, `table6.csv` and `table6.json`. With
the default it takes about 15 minutes.
