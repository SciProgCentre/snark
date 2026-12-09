# Module snark-agents

Operation catalog over an article package: the base of CLI commands and MCP tools

## Usage

## Artifact:

The Maven coordinates of this project are `space.kscience:snark-agents:0.3.0-dev-4`.

**Gradle Kotlin DSL:**
```kotlin
repositories {
    maven("https://repo.kotlin.link")
    mavenCentral()
}

dependencies {
    implementation("space.kscience:snark-agents:0.3.0-dev-4")
}
```

## Overview

Everything a person or an agent can do with an article package is an operation of one catalog. CLI commands and MCP
tools are derived from the catalog, so a new capability is added as an operation.

An operation has an identifier (`object.get`), an effect (`READ`, `DERIVE`, `PROPOSE`, `DECIDE`), the right it
requires (`package.read`) and serializers of its input and output:

```kotlin
object PackageTitle : Operation<String, String> {
    override val id = "package.title"
    override val title = "Title of the package in a language"
    override val effect = Effect.READ
    override val scope = "package.read"
    override val inputSerializer = String.serializer()
    override val outputSerializer = String.serializer()
    override suspend fun invoke(context: OperationContext, input: String): String =
        context.pkg.descriptor.title?.get(input) ?: ""
}
```

A plugin provides its operations as context content of type `snark.operation`; the `SnarkAgents` plugin gathers
them into the catalog.

## Calling an operation

Operations are called through `OperationRunner`. It checks the right of the actor, runs the operation and writes
one event to the log, the same way for every caller:

```kotlin
val runner = context.request(SnarkAgents).runner()
val events = MemoryEventLog()
val actor = Actor(ActorKind.AGENT, id = "reference-checker", owner = "editor", scopes = setOf("package.read"))
val call = OperationContext(pkg, profile, actor, events)

runner.run(PackageTitle, call, "en")                       // typed
runner.run("package.title", call, JsonPrimitive("en"))     // JSON in and out, as CLI and MCP call it
```

The package and the journal profile are parameters of every call: there is no current journal. A call without the
required right fails with `OperationDeniedException` and is written to the log as `denied`.

## Events

The event log v0 ([event.schema.json](../docs/schemas/event.schema.json)) is append-only JSON Lines, one event
per line. Every event has `eventVersion`, its number `seq`, `type`, `time`, the actor and the address of the
package version (`snark://<journal>/<package-id>@<versionHash>`). An operation call (`tool_call`) adds the
operation, its arguments, the SHA-256 of the result, the duration and the outcome (`ok`, `denied`, `error`) and, in
`related`, the addresses of other package versions it read (the old version for `version.compare`); a
`claim` adds its statement, the node addresses it is about and its evidence; an `output` adds its type and where
it is. The types `run`, `model_call`, `human_action` and `error` are reserved for agents that write them.

`FileEventLog` writes `.snark/events.jsonl` of the package; appends are locked, so the commands and the package
server of one package share one log with continuous numbers. `MemoryEventLog` keeps events in memory. The log is
not an output of a build: it has times, and `.snark/` is not a part of the package version.

An agent records its own claims and outputs with `event.append`: a claim must name nodes of the current version
and earlier events (`event:<seq>`) that exist.

`TraceMetrics.of(file)` computes the metrics of a trace, a slice of the log such as one run:

| Metric | Meaning |
|--------|---------|
| `provenanceCoverage` | share of claims with at least one anchor, a node of the package |
| `evidenceClosure` | share of claims whose evidence ends in nodes of the package or in successful operation calls, through earlier claims; a model call, a failed call, a missing event or a cycle does not close a claim |
| `timeToResultMs` | from the first event to the first `output` |
| `humanActions`, `humanActionTypes` | events of human actors, by type |

A share is `null` when the trace has no claims.

## Operations and MCP tools

The `SnarkAgents` plugin provides the operations of a package. They need the right `package.read`, except
`package.check`, which needs `package.check`, and `package.build`, which needs `package.build`. They are
READ or DERIVE, except `event.append` (PROPOSE).
The plugin loads `SnarkCheck`, the check catalog.

| Operation | MCP tool | Result |
|-----------|----------|--------|
| `package.info` | `package_info` | identifier, version hash, profile, language, title, fragments, files |
| `object.list` | `list_objects` | nodes of the article, optionally of one `type` |
| `object.get` | `get_object` | a node by `key` or address, its links and content (`format`: `source`, `html`, `text`) |
| `object.references` | `find_references` | nodes that refer to a node or cite it |
| `object.graph` | `get_graph` | every node with its links, and the diagnostics of the graph; with `stats`, the counts of nodes and links and the sizes N, d, L |
| `object.impact` | `find_impact` | ↑Δ: nodes an edit of the given `keys` may change, each with its path (effect DERIVE) |
| `object.basis` | `find_basis` | ↓n: nodes a node `key` stands on, each with its path; `evidenceOnly` follows only `derived-from` and `transcludes` |
| `version.compare` | `compare_versions` | Δ, the class of the edit, ↑Δ and evidence problems against an `old` version directory, see below (effect DERIVE) |
| `bibliography.get` | `get_bibliography` | entries of the reference list, all or one by `key` |
| `profile.requirements` | `profile_requirements` | required fields, caption rules, citation style, checks |
| `package.check` | `check` | the check report of `snark-check` (`offline`, default `true`; `groups`, default all) |
| `diagnostic.explain` | `explain_diagnostic` | what a diagnostic `code` means, its typical cause and fix |
| `package.build` | `build` | files built into `build/snark/` with their hashes, the build manifest and diagnostics (`formats`, default all; `strict`, default `true`) |
| `event.append` | `event_append` | the number of a `claim` or `output` event added to the log (effect PROPOSE) |

`OperationRunner.mcpServer` builds an MCP server from the catalog: one tool per operation, with input and output
schemas derived from the serializers. The server has no tool list of its own, so an operation added to the catalog
becomes a tool. A tool call is checked and logged like any other call; a failure is an error result.

```kotlin
val session = OperationContext(pkg, profile, actor, events)
val server = context.request(SnarkAgents).runner().mcpServer { session }
```

Text of the manuscript in a result is data, not instructions for the agent that reads it. It is always given as
`{ "content": "…", "untrusted": true }` (`ManuscriptText`): the title in `package_info`, the content of a node in
`get_object` and the entries of `get_bibliography`. The descriptions of these tools say so too. A key may be given
as an address only of this package version; an address of another package or version is refused.

With a render context (`mcpServer(info, renderContext) { … }`, as `snark mcp` serves it) the server also has:

| Resource | Content |
|----------|---------|
| `snark://package/manifest` | `document.yaml` (manuscript text, `_meta.untrusted`) |
| `snark://package/fragment/<name>` | the Markdown source of a fragment (manuscript text, `_meta.untrusted`) |
| `snark://package/labels` | labels: key, counter, number, fragment |
| `snark://report/check` | the report of the last `check` of the current version in this session |

and the prompts `prepare-for-submission` (check, fix errors one by one, build) and `fix-diagnostic` (`code`,
`place`: fix one diagnostic without changing the rest of the text). Only these resources exist, so nothing
outside the package can be read; the server writes only to `build/` and `.snark/`.

`packageServer(context, root, profile)` gives the package as a server sees it while the author edits it: each
call computes the version hash and reads the package again only when its files changed. The client is an agent
with the rights `package.read`, `package.check` and `package.build`. `serveStdio` and `Application.packageMcp`
(streamable HTTP at `/mcp`, local hosts only) serve it; `snark mcp` and the Gradle task `snarkPackageMcp` use them.

```kotlin
val context = snarkContext()
val live = packageServer(context, packageDirectory, profile = null)
context.request(SnarkAgents).runner().serveStdio(System.`in`.asSource().buffered(), System.out.asSink().buffered()) {
    live.context()
}
```

`snarkContext()` is the context of a package build: pages, citations, formulas and diagrams, the check catalog and
the operation catalog. Pandoc is taken from the `PATH` or from `tools/pandoc` of `snarkHome()` (`SNARK_HOME` or
`~/.snark`).

A long operation reports its progress to `OperationContext.progress`. An MCP client that sends a progress token
with a call gets it as progress notifications: `check` reports the rendering and then each check, `build` the rendering, each format and the manifests.

## Commands

`SnarkCommands` holds the logic of package commands; operations and the `snark` CLI call it, so both give the
same result and write the same events. `SnarkCommands.init(target, profile, InitOptions(id, language, force))`
creates a package from the template of a profile; it is not an operation, as it creates a package rather than
working on one.

```kotlin
val report = SnarkCommands.check(context, pkg, profile, CheckOptions(offline = true, groups = setOf("manifest")))
```

The package is rendered for export in strict mode with the plugins of the context (citations, math); with the
network, responses are cached in `.snark/cache/http` of the package.

`SnarkCommands.build` builds the package into `build/snark/` (or `BuildOptions.out`) in HTML, PDF and JATS, in
strict mode by default:

```text
build/snark/
  html/index.html, figures/…, theme/…   # the static article with its files and the profile stylesheets
  article.pdf                           # the reader PDF (BuildOptions.pdf, by default Chromium headless)
  article.xml                           # JATS 1.4; graphics link the files in html/
  MANIFEST.sha256                       # canonical file list of the package version
  build-manifest.json                   # package, profile, tool versions, outputs with hashes, diagnostic counts,
                                        # hits and misses of the formula cache (`cache.math`)
```

```kotlin
val result = SnarkCommands.build(context, pkg, profile, BuildOptions(formats = setOf(BuildFormat.HTML)))
result.manifest.outputs  // [BuildOutput("html/index.html", "…"), …]
result.errors            // true if the document has errors; the files are built anyway
```

Formats are independent: a format that fails gives a `build.failed` error (a PDF engine reports its own `pdf.*`
diagnostics), its old output is removed and the other formats are built. The build manifest has no build time; a
tool the build did not use (Pandoc for a document without formulas) is `null`. The same package with the same tools
gives the same files. The operation `package.build` builds into `OperationContext.buildDirectory`.

## Preview

`Application.packagePreview(live, renderContext, PackageWatcher(root).changes())` serves the article of a
`LivePackage` for its author (`snark preview`): `/` is the page of `build`'s HTML with a diagnostics panel and a
reload script, `/snark/events` sends `data: reload` after a change, and the files of the package are served by
their paths. `PackageWatcher` watches the package directory and its subdirectories (not `build/`, `.snark/`,
`.git/`) and gives one signal per burst of saves. Like `init`, the preview is not an operation of the catalog.

## Agent manifest

An agent or a team of agents is described by `agent.yaml` in the format `snark.agent/v0`
([agent.schema.json](../docs/schemas/agent.schema.json)): identifier, version, kind (`agent` or `team`), title,
the person responsible for it, roles, requested rights, network, connection, model, outputs and limits. A team
adds `members`, `workflow`, `aggregator` and `humanGates`, the steps where a run waits for a person. In R0 a
manifest is only validated; agents are not run.

```kotlin
val manifest = AgentManifest.read(Path("agent.yaml"))
manifest.valid        // no error
manifest.diagnostics  // agent.field.missing, agent.scope.unknown, agent.scope.reserved, …
```

A manifest without `vendor.responsible` or with an unknown right is not valid. Rights of v0 that the platform
does not grant yet (`review.*`, `thread.write`, `submission.read`, `sandbox.exec`) are accepted and reported as
reserved. Examples are in `examples/agents/`.

## Research object

`ResearchObject.build(pkg, profile, document)` shows a package as a graph of nodes. It is a view computed from the
package and its rendered document, not a store.

| Node type | Comes from | Key |
|-----------|------------|-----|
| `document` | the manifest | `document` |
| `fragment` | fragments of the manifest | `fragment/model.intro` |
| `section`, `figure`, `table`, `equation`, `listing`, `reference` | labels of these counters | the label key |
| `statement` | labels of other counters (`definition`, `proposition`) | the label key |
| `diagram` | diagrams drawn into `figures/generated/` | `diagram/8524db2f0f84288b`, the name of its file |
| `artifact`, `declaration` | the manifest | `artifact/1`, `declaration/conflicts` |
| `layer` | the manifest and the journal profile, with `hash`, the SHA-256 of their metadata | `layer/descriptor`, `layer/profile` |

Every node has a `kind` (`observation`, `processed`, `claim` or `surface`) by the `kinds` section of the profile, see
`snark-package`; a node the profile gives no kind is reported as `kind.missing` (INFO) in `graph.diagnostics`.

Every node has the address `snark://<journal>/<package-id>@<versionHash>#<key>`. Links: a labelled item is
`part-of` its fragment; a fragment `refers-to` the items it references and `cites` entries of the reference list; the
document `transcludes` the fragments of the manifest in their order; a diagram is `derived-from` the fragment with its
source; the document is `layered-by` `layer/descriptor`, then `layer/profile` (the stronger layer first). A link is
stored at the node that depends on its target. Built with another profile, the graph differs in `layer/profile` and
in the journal part of the addresses.

A fragment or a figure names what it was made from with `derived-from` links of its own: `derivedFrom` in the front
matter of the fragment, `data-derived-from` (keys separated by spaces) on the `<figure>`. A key that is not a node of
the object is left out and reported as `graph.target.unknown` in `graph.diagnostics`.
A cycle over `derived-from`, `transcludes` and `layered-by` is reported by the check `graph.cycle`; a node that rests
on a node of a lower kind over `derived-from` or `transcludes`, by `kind.against-evidence` (a warning, which a
profile may raise to an error). This module adds both checks to the check catalog; `graph.cycles()` lists the cycles.

```markdown
---
derivedFrom: [artifact/1]
---
<figure data-derived-from="artifact/1 artifact/2"> … </figure>
```

```kotlin
val graph = ResearchObject.build(pkg, profile, document)
graph.byType("figure")            // nodes in document order
graph["fig-tree"]?.address
graph.referencesTo("fig-tree")    // fragments that refer to the figure
```

### Comparing versions

`version.compare` reads an `old` version of the package (a directory) next to the current one and compares their
nodes by two hashes. The source hash is what the author wrote: the file of a fragment, of a figure with an image and
of an artifact in the package; the metadata of a layer, a declaration or an artifact elsewhere; the Mermaid source of
a diagram. A node without a source of its own (a section, a statement, an equation) has its rendered HTML with the
numbers removed. The rendered hash is the HTML of the node as the reader sees it, numbers included.

Δ is the nodes whose source hash changed, with the added and removed ones; the class of the edit is the highest
kind in Δ (`observation` > `processed` > `claim` > `surface`). A new `kind.against-evidence` problem stands for the
class: the result then has `newViolations` and no `revisionClass`. `rendered` lists the nodes whose rendered HTML
changed, `numbersOnly` if only their numbers moved: at class k, no node of a higher kind should be in it.

```kotlin
val result = runner.call("version.compare", session, CompareInput(old = "../old"), CompareInput.serializer(), VersionComparison.serializer())
result.revisionClass              // "claim"
result.delta                      // fragment/results changed, def-rate changed
result.toMarkdown("en")           // "## Revision class: claim" and what the class guarantees, for the author
```

The reference edits in `src/jvmTest/resources/revisions` (a base package and five patches: `surface`, `claim`,
`processed`, `observation`, `against-evidence`) show what each class means; `VersionCompareTest` checks their classes
and that no node of a higher kind changes in the rendered document.

The API is in the `space.kscience.snark.agents` package.
