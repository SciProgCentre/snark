<#-- LLM generated code: root README template -->
# SNARK

In Lewis Carroll's "The Hunting of the Snark", the Snark is something everybody wants to get, but nobody knows what
it is. The same is true for this project, but it has a narrower scope. SNARK could be read as "Scientific Notation And
Research works in Kotlin" because it can be used for automatic creation of research papers. But it has other purposes
as well.

To sum it up, **SNARK is an automated data transformation tool with the main focus on document and web page
generation**. It is based on the [DataForge framework](https://github.com/SciProgCentre/dataforge-core).

SNARK **is not a typesetting system** itself, but it can use typesetting systems such as Markdown, LaTeX or Typst
to do data transformations.

## Concepts

A SNARK process is a transformation of a data tree. Initial data can include texts, images, static binary or textual
data, or even active external data subscriptions. The result is usually a tree of documents or a site served directly.

**Data** is any kind of content, computed lazily, with additional metadata (DataForge `Meta`).

A typical pipeline:

1. **Read** raw data into a `DataTree<Binary>`, for example from a directory.
2. **Preprocess** (optional): transform raw text or metadata, for example with templates.
3. **Parse** known formats into page fragments (Markdown, HTML) or metadata (YAML, JSON).
4. **Render** a site layout that places fragments on pages.
5. **Postprocess**: resolve links and numbering that are known only during rendering.

Data layout and page layout are independent: the same layout works with different data and vice versa.

## Quick start

```kotlin
suspend fun main() {
    val context = Context { plugin(SnarkHtml) }
    val snarkHtml = context.request(SnarkHtml)

    val siteData = snarkHtml.parseDirectory(Path("data"))

    snarkHtml.staticSite(siteData, Path("build/site")) {
        static("assets")
        page("index") {
            head { title("My site") }
            body { fragment(data.resolveHtml("home")) }
        }
    }
}
```

This renders `data/home.md` into `build/site/index.html` and copies `data/assets`.
To serve the same site with Ktor, see [snark-ktor](snark-ktor).

SNARK subsystems are DataForge plugins. A `Context` is used for dependency injection, lifecycle and discovery of
readers and processors: load a plugin with `plugin(SnarkHtml)` and get it with `context.request(SnarkHtml)`.

## Journal

The branch `journal` builds the tool set of a scientific journal on SNARK: article packages, journal profiles, checks,
HTML, PDF and JATS, the `snark` command and an MCP server for AI agents.

* [The journal branch](docs/journal.md) — what it adds, where to start for each role, map of the repository
* [Author manual](docs/authoring.md) ([по-русски](docs/authoring.ru.md)) — writing, checking, revising and
  submitting an article
* [Developer manual](docs/developing.md) — build, architecture, adding operations and checks, rules of the outputs
* [AI agents](docs/agents.md) — connecting an agent to a package

## Guides

* [Site design](snark-html/docs/site-design.md) — data layout, page layout, static and dynamic rendering
* [Data](snark-html/docs/data.md) — reading and parsing data, metadata, custom formats
* [Links](snark-html/docs/links.md) — link resolution and postprocessing
* [Languages](snark-html/docs/languages.md) — multi-language sites
* [Documents](snark-documents) — scientific documents with automatic numbering
* [Article packages](snark-package) — publication manifest and version hash of a document directory
* [Citations](snark-cite) — bibliography files and reference lists
* [Formulas and diagrams](snark-math) — MathML and SVG rendered at build time
* [Package checks](snark-check) — one catalog of checks for authors and editors, with JSON and HTML reports
* [PDF](snark-pdf) — the article as PDF from the same rendered document as the page
* [JATS](snark-jats) — the article as JATS 1.4 XML for archives and aggregators
* [Command line](snark-cli) — the `snark` command for authors and CI
* [Operations](snark-agents) — the operation catalog behind CLI commands and MCP tools
* [Getting started](docs/getting-started.md) (по-русски) — how to install and work with the platform: authors,
  editors, agents, Gradle, CI, the journal site and development
* [AI agents](docs/agents.md) — connecting an agent to a package, fixing diagnostics, agent manifests and traces
* [Serving with Ktor](snark-ktor) and the [MCP server](snark-ktor/docs/mcp.md)
* [Gradle plugin](snark-gradle-plugin) — distribution, MCP task and deployment

## Examples

* [examples/document](examples/document) — a Ktor server that renders scientific documents from a data directory.

## Modules
${modules}
