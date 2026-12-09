# Module snark-check

Package checks: one catalog for authors and editors, with JSON and HTML reports

## Usage

## Artifact:

The Maven coordinates of this project are `space.kscience:snark-check:0.3.0-dev-4`.

**Gradle Kotlin DSL:**
```kotlin
repositories {
    maven("https://repo.kotlin.link")
    mavenCentral()
}

dependencies {
    implementation("space.kscience:snark-check:0.3.0-dev-4")
}
```

## Checks

A check looks at an article package, its journal profile and the document rendered in strict mode, and reports
problems as diagnostics. The same catalog serves an author before submission and an editor at intake.

```kotlin
object TitleLength : PackageCheck {
    override val id = "manifest.title.length"
    override val group = "manifest"
    override val network = false

    override suspend fun run(context: CheckContext, config: Meta): List<Diagnostic> {
        val title = context.pkg.descriptor.title?.get("en") ?: return emptyList()
        val limit = config["maxLength"].int ?: 200
        return if (title.length <= limit) emptyList() else listOf(
            Diagnostic("manifest.title.length", Severity.WARNING, "The English title is longer than $limit characters.",
                null, hint = "Shorten the title.")
        )
    }
}
```

Every `ERROR` and `WARNING` has a hint. Messages are in English.

## Plugin

The `SnarkCheck` plugin provides the built-in catalog; a plugin of a journal adds its own checks, such as
`TitleLength` above, the same way. `packageChecks()` gathers the checks of a context:

```kotlin
class JournalChecks : AbstractPlugin() {
    override val tag = PluginTag("journal.checks")
    override fun content(target: String): Map<Name, Any> = when (target) {
        PackageCheck.DF_TYPE -> mapOf(NameToken(TitleLength.id).asName() to TitleLength)
        else -> super.content(target)
    }
}

val context = Context { plugin(SnarkCheck); plugin(JournalChecks()) }
val report = runChecks(CheckContext(pkg, profile, document, offline = true), context.packageChecks())
```

The document of the context is the package rendered for export in strict mode, for example
`ExportPageContext(context, Name.EMPTY).renderDocument(pkg.content, Name.EMPTY, pkg.document,
pkg.renderOptions(profile, strict = true))`.

## Running checks

```kotlin
val context = CheckContext(pkg, profile, document, offline = true)
val report = runChecks(context, listOf(TitleLength))
println(report.toJson())
```

The journal profile sets the severity of a check and gives it parameters:

```yaml
checks:
  "manifest.title.length": { severity: error, maxLength: 120 }
  "cite.selfcitation": { severity: off }
```

A network check gives one `NOT_RUN` result offline or when the network fails, never a pass. A check that throws
is reported as `check.failed`. `CheckContext.http` is the network of the checks; tests give a stub.

## Report

`CheckReport` has the package identifier and version hash, the profile (`id@version`), the SNARK version, the
results with their check and group, the number of results per severity and the reproducibility level. Results are
sorted by group, code and location, and the report has no time stamp: the same package gives the same JSON. The
JSON format is described by [report.schema.json](docs/report.schema.json).

`report.toHtml()` gives the same report as one HTML page for people: the summary, the level and the results by
group with their places and hints. The styles are inside the page and it loads nothing else, so it can be sent
or archived as one file; text from the package is always shown as text.

`report.toData()` is the JSON form (`CheckReportData`, the result of the operation `package.check`), and
`data.toReport()` gives the report back, so a caller of the operation writes the same JSON and HTML files.

## Catalog

| Check | Default | What it checks |
|-------|---------|----------------|
| `manifest.required` | error | The manifest fills every path of `required` in the profile |
| `manifest.format` | error | SPDX license expression, ORCID with its check digit, ROR identifier, e-mail, language tags |
| `manifest.authors.alias` | warning | The manifest has both `authors` and `contributors` |
| `manifest.abstract.length` | warning | An abstract has at most `maxWords` words (250) |
| `manifest.keywords.count` | warning | The keywords in each language number from `min` to `max` (only if the profile sets them) |
| `structure.labels` | as rendered | Problems of labels, references and templates found while rendering |
| `structure.math` | as rendered | Formulas that can't be rendered, missing or unused diagram files |
| `structure.unreferenced` | warning | A figure, table or listing that the text never refers to |
| `structure.images` | error / warning | An image is a file of the package (error), has `alt` (warning), is at least `minWidth`×`minHeight` pixels (warning, if the profile sets them) |
| `structure.links.internal` | error | A relative link leads to a file of the package |
| `names.collision` | error | No two files of the package get the same data name (`intro.md` and `intro.html`, `x.md` and `x/index.md`) |
| `graph.cycle` | error | No node of the research object is derived from itself over `derived-from`, `transcludes`, `layered-by` links; added by `snark-agents` |
| `kind.against-evidence` | warning | A node does not rest on a node of a lower kind over `derived-from` or `transcludes` (ranks: observation 3, processed 2, claim 1, surface 0); added by `snark-agents` |
| `artifacts.immutable` | error | `artifacts[].ref` is a DOI, a SWHID or a URL with a full commit hash, not a branch or tag |
| `artifacts.license` | warning | Every artifact has a `license` |
| `declarations.present` | error | The declarations in `required` of the check (by default the `declarations.*` paths of the profile `required`) are present |
| `declarations.ai` | error | With `declarations.ai.used: true`, the declaration has a `statement` and names its `tools` |
| `cite.keys` | as rendered | Citation problems found while rendering: unknown keys, unused sources, a missing bibliography |
| `cite.fields` | warning | A source has authors or editors, a year, a title and the source its type needs (journal, publisher, URL) |
| `cite.doi.format` | warning | A DOI has the form `10.<prefix>/<suffix>`; no two sources share a DOI |
| `cite.selfcitation` | info | The share of sources with an author of the package is at most `maxShare` (0.3) |
| `cite.nodoi` | info | The share of journal articles without a DOI is at most `maxShare` (0.5) |
| `cite.doi.exists` | warning | network: the DOI is registered in Crossref or, for other agencies, at doi.org |
| `cite.metadata.match` | warning | network: title (similarity at least `minSimilarity`, 0.8) and year match the Crossref record |
| `cite.retracted` | warning | network: the Crossref record (`updated-by`, also from Retraction Watch) has a retraction, withdrawal, removal or expression of concern; a correction is `info` |
| `structure.links.external` | warning | network: links and images of other sites answer (HEAD, then GET) |
| `artifacts.reachable` | warning | network: the DOI, SWHID or URL of an artifact resolves |

`manifestChecks`, `structureChecks`, `artifactChecks`, `referenceChecks` and `networkChecks` list the checks. An
author of a source is an author of the package if their ORCID is the same or, without ORCID, the surname and the
first initial are; names in other scripts are not transliterated. The SPDX License List 3.29.0 is bundled. Quote URLs in
YAML values, `orcid: "https://orcid.org/0000-0002-1825-0097"`: the YAML reader rejects them unquoted.

## Reproducibility level

The report gives the level the package reaches:

* `U0` — no `ERROR` in the `manifest` and `declarations` groups, and every artifact has a license;
* `U1` — in addition, every artifact is referenced immutably;
* `none` — otherwise.

A level is claimed only when the checks behind it ran: a profile that switches `artifacts.license` off gets
`none`, and one that switches `artifacts.immutable` off gets at most `U0`.

## Network

`KtorCheckHttp` sends at most 5 requests at once and retries a `429` answer after a pause; `CachedCheckHttp` keeps
definite answers in `.snark/cache/http/` of the package with the date they were received (30 days by default):

```kotlin
KtorCheckHttp().use { network ->
    val http = CachedCheckHttp(network, packageDirectory.resolve(CachedCheckHttp.DEFAULT_PATH))
    val report = runChecks(CheckContext(pkg, profile, document, offline = false, http = http), checks)
    report.dataDate   // the date of the oldest response used, also in the JSON
}
```

Crossref requests carry the `crossref.mailto` address of the journal profile. When no address at all can be
reached, a link check is reported as not run, never as a list of broken links.

## Benchmark packages

`benchmarks/packages/` holds packages with known defects, each with a truth file `defects.yaml` (see
`benchmarks/README.md`). `BenchmarkDefect.read(directory)` reads it: the defect, its place, the check and code that
report it, and whether it is found `offline`, only with the `network`, or by no check (`none`). The acceptance test
checks that the catalog finds exactly the offline defects of every package.
