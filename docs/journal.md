<!-- LLM generated code: navigation page of the journal branch -->
# The journal branch

The branch `journal` turns SNARK, a data-transformation and document framework, into the tool set of a scientific
journal: SNARK Journal. Authors, editors and AI agents work on one **research object**, the package of an article,
and everything they do with it is an operation of one catalog, available as a `snark` command, a Gradle task and an
MCP tool. Version `0.3.0-dev-4`; the branch is not merged into `main` yet.

## Where to start

| You are | Read |
|---------|------|
| an author writing an article | [Author manual](authoring.md) ([по-русски](authoring.ru.md)) |
| anyone installing the platform (in Russian) | [Getting started](getting-started.md): authors, editors, agents, Gradle, CI, the journal site |
| an editor describing a journal | [Journal profile](../snark-package/README.md#journal-profile), the profiles in [examples/profiles](../examples/profiles) |
| connecting an AI agent | [AI agents](agents.md), [MCP server](../snark-ktor/docs/mcp.md) |
| a developer of the platform | [Developer manual](developing.md) |

## What the branch adds

| Release | What | Modules |
|---------|------|---------|
| R0 "Foundation" | the article package and its version hash; journal profiles laminated over the package; one resolved document for HTML, PDF and JATS; formulas and diagrams at build time; citations with CSL; one catalog of checks with reports; the `snark` command, preview, Gradle plugin and CI; the operation catalog with an event log and the MCP server; agent manifests and traces | `snark-package`, `snark-cite`, `snark-math`, `snark-check`, `snark-pdf`, `snark-jats`, `snark-agents`, `snark-cli`, `snark-gradle-plugin` |
| R1 (paper) | coherence of three delivery topologies; the derivation graph of the research object with impact and basis queries; kinds of nodes and the revision class of an edit; comparison of versions; the paper on SNARK for MDPI *Technologies* and its evaluation | `snark-ktor`, `snark-agents`, `snark-package`, `examples/packages/snark-model` |

The modules of `main` (`snark-core`, `snark-html`, `snark-ktor`, `snark-pandoc`, `snark-documents`) are kept and
extended; their guides are listed in the [README](../README.md).

## The `snark` command

| Command | For |
|---------|-----|
| `snark init` | create a package from the template of a journal |
| `snark preview` | see the article in a browser while writing |
| `snark check` | check the package against the journal |
| `snark build` | HTML, PDF and JATS |
| `snark graph`, `snark impact`, `snark basis` | the graph of the article; what an edit may change; what a node stands on |
| `snark compare` | what changed against an older version, and the class of the edit |
| `snark mcp` | the package for an AI agent over MCP |
| `snark agent validate`, `snark agent trace-report` | check an agent manifest; metrics of a trace |

Reference: [snark-cli](../snark-cli/README.md).

## Map of the repository

| Place | What is there |
|-------|---------------|
| `snark-*/` | modules; `<module>/README.md` is generated from `<module>/docs/README-TEMPLATE.md` |
| `docs/` | these guides; [schemas](schemas) of the JSON outputs, the agent manifest, events and processes |
| `docs/specs/` | specifications (in Russian): [index](specs/README.md), [kickoff](specs/KICKOFF.md), [concept](specs/01-concept.md), [architecture](specs/00-architecture.md), R0-01…R0-11, [R1 paper index](specs/R1-paper-index.md), R1-11…R1-14, [backlog R1–R3](specs/R1-R3-backlog.md) |
| `docs/specs/notes/` | [progress](specs/notes/progress.md) (a report per task, owner decisions, findings), [G0 gate](specs/notes/g0.md), [paper evaluation](specs/notes/paper-eval.md), [brief for editing the paper](specs/notes/paper-brief.md) |
| `examples/document` | the example article and the journal site on Ktor; tests of the article and the paper |
| `examples/packages` | packages: `snark-model` (the paper), `cache-note`, `trace-review` |
| `examples/profiles` | journal profiles: `snark-journal-se` (an example journal), `mdpi-technologies` |
| `examples/agents` | agent manifests |
| `benchmarks/` | packages with known defects for the checks |
| `scripts/` | `g0.sh` (gate G0), `paper-eval.sh` (evaluation of the paper), `paper-docx.sh` (DOCX in the MDPI template) |
| `CHANGELOG.md` | changes; the Unreleased section is the branch |

## Status and verification

- **Gate G0** (end of R0): three articles rebuilt byte-identically, numbers and link targets agreeing across
  HTML, PDF and JATS — `scripts/g0.sh`, record in [g0.md](specs/notes/g0.md).
- **Paper evaluation** (R1): topology coherence, graph sizes, determinism, retargeting and recomputation —
  `scripts/paper-eval.sh`, record in [paper-eval.md](specs/notes/paper-eval.md).
- **Open:** a release tag and an archived release with a DOI; questions to the owner are at the end of
  [progress.md](specs/notes/progress.md).
