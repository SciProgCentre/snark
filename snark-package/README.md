# Module snark-package

Article packages: the publication manifest and the version hash of a document directory

## Usage

## Artifact:

The Maven coordinates of this project are `space.kscience:snark-package:0.3.0-dev-4`.

**Gradle Kotlin DSL:**
```kotlin
repositories {
    maven("https://repo.kotlin.link")
    mavenCentral()
}

dependencies {
    implementation("space.kscience:snark-package:0.3.0-dev-4")
}
```

## Overview

An article package is a document directory whose `document.yaml` also describes the publication: identifier,
version, license, contributors, artifacts and declarations. `PackageDescriptor` reads the same file as
`DocumentDescriptor` of [snark-documents](../snark-documents), so existing documents keep working.

```yaml
id: snark-2026-0001
version: 1
license: CC-BY-4.0
language: en
title: { ru: "Заголовок", en: "Title" }
contributors:
  - name: { ru: "Иванов И. И.", en: "Ivanov I. I." }
    orcid: "0000-0000-0000-0000"
    roles: [software]
    affiliations:
      - name: SPC
fragments:
  - { type: data, name: body }
```

```kotlin
val descriptor = PackageDescriptor.read(meta)
descriptor.title?.get("en")            // "Title"
descriptor.contributors.first().name   // localized name
```

A text field is a string or a node with one value per language. Only `id` is required; unknown keys are ignored.
If `contributors` is absent, the `authors` of the document descriptor are used.

## Manifest format

Package fields are top-level keys of `document.yaml`, next to the document keys (`route`, `fragments`,
`stylesheets`, `scripts`, `documentMeta`) described in [snark-documents](../snark-documents).

| Key            | Type                     | Meaning                                                        |
|----------------|--------------------------|----------------------------------------------------------------|
| `id`           | string, required         | Package identifier, unique within the journal                  |
| `version`      | integer, default `1`     | Number of the submitted version                                |
| `license`      | string                   | SPDX identifier of the text license, for example `CC-BY-4.0`   |
| `profile`      | string                   | Journal profile identifier                                     |
| `language`     | string                   | Main language, for example `ru`                                |
| `type`         | string                   | Article type from the journal profile                          |
| `title`        | localized text           | Title                                                          |
| `abstract`     | localized text           | Abstract                                                       |
| `keywords`     | localized list           | Keywords: `{ ru: [...], en: [...] }` or one list               |
| `plainSummary` | localized text           | Summary for non-specialists                                    |
| `contributors` | list                     | Authors and other contributors, see below                      |
| `artifacts`    | list                     | Code and data, see below                                       |
| `declarations` | node                     | `ai` (`used`, `statement`, `tools`), `conflicts`, `funding`, `dataAvailability`, `codeAvailability`, `contributions`, `ethics` |
| `bibliography` | string                   | Bibliography file, relative to the package directory           |
| `rinc`         | node                     | Russian Science Citation Index fields: `udc`, `edn`            |
| `previous`     | node                     | Previous version: `hash`, `reason`                             |
| `date`         | string                   | Date of the version, `YYYY-MM-DD`; printed in the PDF title block |
| `doi`          | string                   | DOI assigned by the journal; absent until publication          |

A localized text is a string (`title: "Title"`) or one value per language (`title: { ru: "…", en: "…" }`).
`Localized.get("en")` returns the value for a language or the value given without a language.

Contributor:

| Key             | Type           | Meaning                                              |
|-----------------|----------------|------------------------------------------------------|
| `name`          | localized text, required | Name as printed                            |
| `orcid`         | string         | ORCID identifier; optional                           |
| `email`         | string         | E-mail                                               |
| `corresponding` | boolean        | Corresponding author, default `false`                |
| `roles`         | list           | CRediT roles, for example `[software, writing-original-draft]` |
| `affiliations`  | list           | Organisations: `name` (localized text), `ror`        |
| `spin`          | string         | SPIN code of the Russian Science Citation Index      |

Artifact:

| Key           | Type   | Meaning                                                     |
|---------------|--------|-------------------------------------------------------------|
| `kind`        | string | `code`, `data` or `other`                                   |
| `ref`         | string | Immutable reference: a URL with a commit hash or a DOI      |
| `license`     | string | SPDX identifier                                             |
| `description` | string | What the artifact contains                                  |

A full example:

```yaml
id: snark-2026-0001
version: 1
license: CC-BY-4.0
profile: snark-journal-se
language: ru
type: research-article

title: { ru: "Заголовок", en: "Title" }
abstract: { ru: "Аннотация", en: "Abstract" }
keywords: { ru: ["дерево контента"], en: ["content tree"] }

contributors:
  - name: { ru: "Иванов И. И.", en: "Ivanov I. I." }
    orcid: "0000-0000-0000-0000"
    email: author@example.org
    corresponding: true
    roles: [conceptualization, software]
    affiliations:
      - name: { ru: "Центр", en: "Centre" }
        ror: "https://ror.org/000000000"

artifacts:
  - kind: code
    ref: "https://example.org/repo/tree/0123abc"
    license: Apache-2.0
  - kind: data
    ref: "doi:10.5281/zenodo.0000000"

declarations:
  ai: { used: false }
  funding: "Grant 00-00-00000"

bibliography: references.bib

route: article
fragments:
  - { type: data, name: summary }
```

Which fields a journal requires is defined by its profile, not by this module. The `agent/` directory and the
`agentAvailability` key are reserved; they are part of the version hash and are not processed.

## Reading a package

```kotlin
val pkg = snarkHtml.readPackage(packageDirectory)
pkg.descriptor      // publication fields
pkg.document        // the same manifest as a document descriptor
pkg.content         // parsed data tree of the directory
pkg.versionHash     // "sha256:…"
pkg.files           // files of the version
```

The top-level directories `build`, `.snark` and `.git` are not read into the content, as they are not files of
the version.

`readPackage` fails with `PackageReadException` if the directory has no `document` manifest or the manifest has
no `id`.

## Journal profile

A journal profile is a directory with a `profile.yaml`: required fields, numbering rules, citation style, theme and
check settings of one journal. It is always passed as a parameter; there is no current profile.

```yaml
# profile.yaml
id: my-journal          # required
version: 1              # required
required: [title.en, license]
numbering:
  counters:
    figure: { prefix: { ru: "Рисунок", en: "Figure" } }
    equation: { format: "({n})" }
checks:
  "cite.doi.exists": { severity: warning }
```

```kotlin
val profile = JournalProfile.read(profileDirectory)   // or JournalProfile.DEFAULT
profile.requiredPaths                 // title.en, license
profile.counter("figure").prefix      // localized prefix
profile.checkConfig("cite.doi.exists")
profile.resource("theme/article.css") // a file of the profile or null

pkg.effectiveMeta(profile)                                // package over profile over SNARK defaults
pkg.effectiveMeta(profile, "text.body".parseAsName())     // item, then its branches, then the layers above
```

An example is in `examples/profiles/snark-journal-se`: `profile.yaml`, the citation style in `csl/`, stylesheets in
`theme/` and the package a new article starts from in `template/`.

A package names its profile in the manifest (`profile: my-journal`). The profile is looked for in this order:

1. a directory passed explicitly — this is how a package is built with an older version of a profile;
2. `profiles/my-journal` in the package directory or in the nearest directory above it;
3. `~/.snark/profiles/my-journal`;
4. the default profile, with the warning `profile.notFound`.

```kotlin
val lookup = pkg.findProfile()             // or pkg.findProfile(explicit = oldProfileDirectory)
lookup.profile                             // the profile found or JournalProfile.DEFAULT
lookup.warning                             // a Diagnostic if the default profile stands in, otherwise null
```

Render a package with a profile by passing `pkg.renderOptions(profile)` to `renderDocument`: the `caption` function
of a document then follows the counter rules of the profile and the `language` of the package, so another profile changes the
captions without a change in the package. The options also give passes the package directory (`packageRoot`)
and the profile directory (`profileRoot`), where they find and keep their files.

In a site, `allPackageDocuments` registers every document directory like `allDocuments` and applies the journal
profile of each: the stylesheets of the profile (`theme.stylesheets`) are served at `<route>/theme/…` and linked
before the stylesheets of the package. The site tells where its profiles are:

```kotlin
HtmlSite {
    allPackageDocuments(dataDirectory = dataDirectory) { id -> JournalProfile.find(id, dataDirectory).profile }
}
```

With `dataDirectory` each package gets its directory as `packageRoot`, where passes keep generated files such as
diagrams. `packageDocument(dataName, manifest, profile, root = packageDirectory)` does the same for one package.

A value is taken from the first layer that has it: data item (front matter), branch (`@meta.yaml`), package
manifest, profile, SNARK defaults. `JournalProfile.read` fails with `ProfileReadException` naming the file and the
field if `profile.yaml` is missing or has no `id` or integer `version`.

### Kinds of nodes

The `kinds` section gives each node of the research object (see `snark-agents`) a kind by rank: `observation` 3,
`processed` 2, `claim` 1, `surface` 0. The SNARK defaults are:

```yaml
kinds:
  default: surface
  byType: { artifact: observation, statement: claim, figure: surface }
  byArtifactKind: { code: processed }    # an artifact by its `kind` in the manifest
  derivedFromData: processed             # a node derived from an observation
```

A fragment sets its own kind in its metadata (`kind: claim`); it wins over the rules. Otherwise an artifact takes
`byArtifactKind`, then `byType` applies, a node with a `derived-from` link to an observation takes `derivedFromData`,
and the rest takes `default`.

### Editorial processes

The `process` section describes the editorial processes of the journal by name
([process.schema.json](../docs/schemas/process.schema.json)): states, transitions (`from`, `to`, `by` a role or
`system`, an `effect`, a `when` condition), roles (operations they `may` call, who may `fill` them — `human`,
`agent`, `team` — and a `min` of a kind) and deadlines as ISO-8601 durations. A role with `min: { human: 1 }` keeps
a person in it whatever agents take part. In R0 processes are described and validated; they are run from R2.

```kotlin
ProcessDefinition.validate(profile)  // process.invalid diagnostics: unknown states and roles, bad durations, …
```

## Version hash

A package version is identified by the hash of its files:

```kotlin
val files = listPackageFiles(packageDirectory)   // path, SHA-256 and size, sorted by path
val hash = versionHash(files)                    // "sha256:…"
val list = canonicalFileList(files)              // lines "<sha256>  <path>", checkable with sha256sum -c
```

The directories `.git`, `.snark` and `build` are left out, as well as files matched by `.snarkignore`: one pattern
per line, `*` within a name, `**` across directories, a trailing `/` for a directory, a leading `/` or a `/` inside
to match from the package root. Line endings are not normalized.

The API is in the `space.kscience.snark.pkg` package.
