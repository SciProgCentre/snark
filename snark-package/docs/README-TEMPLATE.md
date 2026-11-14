<#-- LLM generated code: README template for snark-package -->
# Module ${name}

${description}

<#if published>
## Usage

${artifact}
</#if>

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

## Reading a package

```kotlin
val pkg = snarkHtml.readPackage(packageDirectory)
pkg.descriptor      // publication fields
pkg.document        // the same manifest as a document descriptor
pkg.content         // parsed data tree of the directory
pkg.versionHash     // "sha256:…"
pkg.files           // files of the version
```

`readPackage` fails with `PackageReadException` if the directory has no `document` manifest or the manifest has
no `id`.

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
