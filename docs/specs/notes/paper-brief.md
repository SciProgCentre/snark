# Brief for editing the paper (paste into a new chat)

State of 2026-12-10. This file is meant to be given to an assistant at the start of an editing session; it is
self-contained. Details are in `docs/specs/notes/paper-eval.md` (the evaluation) and `docs/specs/notes/progress.md`.

## The paper

- **Title:** Typed Content Trees, Derivation Graphs and Late Link Binding: Architectural Principles for Publishing the
  Research Record.
- **Venue:** MDPI *Technologies*, research article, revised manuscript (rev2 and the changes below).
- **Authors:** Serhii Terentiev (corresponding; Scientific Programming Centre, Moscow; InterData LLC, Astana) and
  Alexander Nozik (Scientific Programming Centre, Moscow).
- **Thesis.** Publishing tools are built around the final paper; research produces a whole record (data, processing,
  negative results, claims, versions). The paper models a publishing system whose subject is that record and whose
  primary format is HTML: a project is a tree of named items; metadata layers are merged by a fixed precedence rule
  (lamination), so a venue's requirements are one more layer; transformations form a derivation graph; links are
  stored as names and resolved to locators only at output time (late binding). It proves that the impact of an edit
  (↑Δ) and the explanation of a result are closures of the derivation graph, which classifies revisions, and that
  the output does not depend on the delivery topology while fragments do not build locators themselves. SNARK, an
  open-source Kotlin framework on DataForge, implements the tree, lamination, journal profiles and late-bound
  delivery; the abstract still calls derivation-graph queries model-level (see Open items).
- **Language and style:** English with British spelling (realise, organisation, minimise); MDPI conventions.
  Abstract 194 words (limit 200), 10 keywords (limit 10).

## Structure

The source is the SNARK package `examples/packages/snark-model`: one Markdown file per section in `sections/`, the
front and back matter in `document.yaml`, 89 sources in `references.bib`, 3 figures in `figures/`.

| § | File | Title | Key |
|---|------|-------|-----|
| 1 | `introduction.md` | Introduction | `sec-introduction` |
| 2 | `requirements.md` | From Research Practice to Architectural Requirements (problems P1–P9, requirements R1–R8, out of scope) | `sec-research-practice-architectural` |
| 3 | `concept.md` | Concept: The Research Record and What It Enables (record by example, six principles, capabilities) | `sec-concept-research-record` |
| 4 | `related-work.md` | Related Work | `sec-related-work` |
| 5 | `model.md` | Formal Model of the Research Record (names, lamination, actions, evaluation, impact, late-bound rendering) | `sec-formal-model-research` |
| 6 | `architecture.md` | SNARK Architecture | `sec-snark-architecture` |
| 7 | `evaluation.md` | Evaluation (7.1 test records, 7.2 determinism, 7.3 topologies, 7.4 recomputation, 7.5 retargeting) | `sec-evaluation` |
| 8 | `discussion.md` | Discussion | `sec-discussion` |
| 9 | `conclusions.md` | Conclusions | `sec-conclusions` |
| — | `abbreviations.md`, `references.md` | Abbreviations; References | — |

Numbered items (numbers follow the order of the document; never write a number by hand):

- **Definitions 1–13:** `def-content-tree`, `def-lamination`, `def-effective-meta`, `def-action`,
  `def-derivation-graph`, `def-cache-key`, `def-vertex-kinds`, `def-revision-class`, `def-agents`, `def-topology`,
  `def-fragment`, `def-counter-equivalence`, `def-coherence`.
- **Propositions 1–5:** `prop-lamination-band`, `prop-determinism`, `prop-impact`, `prop-topology-independence`,
  `prop-parametricity`. **Corollaries 1–2:** `cor-revision-invariants`, `cor-one-parse`. **Assumption 1:**
  `asm-acyclicity`.
- **Figures 1–3:** `fig-lamination`, `fig-derivation-graph`, `fig-consumers`.
- **Tables 1–6:** `tab-traceability`, `tab-related-systems`, `tab-conformance`, `tab-g0-articles`,
  `tab-g0-conditions`, `tab-recomputation` (Table 6).
- Revision classes: surface (0), interpretive (1), computational (2), empirical (3); vertex kinds: surface, claim,
  processed, observation.

## How the source is written

Keep this markup when editing; SNARK resolves it into numbers and links in HTML, PDF, JATS and DOCX.

```markdown
## ${section(1, "sec-evaluation")} Evaluation              <!-- heading: level and key; no number -->
### ${section(2, "sec-recomputation")} Recomputation

**${caption("definition", "def-lamination")}** (Lamination). Define ⊕: ℳ × ℳ → ℳ by …
**Proof of Proposition ${ref("prop-lamination-band")}.** (1) and (2) follow …

… in Section ${ref("sec-recomputation")}, Definition ${ref("def-coherence")} and Table ${ref("tab-recomputation")}.
… as shown before ${cite("rosenthal1979", "fanelli2012")}.     <!-- gives [1,2] in the MDPI style -->

<figure>
<img src="${documentRef("figures/lamination.png")}" alt="…">
<figcaption>

**${caption("figure", "fig-lamination")}.** Caption text.

</figcaption>
</figure>
```

- A table is a Markdown table inside `<figure class="table">` with the caption in `<figcaption>` before it.
- Formulas are Unicode text (μ, ⊕, ↑Δ, ∈), not TeX. A literal backslash is written `\\`, a literal bracket `\[`.
- A new source goes into `references.bib`: a web resource as `@online` with `url` and `urldate`; a conference paper
  with the conference name in `booktitle` without "Proceedings of the" (the MDPI style adds it).
- New keys are lowercase with hyphens and a prefix: `sec-`, `def-`, `prop-`, `cor-`, `fig-`, `tab-`.

## Numbers of the evaluation (Section 7) — do not change by hand

They come from `scripts/paper-eval.sh` (run of 2026-12-10 at commit `f67d209`, Windows 11, OpenJDK 23.0.2,
Pandoc 3.14, Chromium 158, mermaid-cli 12.2.0); retargeting was measured again after the MDPI citation style was added.

- **7.1 Graphs:** the paper's research object has 185 nodes, 401 links, N = 12, d = 2, L = 1; the test records have
  N = 10, 6 and 6; no cycles.
- **7.2 Determinism:** two builds byte-identical in HTML, JATS and PDF. The G0 gate (17 November 2026, `scripts/g0.sh`)
  passed all 8 conditions on three articles.
- **7.3 Topologies:** 10 pages, 30 locator positions; before the fixes of R1-11: 9 mismatches on 5 pages, 10 leaks,
  15 static and 5 request-time violations; after: all 0.
- **7.4 Recomputation (Table 6):** five edits — reworded paragraph and reworded claim (in the paper), corrected
  processing parameter and replaced measurement (a test package with data and code), edited formula (`cache-note`).
  |Δ| = 1, 2, 1, 1, 2; |↑Δ| = 4, 84, 2, 2, 5; changed nodes 2, 3, 1, 1, 3; formulas rendered again 0, 0, 0, 0, 1;
  changed outputs 3, 3, 2, 2, 3. Every changed node lies within ↑Δ; only the edited formula is rendered again; times
  are medians of five builds with min–max (about 6–11 s; cold ≈ warm).
- **7.5 Retargeting:** 0 source lines changed between the MDPI and the example profile; the MDPI profile has 382 lines
  (profile 50, MDPI citation style 270, locale 62) and took 14 hours to write; the example profile 629 lines; median
  build 11.0 s (10.1–13.0) and 12.4 s (10.4–13.3); the only different diagnostics are 3 content requirements (a
  Russian title, abstract and keywords) of the example journal.

What the evaluation allows the text to say, and what it does not:

- Allowed: "In every edit the nodes that changed lay within ↑Δ, and only formulas whose source changed were rendered
  again." "Retargeting the paper from one profile to the other changed no line of its sources."
- Keep: the Package column of Table 6 (three packages); ↑Δ is an upper bound but coarse at fragment granularity
  (84 against 3 for the claim); the formula cache does not shorten builds (SNARK renders the whole page; most time is
  the PDF); times vary between runs and are given with their spread, not compared; a styling edit of a profile is not
  measurable (stylesheets are not in the profile layer's hash); L = 1 everywhere, so deep closures are not exercised;
  the 14 hours per profile compare with the 14 hours per manuscript of LeBlanc et al. only as "once per venue".
- Do not claim: incremental page rendering, a speed-up from the cache, results for nested sub-sites deeper than one
  level (statically incoherent), derivation chains longer than one link.

## Open items

- **The paper understates the implementation.** The abstract says "derivation-graph queries remain model-level", and
  Table 3 (`tab-conformance`, Section 6.8) lists the derivation graph as "Computed view; no derived-from edges yet"
  and impact and explanation (Proposition 3) as "Model only". SNARK now has `derived-from` links, computes ↑Δ and the
  basis of a node (`snark impact`, `snark basis`, MCP `find_impact`, `find_basis`), classifies an edit between two
  versions (`snark compare`) and warns when a node's kind contradicts its evidence; Table 6 is measured with these.
  The abstract, Table 3 and Sections 6–7 should be brought in line (an owner decision).
- Back matter in `document.yaml` still has `[AUTHORS: …]`: CRediT contributions; whether the discussions of Section
  2.1 involved other participants (ethics); acknowledgements; the generative-AI statement; the role of InterData LLC
  (conflicts); publishing the branch, the release tag and the archive DOI (Zenodo or Software Heritage) in the Data
  Availability Statement. `scripts/paper-docx.sh` lists the placeholders that remain.
- The paper names commit `f67d209` (version 0.3.0-dev-4); replace it with the release tag once it exists.
- Section numbers: SNARK's HTML, PDF and JATS count subsections through the whole paper; the DOCX numbers them within
  their parent (2.1, 2.2) as MDPI requires.
- References: MDPI style; organisations as authors have no period after the name, books carry no ISBN.
- The archaeology example (P5, Section 3.1, Figure 2) is illustrative, not the record of a real excavation.

## Commands

```shell
scripts/paper-docx.sh docs/TemplateArticle.docx   # DOCX for submission: build/paper-docx/snark-model.docx, with checks
scripts/paper-eval.sh                              # all numbers of Section 7: build/paper-eval/result.md (~15 min)
snark build examples/packages/snark-model --format html,pdf,jats   # HTML, PDF, JATS in build/snark/
snark check examples/packages/snark-model --offline                # 0 errors expected
./gradlew check                                    # includes PaperPackageTest (numbers agree across formats)
```

## How to ask for an edit

Give the assistant this brief and the file of the section to edit, and ask it to:

1. keep every `${…}` macro and key, and never write a number of a section, statement, figure or table by hand;
2. keep the numbers of Section 7 and the claims listed above as they are, or say which script must be rerun;
3. return the whole edited file (or exact replacements), in British English, within the MDPI limits (abstract ≤ 200
   words, 3–10 keywords).
