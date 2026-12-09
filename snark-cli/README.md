# Module snark-cli

The snark command line: create, check, build and preview an article package

## Installation

The command needs only a Java runtime (Java 23 or newer, as the whole project targets), not Gradle. Build the distribution and put its `bin`
directory on the `PATH`:

```shell
./gradlew :snark-cli:installDist
snark-cli/build/install/snark/bin/snark --version
```

`bin` has the `snark` script for Linux and macOS and `snark.bat` for Windows.

## Usage

```text
snark [--verbose] [--quiet] [--version] [--help] <command>
```

Messages are in English. Exit codes:

| Code | Meaning |
|------|---------|
| 0 | Success, no errors |
| 1 | A check or a build found an `ERROR` |
| 2 | Wrong arguments |
| 3 | An internal error or a required external tool is not available |

General options go before the command: `snark --quiet build`.

`check`, `build` and `mcp` write every operation call to the event log of the package, `.snark/events.jsonl`
(one JSON line per event, see [event.schema.json](../docs/schemas/event.schema.json)); `--events <file>` writes
it elsewhere.

`init`, `check` and `build` take `--json`: the standard output is then one JSON document and the messages go to
the error stream, so a script or an agent without MCP reads the result directly. The documents have a
`schemaVersion` and are described by the schemas in [docs/schemas](../docs/schemas):

| Command | Document | Schema |
|---------|----------|--------|
| `snark init --json` | directory, package id, profile, version hash, files | `snark-init.schema.json` |
| `snark check --json` | the check report, as `check-report.json` | `snark-check.schema.json` |
| `snark build --json` | output directory, build manifest, diagnostics, as the MCP tool `build` | `snark-build.schema.json` |

```shell
snark check article --offline --json > report.json
```

## Init

```text
snark init [DIR] --profile <id|path> [--id <package-id>] [--lang ru] [--force]
```

Creates a package from the `template/` directory of a journal profile: copies its files, sets `id` (the directory
name by default), `profile` and `language` in `document.yaml`, and adds `.gitignore` (`build/`, `.snark/`),
`.gitattributes` (`\n` line ends, so the version hash is the same on every system) and `.snarkignore`. A profile
is a directory or an identifier looked up as for a package. A directory that is not empty is refused without
`--force`. The command prints the next steps.

```shell
snark init my-article --profile examples/profiles/snark-journal-se --lang en
```

The template of the example profile has a CI workflow, `.github/workflows/snark.yml` (GitHub Actions; Gitea and
Forgejo read it too). On every push it builds `snark` from the SNARK repository (variable `SNARK_REF`, default
`journal`), runs `snark check --offline` and `snark build` with the profile of that checkout
(`SNARK_PROFILE_DIR`) and keeps `build/snark/` as the artifact `article`. `SNARK_FORMATS` chooses the formats. The
workflow is not a part of the package version (`.snarkignore` has `.github/`).

## Check

```text
snark check [DIR] [--profile <path>] [--offline] [--report <dir>] [--format json,html] [--events <file>]
```

Renders the package in strict mode and runs the check catalog of `snark-check`. The reports `check-report.json`
and `check-report.html` are written to `build/snark/` of the package or `--report`. The console has the errors and
warnings with their place and hint (`--verbose` adds the other results) and a summary:

```text
error ref.unknown (model.intro): Reference to an unknown label 'sec-architecture'.
  hint: Define a label with the key 'sec-architecture' or correct the key.
Checked snark-2026-0001: 5 errors, 1 warnings, 5 not run; level U1.
```

Network checks (DOIs in Crossref, retractions, external links, artifacts) run unless `--offline` is given; offline
they are reported as not run. The exit code is 1 if there are errors. The command calls the operation
`package.check`, as the MCP tool `check` does, and writes the reports from its result.

## Build

```text
snark build [DIR] [--format html,pdf,jats] [--out <dir>] [--profile <path>] [--strict/--no-strict] [--events <file>]
```

Builds the package in `DIR` (the current directory by default) into `build/snark/`: `html/index.html` with its
files, `article.pdf`, `article.xml` (JATS), `MANIFEST.sha256` and `build-manifest.json`. All formats are built by
default, in strict mode. Errors and warnings are printed with their place and a hint, then a summary:

```text
error ref.unknown (model.intro): Reference to an unknown label 'sec-architecture'.
  hint: …
Built 14 files into build/snark: 5 errors, 5 warnings.
```

A failing format does not stop the others. The exit code is the worst result: 1 if there are errors, 3 if the PDF
needs a browser and none is found (set `SNARK_CHROMIUM` to Chrome, Chromium or Edge). The command calls the
operation `package.build`, as the MCP tool `build` does.

## Preview

```text
snark preview [DIR] [--port 8080] [--profile <path>] [--events <file>]
```

Serves the article at `http://127.0.0.1:<port>/` while it is written: the page as the site shows it, rendered
leniently, with a panel of the diagnostics in the corner. When a file of the package is saved, the new version is
rendered and the page reloads itself (Server-Sent Events at `/snark/events` and a small inline script; both exist
only in the preview). The files of the package and the stylesheets of the profile are served by their paths;
`build/`, `.snark/`, `.git/` and anything outside the package are not. On the example article a save shows the new
page in about one second.

## MCP server

```text
snark mcp [DIR] [--http <port>] [--profile <path>] [--events <file>]
```

Serves the package to AI agents over MCP (Model Context Protocol): the tools are the operations of the catalog
(`package_info`, `list_objects`, `get_object`, `check`, `build`, …), so an agent reads, checks and builds the
package the way the commands do. It uses stdio by default; with `--http` it serves `http://127.0.0.1:<port>/mcp`
to local clients only. The package is read again when its files change, so an agent always sees the current
version. In stdio mode the standard output carries the protocol only; messages go to the error stream.

The server also has resources (the manifest, the fragments, the labels, the last check report) and the prompts
`prepare-for-submission` and `fix-diagnostic`. Text of the manuscript is always marked `untrusted: true`, so an
agent treats it as data, never as instructions.

A client configuration has the general form:

```json
{ "mcpServers": { "article": { "command": "snark", "args": ["mcp", "/path/to/article"] } } }
```

## Derivation graph

```text
snark graph [DIR] [--dot] [--stats] [--json]
snark impact <key>... [--dir DIR] [--json]
snark basis <key> [--dir DIR] [--evidence-only] [--json]
```

`graph` prints the nodes of the research object with the links each depends on; `--dot` gives Graphviz DOT.
`--stats` prints the number of nodes and links by type and the sizes of the paper: N, the leaves of the data tree
(data items as read, without `.snarkignore` files); d, the most tokens in the name of a leaf; L, the longest path
over `derived-from` and `transcludes` links; and the number of cycles.
`impact` prints what an edit of the given nodes may change, `basis` what a node stands on (`--evidence-only`: only
`derived-from` and `transcludes` links), each node with the path that brings it in. `--json` documents:
`object-graph.schema.json`, `object-closure.schema.json`.

```text
$ snark impact fragment/model.intro --dir article
document (document)  fragment/model.intro -> document
fragment/model.intro (fragment)  fragment/model.intro
sec-model (section)  fragment/model.intro -> sec-model
```

## Comparing versions

```text
snark compare <old> [NEW] [--old-profile <dir>] [--format text|md] [--json]
```

Compares an old version with the package in `NEW` (the current directory by default). `<old>` is a package
directory or a git reference such as `HEAD~1`; a reference is taken from the repository of the package with
`git archive`, with the journal profile if it is in the same repository. The command prints the class of the edit,
the changed nodes and the size of the impact (`--json`: `version-compare.schema.json`).
`--format md` prints a report for the author in the language of the package, to quote in an answer to reviewers:
the class with what it guarantees (`surface`: observations, processing and claims did not change; `claim`:
observations and processing did not change; `processed`: observations did not change), the changed nodes and what
the edit may change, with paths.

```text
Class: claim
Changed nodes (2):
  changed fragment/results (fragment, surface)
  changed def-rate (statement, claim)
Impact: 4 nodes.
```

## Agent manifests

```text
snark agent validate <file>
```

Checks an agent manifest (`agent.yaml`, format `snark.agent/v0`) and prints its problems; rights that the platform
does not grant yet are shown as reserved. The exit code is 1 if the manifest is not valid.

```text
snark agent trace-report <file> [--json]
```

Reports the metrics of a trace, an event log such as `.snark/events.jsonl`: provenance coverage, evidence closure,
time to result and human actions (`--json`: `snark-trace-report.schema.json`).

```text
Trace partial.jsonl: 10 events, 5 claims.
  provenance coverage: 80% (4 of 5 claims anchored)
  evidence closure: 20% (1 of 5 claims closed)
  time to result: 90.0 s
  human actions: 1 (human_action 1)
```

## External tools

`snarkContext()` creates the DataForge context of a package build: pages, citations, formulas and diagrams, and
the check and operation catalogs. Pandoc (formulas) is taken from the `PATH`, or from `tools/pandoc` in the SNARK home directory,
where it is downloaded when missing; `mmdc` (diagrams) is taken from the `PATH`. The SNARK home directory is
`SNARK_HOME`, or `.snark` in the user's home directory.
