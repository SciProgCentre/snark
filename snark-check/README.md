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
