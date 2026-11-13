## General guidelines

* Don't edit README.md files, edit README-TEMPLATE.md in the docs directory for each module instead. Readme files are generated from templates.
* Mark all large fragments of generated code with a comment including "LLM generated code" and a short description of the generation task.
* Update unreleased sections in CHANGELOG.md files on all significant changes.

## Specific code guidelines

* When creating tests, ensure that a minimal number of tests is used to cover functionality and remove code duplication if possible to avoid increasing code size and build time.
* When adding new features or changing the public behavior of existing ones, update markdown docs in a relevant module `docs` directory.
* Keep documentation concise and simple. Introduce examples but keep implementation details to a minimum.

## Journal platform specifications

* The journal platform (release R0) is developed from the specifications in `docs/specs/` (written in Russian). Start with `docs/specs/README.md` and `docs/specs/KICKOFF.md`; the concept is in `docs/specs/01-concept.md`.
* Work on one task (`T<n>` of one specification) at a time and stay within its scope. Record findings outside the scope in `docs/specs/notes/progress.md` instead of fixing them.
* API signatures in the specifications are sketches. If a specification contradicts the code or the DataForge 0.12 API, stop and describe the contradiction instead of guessing.
* Code, KDoc, module docs, CHANGELOG entries and progress reports are written in English.
* Do not add dependencies that are not named in the specification of the task.
* Builds and tests must work offline. Tests that need an external tool or network are tagged `external` and skipped when it is unavailable.
* Output files must be deterministic: no build time, random identifiers or unordered collections in outputs.
* Never introduce global state for the current journal: the journal profile is always passed as a parameter.
* Operation first: starting with specification R0-11, a new capability is added as an operation of the operation catalog, and CLI commands and MCP tools are derived from it.
* After each task run `./gradlew check` and append a report to `docs/specs/notes/progress.md` using the template from `docs/specs/KICKOFF.md`.
