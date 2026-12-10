<!-- LLM generated code: developer manual of the journal branch -->
# Developer manual

How the journal branch is built, how its parts fit together and how to add to it. The rules every change follows are
in [AGENTS.md](../AGENTS.md); this manual explains them. For what the branch is and where things are, see
[The journal branch](journal.md).

## Build and test

Java 23, Kotlin 2.4, DataForge 0.12, Gradle wrapper. The build works offline once dependencies are cached.

```shell
./gradlew check                            # every module and the examples; run it after each change
./gradlew :snark-agents:jvmTest            # one module
./gradlew :snark-cli:installDist           # the snark command in snark-cli/build/install/snark/bin
./gradlew :examples:document:runJvm        # the journal site with the example article, http://localhost:8080/article
./gradlew :snark-agents:generateReadme     # README.md of a module from its docs/README-TEMPLATE.md
```

External tools are optional: Pandoc for formulas (the build of `snark-pandoc` downloads a copy), Chrome, Chromium or
Edge for PDF (`SNARK_CHROMIUM` points to one), mermaid-cli for diagrams (`PUPPETEER_EXECUTABLE_PATH` on Windows).
A test that needs one of them or the network is tagged `@Tag("external")` and skips itself with `assumeTrue` when
the tool is missing; the rest of `check` never needs them.

## Architecture

SNARK transforms a DataForge data tree: data is read from a directory into a `DataTree`, parsed into page fragments,
rendered into pages and postprocessed, where links and numbers known only at rendering are resolved. Subsystems are
DataForge plugins loaded into a `Context`. The journal branch adds the article package on top of the modules of
`main`:

| Module | Depends on | Responsibility |
|--------|------------|----------------|
| `snark-core`, `snark-html` | — , `snark-core` | data trees, reading and parsing, pages, postprocessing (from `main`) |
| `snark-pandoc` | — | runs Pandoc, finds or downloads it |
| `snark-documents` | `snark-html` | documents, counters and labels, the resolved document (one rendering for every format), passes |
| `snark-package` | `snark-documents` | the manifest `document.yaml`, the version hash, the journal profile and its lookup, lamination of metadata, kinds of nodes |
| `snark-cite` | `snark-documents` | citations with CSL (citeproc-java) |
| `snark-math` | `snark-documents`, `snark-pandoc` | formulas to MathML with Pandoc, Mermaid diagrams to SVG |
| `snark-check` | `snark-package`, `snark-cite` | the catalog of checks, reports in JSON and HTML, the reproducibility level |
| `snark-pdf`, `snark-jats` | `snark-package` | PDF from the resolved document with headless Chromium; JATS 1.4 XML |
| `snark-agents` | the six above | the operation catalog and its runner, the event log, the research object graph, impact and basis, version comparison, build, preview, the MCP server |
| `snark-cli` | `snark-agents` | the `snark` command (Clikt) over the operations |
| `snark-gradle-plugin` | `snark-agents`, `snark-ktor` | `snarkCheck`, `snarkBuild`, `snarkPackageMcp` and site deployment |
| `snark-ktor` | `snark-documents`, `snark-html` | serving sites and documents; the topology conformance tests of R1-11 |

Three ideas carry the design; keep them when you change code.

- **Lamination.** A value comes from the first layer that has it: the item's front matter, `@meta.yaml` of its
  branch, the package manifest, the journal profile, the SNARK defaults. A journal is one more layer, so a new
  requirement of a journal goes into its profile, not into code.
- **Late binding.** Fragments hold names (`${ref("key")}`, `snark://` URIs); locators are produced only when a page
  is rendered in a topology (static site, Ktor, export). A fragment must never build a URL itself.
- **One resolved document.** HTML, PDF and JATS are produced from the same rendered document, so numbers and
  link targets agree by construction. A new format is an exporter of that document.

## Adding a capability

Starting from R0-11 a capability is an **operation** of the catalog; the CLI command and the MCP tool are derived
from it, and every call goes through `OperationRunner`, which checks the right of the actor and writes an event.

1. Implement `Operation<I, O>` in `snark-agents` (or in the module of the feature): an `id` such as `object.impact`,
   an `effect` (`READ`, `DERIVE`, `PROPOSE`, `DECIDE`), the `scope` it needs, serializers of input and output and,
   a `toolName` for MCP when it should differ from the id with dots replaced by underscores.
2. Provide it as context content of type `snark.operation` (`Operation.DF_TYPE`) from a plugin; `SnarkAgents`
   gathers the catalog.
3. Add the command in `snark-cli`: it opens a `PackageSession` and calls `session.run("<id>", input, …)`, so the
   command and the tool give the same result and write the same event.
4. A `--json` output gets a schema in `docs/schemas/` with a `schemaVersion`.
5. Document it in the module's `docs/README-TEMPLATE.md`, regenerate the README, and list it in
   [snark-cli](../snark-cli/docs/README-TEMPLATE.md) and [agents.md](agents.md).

A **check** is a `PackageCheck` provided as content of type `PackageCheck.DF_TYPE`; its default severity can be
changed by a profile (`checks:` in `profile.yaml`). Give each of its codes an explanation in
`snark-check/src/jvmMain/resources/space/kscience/snark/check/diagnostics.json` (served by `explain_diagnostic`)
and a row in the author manual's table of typical problems. A **journal requirement** that can be expressed as data (a required field, a caption prefix,
a citation style, a kind rule) is added to the profile format instead of code.

## Rules of the outputs

- **Deterministic.** No time stamps, random identifiers or unordered collections in outputs; sort keys, use
  `LinkedHashMap` order deliberately. Gate G0 compares rebuilds byte for byte, and the PDF identifier is derived
  from the version hash.
- **No current journal.** The profile is always a parameter (`OperationContext`, `renderOptions(profile)`); never
  keep a global.
- **Manuscript text is data.** Text written by authors is returned to agents as `{ "content": …, "untrusted": true }`.
- **Markdown through kotmark.** Code that writes or reads Markdown uses kotmark, not a tool-specific format.
- **No new dependency** unless the specification of the task names it.

## Tests

Keep tests few and covering: one test per behaviour, shared fixtures instead of copies. Useful places:

| Test | Covers |
|------|--------|
| `examples/document/src/jvmTest` | the example article end to end (golden HTML, JATS, PDF) and `PaperPackageTest`, the paper in all formats |
| `snark-ktor/src/jvmTest/kotlin/topology` | coherence of static, Ktor and export topologies; reports in `snark-ktor/build/topology/` |
| `snark-agents/src/jvmTest` | operations, the graph, impact and basis, version comparison on the `revisions` package |
| `benchmarks/packages` + `defects.yaml` | each check finds its defect |

End-to-end scripts (Git Bash or Linux, with Node): `scripts/g0.sh` for gate G0 and `scripts/paper-eval.sh` for the
evaluation of the paper; both exit with the number of failed conditions.

## Working with specifications

The platform is developed from the specifications in `docs/specs/` (in Russian), one task `T<n>` at a time:

1. Read `AGENTS.md`, [docs/specs/README.md](specs/README.md), [00-architecture.md](specs/00-architecture.md) and
   the specification of the task.
2. Stay within the task. A problem outside it goes to `docs/specs/notes/progress.md` as a finding.
3. If the specification contradicts the code or the DataForge API, stop and describe the contradiction; its API
   signatures are sketches.
4. Implement, test, update the module docs and the Unreleased section of `CHANGELOG.md`, run `./gradlew check`.
5. Append a report to `progress.md` (Status, Changed, Tests, Deviations, Findings, Questions), one commit per task.

## Documentation

- A module's `README.md` is generated: edit `<module>/docs/README-TEMPLATE.md` and run
  `./gradlew :<module>:generateReadme`. The root README comes from [docs/README-TEMPLATE.md](README-TEMPLATE.md).
- Guides for people are in `docs/` ([authoring.md](authoring.md) with its Russian copy, [agents.md](agents.md),
  [getting-started.md](getting-started.md)); keep the two languages of the author manual in step.
- Code, KDoc, docs, CHANGELOG entries and progress reports are in English; large generated fragments carry a
  comment with "LLM generated code".
