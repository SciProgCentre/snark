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

The API is in the `space.kscience.snark.pkg` package.
