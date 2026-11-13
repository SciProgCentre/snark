# SNARK Journal R0 — development plan and spec review

Date: 2026-11-13. Basis: specification set `docs/specs/` (edition 5, 2026-11-11) checked against
branch `journal` (head `c2f88ca`, equal to `dev`). Written in English per the repository language rule.

## 1. Concept and architecture as understood

**Subject of work.** A *research package* (directory: manifest `document.yaml`, Markdown text, figures, bibliography,
references to code and data) at a concrete version `versionHash`. Every addressable part is a *node* with a logical
name: `snark://<journal>/<package-id>@<versionHash>#<key>`.

**One source for all projections.** `renderDocument()` turns the package into a `ResolvedDocument`: canonical HTML
with numbers, cross references, formulas (MathML), diagrams (SVG), bibliography and diagnostics, plus a `LabelIndex`.
HTML site, PDF, JATS and the check catalog all consume this object, so numbering agreement between formats holds by
construction rather than by tests.

**Operation first.** From R0-11 on, any capability is an `Operation` (id, effect class READ/DERIVE/PROPOSE/DECIDE,
scope, serializers). CLI commands, MCP tools, Gradle tasks and HTTP endpoints are generated shells of the same catalog;
each invocation leaves an event in an append-only JSON Lines log. R0 ships READ and DERIVE only.

**Three coordination layers (target, R2+).** Shared board with event log (core, R0) → processes as role protocols in
the journal profile (R2) → task market with contracts and payment (R2). Humans and agents are interchangeable per
role, not per responsibility: DECIDE stays with humans.

**Journal profile** is the unit of white-label: a versioned directory (`profile.yaml`, CSL, theme, package template)
passed as a parameter everywhere; no global "current journal" state.

Pipeline (from `00-architecture.md`):

```text
package dir ──► snark-package ──► ResearchPackage (manifest, tree, versionHash)
profile ─────────┘                       │
                                         ▼
                        snark-documents: renderDocument() + DocumentPass (math, cite)
                                         │
                                         ▼
                                  ResolvedDocument
            ┌──────────────┬─────────────┴────────────┬──────────────┐
         HTML site      snark-pdf                 snark-jats     snark-check
            └──────────────┴──────────┬───────────────┴──────────────┘
                     operation catalog (snark-agents) → snark-cli / snark mcp / Gradle
```

Modules: existing `snark-core`, `snark-html`, `snark-documents`, `snark-ktor`, `snark-pandoc`, `snark-gradle-plugin`,
`examples/document`; new in R0: `snark-package`, `snark-math`, `snark-cite`, `snark-check`, `snark-pdf`, `snark-jats`,
`snark-cli`, `snark-agents`. Total: 11 specifications, 89 numbered tasks.

## 2. Baseline check: specification vs. code

### 2.1 Confirmed (specs describe the code accurately)

| Spec claim | Where verified |
|------------|----------------|
| `allDocuments` launches one coroutine per document; Ktor route registration races | `snark-documents/src/jvmMain/kotlin/DocumentBuilder.kt`, `CHANGELOG.md` Known issues |
| `RegexDocumentProcessor` is dead code | no references outside its own file |
| `markup` fragment branch parses but drops the result; `layout` is `TODO` | `PageBasedDocumentBuilder.fragment` |
| Unknown `${ref()}` gives `??` and a log line only | `FtlDocumentProcessor.resolveReferences` |
| Counter start values come from `documentMeta.counter[<name>]` | `FtlDocumentProcessor.getAndIncrementCounter` |
| Tests exist only in `snark-pandoc` | only `snark-pandoc/src/jvmTest` exists |
| KaTeX 0.16.10 and Mermaid 11.4.1 loaded from jsDelivr, rendered client-side | `examples/document/src/jvmMain/kotlin/main.kt` |
| MCP server: `snark://tree`, `snark://metadata/*`, `snark://data/*`, tools `readData`, `readMeta` | `snark-ktor/.../mcp/snarkMcpServer.kt` |
| Gradle plugin tasks `snarkMcpServer`, `snarkMcpStd`, `writeBuildDate` | `snark-gradle-plugin/src/main/kotlin/SnarkGradlePlugin.kt` |
| `TemplateExpressionExtension` makes `${...}` opaque to Markdown (R0-06 relies on it) | `MarkdownReader.kt` |
| `SnarkHtml.parseDirectory(path, observe = ...)` exists (R0-10 preview relies on it) | `SnarkHtml.kt` |
| Kotlin MCP SDK `0.15.0` already a dependency (R0-11 T1) | `gradle/libs.versions.toml`, `snark-ktor/build.gradle.kts` |
| Extension points via `@DfType` + `context.gather` | `snark-core` `SnarkReader`, `TextProcessor` |
| Article: 74 bibliography entries, counters definitions 1–13, propositions 1–5, figures 1–6, listings 1–10 | `references.md`, `docs/changes/2026-11-10-article/index.md` |
| JDK 23 required and present | `build.gradle.kts` (jdkVersion 23), local `java -version` 23.0.2 |
| `examples/document` already has `ktor-server-test-host` in `jvmTest` (R0-01 T6) | `examples/document/build.gradle.kts` |

### 2.2 Discrepancies and decisions to accept before sprint 1

| # | Discrepancy | Proposed resolution |
|---|-------------|---------------------|
| A (done, task 0) | Specs expect `docs/specs/` at the repository root and a "Journal platform specifications" section in root `AGENTS.md`. Actual: `docs/specs/` (untracked); root `AGENTS.md` lacks the section (it is only in the spec bundle copy of `AGENTS.md`). | Move `docs/specs/` to `docs/specs/`, merge the section into root `AGENTS.md`, commit. All relative links inside the specs (`docs/specs/...`) then work. |
| B | Spec branch is `journal-r0` from `dev`; actual branch is `journal`, identical to `dev`. | Accept `journal` as the R0 branch; no rebranch. |
| C | Spec baseline is the `dev` archive of 2026-11-10 (`0.3.0-dev-3`). `journal` has two later commits (`837d035`, `c2f88ca`: link extension, image postprocessor, back links, stylesheets). | Checked: the "current state" sections still match the code. No spec change needed. |
| D | R0-05 assumes diagrams are fenced `mermaid` code blocks (`pre > code.language-mermaid`). The article writes them as raw HTML `<pre class="mermaid">` (`model/names.md`, `model/impact.md`) with Mermaid `click` handlers (14 occurrences), two inline `<script>` blocks, and an event `snark:mermaid-ready` used by figure 3 (interactive closure highlighting). | `DiagramPass` must match both `pre > code.language-mermaid` and `pre.mermaid`. Decide explicitly: static SVG is the baseline for HTML/PDF/JATS (НФ-02 "no JavaScript, no network"); diagram `click` handlers and the figure-3 interaction are lost in the static build and become a R3-02 item ("interactive figures with a static snapshot"). The article text must not depend on them. |
| E | НФ-02 / R0-05 T8 require no external `<script src>`; the article descriptor also loads a local `assets/script.js` (197 lines: TOC, theme toggle, citation modal, back links). | Allowed by the spec (local, optional enhancement), but R0-05 T8 must assert "no *external* scripts", not "no scripts". The page must remain readable with JS off; verify in T8. |
| F | Owner design rule recorded earlier (memory note `keep-existing-design`): counters run continuously through the document, numbers are assigned in a single render, no hand-set start values, do not restructure `FtlDocumentProcessor`. R0-03 T4 (counter rules from profile, new `${caption()}`), R0-04 T1–T2 (`Label` with counter and fragment, diagnostics list, composite section number `2.1` in `data-snark-number`) change that class. | The spec keeps the visible output unchanged and adds only data attributes and diagnostics, so it is compatible, but the composite section number and profile-driven counters need an explicit "ok" from the owner before R0-03 T4 / R0-04 T2. Record the decision in `progress.md`. |
| G (partly done, task 0: cache warmed; `js()` target question open) | `./gradlew check --offline` fails before compiling: `:kotlinNodeJsSetup` tries to download Node 24.16.0 (the kscience `mpp` plugin configures a JS toolchain although every module declares `jvm()` only). The AGENTS rule "builds and tests work offline" is violated on a cold cache. | Task 0: either run one online build to warm the cache (document it), or disable the Node setup for JVM-only modules. Verify with `./gradlew check --offline` on a clean `~/.gradle`. |
| H | R0-02 suggests reusing `LocalizedString` from `snark-html`. It resolves values through a `PageContext` and cannot be read from a manifest outside page rendering. | Use the spec fallback: own `LocalizedText` in `snark-package` (string or `{ru:…, en:…}` node). Record in the R0-02 T1 report. |
| I | R0-01 T1 sketch iterates `siteData.asSequence().filter{…}.map{ it.await() }` inside `runBlocking`. DataForge 0.12 `DataTree` offers `forEach`/`items`; `asSequence` must be checked. | Implement with the real API; a deviation note in `progress.md` is enough. |
| J (done, task 0; `.docx` left untracked) | `docs/changes/2026-11-10-article/*` and `docs/TemplateArticle.docx` are untracked. R0-01 T6 cites `docs/changes/2026-11-10-article/index.md` for golden counter values. | Commit `docs/changes/` with task 0. Decide whether the `.docx` belongs in the repository (large binary; probably not). |
| K | KICKOFF task template step 1 says "list the files and wait for my ok". In unattended agent runs this blocks. | Keep for interactive sessions; for autonomous runs replace with "list files in the report". |
| L | The MCP package server (R0-11) and the existing tree server share the `snark://` URI scheme with different paths (`snark://tree` vs `snark://package/...`). Both must coexist (the spec keeps the old server unchanged). | Fine as long as the two servers are separate `Server` instances. Note for R0-11 T4. |
| M (done, task 0) | `./gradlew check` is red on a clean machine: 3 `snark-pandoc` tests require an installed Pandoc at a hard-coded Windows path (section 5). The specs assume a green baseline and say such tests must be tagged `external` and skipped. | Task 0: tag and `assumeTrue`-skip the Pandoc tests, drop the hard-coded path. Then re-run `check`. |

None of these contradicts the architecture. A, G and J are housekeeping; D, E and F are product decisions for the
owner; the rest are notes for the implementing agent.

## 3. Plan

### Task 0 — preparation (before sprint 1, one session)

1. Resolve M: make the Pandoc tests skip without Pandoc so `./gradlew check` is green (see section 5).
2. Resolve A, J: move specs to `docs/specs/`, extend root `AGENTS.md`, commit `docs/changes/`; create
   `docs/specs/notes/progress.md` (`# Progress`).
3. Resolve G: make `./gradlew check` pass offline from a cold cache; record the fix.
4. Record decisions for D, E, F in `progress.md`.

### Sprints (from KICKOFF, with notes)

| Sprint | Tasks | Deliverable | Gate check | Notes |
|--------|-------|-------------|------------|-------|
| 1 | R0-01 T1–T8 | Engine without the race, first tests in 4 modules, golden article HTML, version `0.3.0-dev-4`, CI file | `./gradlew check`; 30 starts of the example | T1 is the only behavioural change; T6 golden is the safety net for all later sprints. D7 (CI hosting): GitHub → `.github/workflows/check.yml` (none exists today). |
| 2 | R0-04 T1–T5 ∥ R0-02 T1–T3 | `Diagnostic`, `Label`, `LabelIndex`, `ResolvedDocument`, `renderDocument`, `ownerOf` (jsoup); `snark-package` reading the manifest, `versionHash` | module tests; example unchanged | Two agent sessions in parallel; file sets do not overlap. Confirm F before R0-04 T2. H applies to R0-02 T1. |
| 3 | R0-04 T6–T8; R0-02 T4–T5; R0-03 T1–T6; R0-11 T1, T1a, T2 | `ExportPageContext` (third topology), strict mode; new manifest for the article; `JournalProfile`, example profile, package template; operation catalog, object nodes, read operations with MCP tool generator | two profiles over one package; call without scope rejected | Checkpoint K2: core of the concept in code. R0-03 T5: do not commit the GOST CSL file (CC BY-SA); own small style for tests. |
| 4 | R0-05 T1–T8 ∥ R0-06 T1–T7 | MathML via Pandoc `--mathml`, Mermaid SVG via `mmdc` cached in `figures/generated/`; `snark-cite` with citeproc-java (or Pandoc fallback), `${cite()}`, `${bibliography()}`, `references.bib` | article without JS/network; style switch | D2 (citeproc licence) is R0-06 T1 and gates the rest of R0-06. D3/D4 fixed by spec. Resolve D here (both selectors). Pandoc tests tagged `external`. |
| 5 | R0-07 T1–T8 (T9 optional); R0-11 T3 | Check catalog (23 checks), JSON/HTML report, levels U0/U1, 10 broken packages; `package.check`, `package.build`, `diagnostic.explain` operations | broken packages give expected codes | Checkpoint K3. D5 (LanguageTool) only if time remains, otherwise R1-08. Network checks only through the `CheckHttp` stub in tests. |
| 6 | R0-08 T1 (spike) → T2–T7 ∥ R0-09 T1–T9 | PDF engine decision (D1) and exporter; JATS 1.4 writer with validation | number-agreement tests; JATS validates | Spike first, then PDF; JATS can start on day one. R0-09 T2: check NISO schema redistribution terms before bundling. |
| 7 | R0-10 T1–T10; R0-11 T4–T11 | `snark` CLI (`init`, `check`, `build`, `preview`), Gradle tasks, `snark mcp`, `--json`, agent manifest schema and `snark agent validate`, event log, `TraceMetrics`, benchmark packages, docs; `scripts/g0.sh` | G0 gate | R0-10 T2–T4 must go through `OperationRunner` (R0-11 T3 done in sprint 5). D8: show MCP tool and scope names to external agent developers before release. |

Parallel tracks (two agent sessions): sprint 2 (R0-04 ∥ R0-02), sprint 4 (R0-05 ∥ R0-06), sprint 6 (R0-08 ∥ R0-09).

### Gate G0 (end of sprint 7)

Three articles build with `snark build --format html,pdf,jats`; numbers agree across formats; HTML readable without
JS and network; JATS valid; HTML and JATS byte-identical across two builds (PDF after normalisation); `snark check`
reports with correct exit codes; topology change does not alter link targets; an MCP client reads a fragment, runs
check and build, and the calls appear in the event log.

### Open decisions and when they are due

| Decision | Due | Default if undecided |
|----------|-----|----------------------|
| D1 PDF engine | sprint 6, R0-08 T1 | build behind `PdfExporter`; Chromium headless as first candidate |
| D2 citeproc-java licence and CSL coverage | sprint 4, R0-06 T1 | Pandoc `--citeproc` behind `CiteEngine` |
| D3 math engine | fixed: Pandoc `--mathml` behind `MathRenderer` | — |
| D4 Mermaid rendering | fixed: `mmdc` + committed SVG cache | — |
| D5 LanguageTool check | sprint 5 end | move to R1-08 |
| D6 partner journal and its articles | before G0 | run the gate on repository examples |
| D7 CI hosting | sprint 1, R0-01 T8 | `./gradlew check` locally only |
| D8 MCP tool and scope names | before R0 release | internal review |
| D9 agent orchestration library (Koog) | not needed in R0 | — |
| Owner: D, E, F from section 2.2 | task 0 | static-first article, local optional JS, additive counter changes |

### Working rules for every task (from AGENTS.md and KICKOFF)

One task per commit or PR; stay within scope; findings outside scope go to `progress.md`; API sketches yield to the
real DataForge 0.12 API and the deviation is recorded; no new dependency unless the spec names it; outputs
deterministic; profile always a parameter; after each task `./gradlew check` and a `progress.md` entry.

## 4. Risks specific to this repository

- **Golden HTML brittleness.** `kotlinx.html` and kotmark upgrades change whitespace; compare the normalised body only
  (R0-01 T6).
- **Interactive article content** (discrepancies D/E) may be silently degraded by the static build; add a test that
  figure 3 still renders as a static SVG and that the text makes sense without the interaction.
- **Pandoc MathML vs. KaTeX** on 417 formulas: record every visual difference in the R0-05 T2 report.
- **External tools** (Pandoc, `mmdc`, PDF engine) on CI: all tests depending on them are tagged `external` and skipped
  when absent, so CI without them still proves the deterministic core.
- **FreeMarker template errors** are currently swallowed into the log (`TemplateExceptionHandler`); R0-04 T1 turns them
  into `template.error` diagnostics, which may surface latent template mistakes in the article.

## 5. Baseline build result

- `./gradlew check --offline` (warm Gradle cache, cold Node cache): fails at `:kotlinNodeJsSetup` (Node 24.16.0
  download), see discrepancy G.
- `./gradlew check` (online, 2 min 29 s): all modules compile; **3 of 5 tests in `snark-pandoc` fail** because they
  expect an installed Pandoc (`C:\pandoc-3.14\pandoc.exe` hard-coded in `PandocTest`, plus an attempt to run
  `./pandoc` from the module directory). No Pandoc is on `PATH` on this machine. The remaining 2 tests pass.

So the KICKOFF step 4 "initial state builds" is **not** met. This is discrepancy **M** and the first item of task 0:
tag the Pandoc tests `external` and skip them with `assumeTrue` when Pandoc is absent (the rule the specs apply to
all later external-tool tests, R0-05 T2), and remove the machine-specific path. Record it in `progress.md`.
