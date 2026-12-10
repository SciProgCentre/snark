# Changelog

## Unreleased

### Added

- `snark build` and `snark preview`: the HTML article page starts with a title block from the manifest (authors with
  numbered affiliations, abstract and keywords in the package language), with the classes of the print HTML.
- `examples/profiles/mdpi-technologies`: screen and print stylesheets (`theme/`), self-contained, with system fonts
  only; the paper package `examples/packages/snark-model` is the example article of the SNARK landing.
- Documentation of the journal branch: `docs/journal.md` (what the branch adds, where to start for each role, map
  of the repository) and `docs/developing.md` (developer manual). The author manual (`docs/authoring.md`, Russian
  copy) gained a workflow overview and sections on revising an article (`impact`, `basis`, `compare`), retargeting
  to another journal and the Word manuscript for MDPI.
- `snark-documents`: `renderDocument()` renders a document without registering a page and returns a
  `ResolvedDocument`: body HTML, `LabelIndex`, references, files of the document directory and diagnostics.
  `document()` is built on it.
- `snark-package`: new module. `PackageDescriptor` reads the publication fields of `document.yaml` (identifier,
  version, license, localized title and abstract, contributors, artifacts, declarations) next to the document
  descriptor; documents without the new fields are still read. `listPackageFiles`, `canonicalFileList` and
  `versionHash` compute the version hash of a package directory in the `sha256sum` format, honouring `.snarkignore`.
  `SnarkHtml.readPackage(directory)` returns a `ResearchPackage`: both descriptors, the parsed content, the files
  and the version hash.
- `snark-package`: `JournalProfile` with the built-in `JournalProfile.DEFAULT`, read from `defaults.yaml` in the
  module resources: a counter shows the number alone; a profile sets only its prefix and format. `JournalProfile.read(directory)` reads
  `profile.yaml` over these defaults; `ResearchPackage.effectiveMeta(profile)` resolves a value through the layers
  item, branch, package, profile, defaults.
- `snark-package`: `JournalProfile.find` and `ResearchPackage.findProfile` look a profile up by the identifier in
  the manifest: an explicit directory, `profiles/<id>` next to the package or above it, `~/.snark/profiles/<id>`,
  then the default profile with the warning `profile.notFound`.
- `snark-agents`: new module with the operation catalog. `Operation` (identifier, effect, required right,
  serializers), `Actor`, `OperationContext` and `OperationRunner`, which checks the right of the actor, runs the
  operation and writes an `Event` to the `EventLog`. The `SnarkAgents` plugin gathers operations provided by
  context plugins.
- `snark-agents`: `ResearchObject` shows a package as nodes (fragments, sections, figures, tables, equations,
  listings, statements, references, artifacts, declarations) with addresses
  `snark://<journal>/<package-id>@<versionHash>#<key>` and the links `part-of`, `refers-to` and `cites`.
- `snark-agents`: read operations `package.info`, `object.list`, `object.get`, `object.references`,
  `bibliography.get` and `profile.requirements`; `OperationRunner.mcpServer` generates MCP tools from the catalog
  with JSON schemas derived from the serializers (`SerialDescriptor.jsonSchema()`).
- `snark-cite`: new module. `readBibliography(file)` reads BibTeX and CSL-JSON files into `CslItem` (CSL-JSON
  items by citation key), with the language of a source and with the file and line in parse errors
  (new dependency `de.undercouch:citeproc-java`).
- `snark-cite`: `CiteEngine` and `CiteprocEngine` format citation clusters and the reference list by a CSL style
  with the locale file next to the style; a numeric style numbers sources by the first mention; Cyrillic given
  names are shortened to initials. The example profile has a small Russian CSL locale, `csl/locales-ru-RU.xml`.
- `snark-documents`: `TemplateFunctionProvider` lets context plugins add functions to document templates.
  `snark-cite`: the `SnarkCite` plugin adds `${cite(...)}`, `${citeAt(key, locator)}` and `${bibliography()}`.
- `snark-cite`: `CitePass` fills citations and builds the reference list of a rendered document (entry ids
  `ref-<key>`, DOI links, links back to citations) with the diagnostics `cite.key.unknown`, `cite.source.parse`,
  `cite.style`, `cite.mixed`, `cite.bibliography.missing` and `cite.unused`. `snark-documents`:
  `ResolvedDocument.bibliography` holds the entries with their CSL-JSON items; `ownerOf` also accepts the element
  that carries the label key; a template function gets the name of the calling fragment.
- `snark-math`: new module. `MathRenderer` is the interface of an engine that renders TeX formulas
  (`MathSource`) to MathML (`MathResult`) in batches; `MathCache` keeps rendered formulas in `.snark/cache/math`
  of a package, keyed by the renderer identifier, the display mode and the TeX source.
- `snark-math`: `PandocMathRenderer` renders a batch of formulas with one Pandoc call (a Markdown document
  written by kotmark) and reports a formula that TeX can't read with the reason and the position.
- `snark-math`: `MathPass` replaces the formulas of a rendered document with MathML in one batch, keeps the TeX
  in an annotation, numbers labelled equations in the format of the profile and reports `math.render`.
- `snark-math`: `DiagramRenderer` and `MmdcDiagramRenderer` draw Mermaid diagrams as SVG with mermaid-cli (`mmdc`
  found on the `PATH`, theme from a Mermaid configuration file, optional Puppeteer launch options for an installed
  browser); `normalizeSvg` renumbers the ids of an SVG, so
  the same diagram gives the same file. The example profile has the diagram theme in `theme/mermaid.json`.
- `snark-math`: `DiagramPass` replaces Mermaid blocks (`pre > code.language-mermaid` and raw `pre.mermaid`) with
  `figure.snark-diagram`: the image `figures/generated/<key>.svg` and the source in `details.snark-diagram-source`.
  A committed file is used as it is; a missing one is drawn and written into the package (`packageRoot` in the
  document metadata) or reported as `diagram.missing`. Unused files are reported as `diagram.orphan`.
- `snark-math`: the `SnarkMath` plugin adds `MathPass` (Pandoc) and `DiagramPass` (mmdc, theme `theme.mermaid` of
  the profile) to every document of the context. Both passes can take the cache and the renderers per document.
- `snark-package`: `ResearchPackage.renderOptions` puts the package directory into `packageRoot`.
- `snark-package`: `allPackageDocuments(dataDirectory = …)` and `packageDocument(root = …)` give each package its
  directory; `JournalProfile.renderMeta` takes it as `packageRoot`.
- `snark-documents`: a document page resolves `src` links to files of the document written by passes
  (`figures/generated/a.svg`) to the route of the document. Files in hidden directories (`.snark/`) are not
  document files and are not served.
- `snark-check`: new module. `PackageCheck` (id, group, network), `CheckContext` (package, journal profile,
  rendered document, offline flag, `CheckHttp`), `runChecks` and `CheckReport` with `toJson()`: results sorted by
  group, code and location, severities from `checks.<id>.severity` of the profile (`off` skips a check), network
  checks `NOT_RUN` offline. The JSON format is described by `docs/report.schema.json`.
- `snark-check`: manifest checks `manifest.required`, `manifest.format` (SPDX License List 3.29.0 bundled, ORCID
  check digit, ROR, e-mail, language tags), `manifest.authors.alias` and `manifest.abstract.length`.
- `snark-check`: structure checks without the network: `structure.labels` and `structure.math` (diagnostics of
  rendering), `structure.unreferenced`, `structure.images` (file, `alt`, optional minimum size) and
  `structure.links.internal`.
- `snark-check`: `artifacts.immutable`, `artifacts.license`, `declarations.present` and `declarations.ai` (an AI
  declaration with `used: true` needs a `statement` and `tools`); the report gives the reproducibility level `U0`,
  `U1` or `none`, never claimed for a check that did not run.
- `snark-check`: reference checks without the network: `cite.keys`, `cite.fields`, `cite.doi.format`,
  `cite.selfcitation` (authors matched by ORCID, otherwise by surname and initial) and `cite.nodoi`.
- `snark-check`: network checks `cite.doi.exists`, `cite.metadata.match`, `cite.retracted` (Crossref
  `updated-by`), `structure.links.external` and `artifacts.reachable`; `KtorCheckHttp` (Ktor CIO, at most 5
  requests at once, `429` retried) and `CachedCheckHttp` (`.snark/cache/http`, answers keep their date); the
  report gives `dataDate`, the date of the oldest response used.
- `snark-check`: `CheckReport.toHtml()` — the report as one self-contained HTML page (summary, level, results by
  group with places and hints; inline styles with a dark variant, no other resources).
- `snark-pdf`: new module. `PdfRequest`, `PdfVariant`, the `PdfExporter` interface and `writePrintHtml`: a
  self-contained print HTML with a title block from the manifest (titles, authors with affiliations, abstracts,
  keywords, license, DOI, date) and the profile's style sheets inside; nothing is loaded from the network.
  Manifests may give `date` and `doi`.
- `examples/profiles/snark-journal-se`: `theme/print.css` for the PDF: A4, running head and `page / pages`, no
  running head on the title page, system fonts with Cyrillic, no breaks inside figures, tables, listings and
  formulas, equation numbers beside formulas, scaled images, the static view of interactive figures, addresses of
  external links, styles of the title block.
- `examples/document`: a PDF agreement test (Pandoc and a Chromium browser, tag `external`): captions, equation
  numbers and bookmarks of the printed article match its labels and headings, internal links resolve, and two
  builds are equal after normalizing Chromium's structure ids.
- `snark-pdf`: `writePdfMetadata` (Apache PDFBox 3.0.5) writes title, authors, abstract, keywords, language and
  XMP from the manifest, the manifest `date` instead of the build time, and a document id from the version hash;
  `ChromiumPdfExporter` applies it after printing.
- `snark-jats`: new module. `writeJats` writes the article as JATS 1.4 XML (Journal Publishing): the front matter
  from the journal profile (journal id, titles, ISSN, publisher) and the manifest (ids, DOI, title, contributors
  with ORCID, CRediT roles and affiliations with ROR, date, license, abstract, plain-language summary, keywords);
  deterministic output. `snark-package`: `localizedText()` is public.
- `snark-jats`: `validateJats` validates against the bundled JATS 1.4 Journal Publishing schema with MathML 3
  (diagnostic `jats.schema`, no network); `writeJats` validates its output unless `JatsOptions(validate = false)`.
- `examples/profiles/snark-journal-se`: a placeholder ISSN, required by JATS, until the journal is registered.
- `snark-jats`: the body: nested sections with the label keys as ids and the numbers as labels, paragraphs,
  inline formatting, external links, lists and quotes; an element without a rule is the warning `jats.unmapped`
  and its text is kept.
- `snark-jats`: labelled objects: figures (`fig` with `graphic`, the static view of an interactive figure), tables
  (`table-wrap`), listings (`boxed-text` with `code`), statements for numbered paragraphs, and `xref` for SNARK
  references and citations; a reference without a target is text with the warning `jats.xref.unresolved`.
- `snark-jats`: formulas: `inline-formula` and `disp-formula` (with `id` and `label` for an equation label) with
  the MathML of `snark-math` in the `mml` namespace and its TeX annotation; a formula without MathML is `tex-math`.
- `snark-jats`: the back matter: `ref-list` from the reference list with `mixed-citation` and `element-citation`
  from CSL data (or `mixed-citation` only for a list by hand), the funding statement, the conflict of interest, data
  and code availability with the artifacts of the package, and the AI declaration.
- `snark-jats`: bilingual metadata: translated titles (`trans-title-group`), abstracts and plain-language summaries
  (`trans-abstract`), a `kwd-group` per language and `name-alternatives` for contributor names.
- `examples/document`: JATS conformance test of the article (`external`, needs Pandoc): valid by the schema, no
  `jats.unmapped`, every `xref` resolves, object ids and labels equal the label index, citation texts equal the
  HTML, byte-equal builds. `snark-jats`: a display formula of a statement stands in a `p`.
- `snark-cli`: new module, the `snark` command (Clikt 5.0.3): `--version`, `--help`, `--verbose`, `--quiet`,
  exit codes 0–3; `snarkContext()` with the HTML, citation, math and check plugins, Pandoc in
  `SNARK_HOME/tools/pandoc`; `./gradlew :snark-cli:installDist` gives `snark` and `snark.bat`.
- `snark-agents`: `SnarkCommands.build` and the operation `package.build` (MCP tool `build`, right `package.build`)
  build a package into `build/snark/`: the static article `html/index.html` with the files of the package and the
  stylesheets of the profile, `MANIFEST.sha256` (the canonical file list of the version) and `build-manifest.json`
  (package, profile, tool versions, outputs with SHA-256, diagnostic counts; no build time). `snark-math`:
  `SnarkMath.usedTools` names the versions of the tools the passes used.
- `snark-agents`: the build also writes `article.pdf` (`BuildOptions.pdf`, Chromium by default) and `article.xml`
  (JATS, graphics linked to `html/`); formats are independent, a failed one gives `build.failed` and loses its old
  output. `package.build` takes `strict` and builds into `OperationContext.buildDirectory`.
- `snark-cli`: `snark build [DIR] --format html,pdf,jats --out --profile --strict/--no-strict` over the operation
  `package.build`: diagnostics with place and hint, a summary, exit code 1 on errors and 3 without a PDF browser.
- `snark-cli`: `snark check [DIR] --profile --offline --report --format json,html` over the operation
  `package.check`: writes `check-report.json` and `check-report.html`, prints errors and warnings with place and
  hint and a summary, exit code 1 on errors. `snark-check`: `CheckReportData.toReport()`, the inverse of `toData()`.
- `snark-cli`: `snark init [DIR] --profile <id|path> --id --lang --force` creates a package from the profile
  template (`SnarkCommands.init` in `snark-agents`): sets `id`, `profile` and `language`, keeps the comments of
  `document.yaml`, adds `.gitignore`, `.gitattributes` and `.snarkignore`, and prints the next steps.
- `snark-cli`: `snark mcp [DIR] --http <port> --profile` serves the package to AI agents over stdio or streamable
  HTTP (`127.0.0.1` only); the tools are the operations of the catalog. `snark-agents`: `packageServer` (the
  package is read again when its files change), `serveStdio`, `Application.packageMcp`; `snarkContext()` and
  `snarkHome()` moved here from `snark-cli`. `snark-gradle-plugin`: task `snarkPackageMcp` with the extension
  properties `packageDirectory`, `profileDirectory` and `packageMcpPort`.
- `snark-cli`: `--json` for `init`, `check` and `build`: one JSON document on stdout, messages on stderr. The
  schemas are generated from the serializers into `docs/schemas/` (`snark-init`, `snark-check`, `snark-build`);
  a test fails when a document class changes without its schema. `snark-agents`: `BuildResult` has
  `schemaVersion`; `BUILD_SCHEMA_VERSION`.
- `snark-agents`: `AgentManifest` reads and validates agent manifests `snark.agent/v0` (`docs/schemas/agent.schema.json`):
  required fields, kinds, roles, rights, network, connection, model, outputs, team members and workflow; rights not
  granted yet are reported as reserved. `snark-cli`: `snark agent validate <file>`. Examples in `examples/agents/`:
  `reference-checker`, `reproducibility-reviewer` and the team `review-board`.
- `snark-agents`: event log v0 (`docs/schemas/event.schema.json`): `Event` has `eventVersion` and the fields of
  `claim` and `output` events; `FileEventLog` appends JSON Lines with a lock, so commands and the package server
  share `.snark/events.jsonl`; the operation `event.append` (MCP tool `event_append`, effect PROPOSE, right
  `package.read`) records claims about existing nodes and outputs. `snark-cli`: `check`, `build` and `mcp` write
  the log, `--events <file>` moves it. `snark-package`: the `process` section of a profile
  (`docs/schemas/process.schema.json`) and `ProcessDefinition.validate`; the example profile has the review process.
- `snark-agents`: `TraceMetrics` computes provenance coverage, evidence closure, time to result and human actions of
  a trace. `snark-cli`: `snark agent trace-report <file> [--json]` (`docs/schemas/snark-trace-report.schema.json`).
- `benchmarks/`: the broken packages of the check tests moved to `benchmarks/packages/` with their profile in
  `benchmarks/profile/`; each has a truth file `defects.yaml` instead of `expected.txt`. Two new packages: a source
  whose DOI leads to another work (`11-fabricated-source`, found with the network) and a paragraph addressed to AI
  agents (`12-injection`). `snark-check`: `BenchmarkDefect` reads the truth files.
- `snark-agents`: manuscript text in tool results is `ManuscriptText` (`{ content, untrusted: true }`): the title of
  `package_info`, the content of `get_object`, the entries of `get_bibliography`; an address of another package
  is refused. The package server has the resources `snark://package/manifest`, `snark://package/fragment/<name>`,
  `snark://package/labels`, `snark://report/check` (manuscript resources with `_meta.untrusted`) and the prompts
  `prepare-for-submission` and `fix-diagnostic`; `snark mcp` and `snarkPackageMcp` serve them.
- `docs/agents.md`: the agent guide: connecting an MCP client to `snark mcp <dir>`, the tools, resources and
  prompts, the scenario "fix a diagnostic", agent manifests and the event log with trace metrics.
- `snark-cli`: `snark preview [DIR] --port --profile --events` serves the article locally with a diagnostics panel
  and reloads the page (Server-Sent Events) when a file of the package is saved. `snark-agents`: `packagePreview`,
  `PackageWatcher` (recursive, skips `build/`, `.snark/`, `.git/`); the page builder of `build` is shared.
- `snark-html`: `parseDirectory(path, skip = …)` does not read the named top-level directories.
- `snark-gradle-plugin`: tasks `snarkCheck` and `snarkBuild` over the operations `package.check` and
  `package.build`, registered in every project; extension properties `checkOffline`, `reportDirectory`,
  `buildFormats`, `buildStrict`, `buildDirectory`, `failOnErrors`. `snark-agents`: `SnarkCommands.open` (a person's
  operation context on a package) and `OperationRunner.call` (a typed call through the JSON form), shared by the
  CLI and the plugin.
- Example profile `snark-journal-se`: the package template has a CI workflow `.github/workflows/snark.yml` that
  builds `snark` from the SNARK repository, runs `snark check --offline` and `snark build` and keeps `build/snark/`
  as an artifact; `.github/` is left out of the package version (also in the default `.snarkignore` of `init`).
- `docs/getting-started.md` (Russian): how to install `snark` and work with the platform as an author, an editor
  (journal profiles), an agent developer, with Gradle and CI, the journal site, and as a developer of the platform;
  frequent problems and their fixes.
- `scripts/g0.sh`: the run of gate G0 on three articles (build in all formats, agreement of numbers, HTML without
  JS and network, JATS validity, byte-equal rebuilds, check reports and exit codes, topologies, an MCP session); the
  result is in `docs/specs/notes/g0.md`. New example packages `examples/packages/cache-note` (ru) and
  `examples/packages/trace-review` (en).
- `docs/authoring.md` and `docs/authoring.ru.md`: the author guide in English and Russian: installation, `init`,
  `preview`, `check`, `build`, the package, sections, labels and references, figures, formulas, diagrams,
  citations, and the typical problems of the check report.
- `snark-jats`: the module README has the mapping tables of the front matter, body and back matter and the list of
  `jats.*` diagnostics.
- `snark-pdf`: `ChromiumPdfExporter` prints the reader PDF with Chromium headless (Chrome, Chromium or Edge from
  `SNARK_CHROMIUM`, the `PATH` or the usual places); a missing browser is the diagnostic `pdf.engine.missing`.
- `snark-agents`: operations `package.check` (MCP tool `check`, right `package.check`) and `diagnostic.explain`
  (`explain_diagnostic`) over `SnarkCommands.check`, which renders the package in strict mode and runs the check
  catalog; long operations report progress, sent to MCP clients as progress notifications. `SnarkAgents` loads
  `SnarkCheck`.
- `snark-check`: `CheckReportData` is the JSON form of a report (`toData()`, used by `toJson()` and as the
  output of `package.check`); `DiagnosticCatalog` explains every code a report can hold; `runChecks` takes an
  `onCheck` progress callback.
- `snark-check`: the `SnarkCheck` plugin provides the 23 built-in checks (`builtInChecks`) as `snark.check`
  content; `Context.packageChecks()` gathers them with the checks of other plugins.
- `snark-documents`: `DocumentDescriptor.title` also reads a localized title (`title: { ru: "…", en: "…" }`) and
  gives the value for the `language` of the document.
- `examples/document`: the article manifest has the title in Russian and English, an abstract, keywords and a
  conflict of interest declaration, as its journal profile requires.
- `examples/document`: formulas and diagrams are drawn at build time by `SnarkMath`; KaTeX and Mermaid are no longer
  loaded from a CDN. The article diagrams are committed in `figures/generated/`; the profile theme writes diagram
  labels as SVG text (`htmlLabels: false`). The golden test needs Pandoc and is tagged `external`.
- `snark-cite`: the `SnarkCite` plugin adds `CitePass` to every document of the context; the pass is configured by
  the document metadata (`bibliography` of the manifest, `citation.style` and `citation.locale` of the journal
  profile). `snark-package` puts the profile directory into the render metadata (`profileRoot`,
  `JournalProfile.renderMeta`). The article example keeps its 74 sources in `references.bib` and cites them with
  `${cite()}`; its reference list is formatted by the style of the profile.
- Example journal profile `examples/profiles/snark-journal-se`: manifest, theme, a small numeric CSL style and a
  package template.
- `snark-documents`: `${caption("figure", "key")}` is a label shown by the rule of its counter (`Figure 3`, `(3)`):
  `numbering.counters.<counter>` over `numbering.default` in the document metadata, with the prefix in the document
  `language`. `${label()}` and `${ref()}` still show the bare number. `RenderOptions.meta` puts metadata layers
  under the document metadata for captions (templates do not see them as `documentMeta`);
  `ResearchPackage.renderOptions(profile)` in `snark-package` fills it with the effective metadata, so a journal
  profile sets the captions of a package. `document()` accepts `RenderOptions`; `documentManifests()` lists the
  document directories of a site.
- `snark-package`: `allPackageDocuments` and `packageDocument` register documents of a site with their journal
  profiles: the stylesheets of the profile are served and linked, captions follow its counter rules. The article
  example names the profile `snark-journal-se` and takes its stylesheet from it.
- `snark-documents`: `ExportPageContext` resolves links for a document exported to a single directory (files of
  the document relative to the document file, other pages through `site.baseUrl`), and
  `ExportPageContext.renderDocument(data, …)` renders a document without a site.
- `snark-documents`: `RenderOptions.strict` makes a reference to an unknown label an error; a label key that is not
  a logical name (`[a-z][a-z0-9-]*`) gives the warning `label.format`; `ResolvedDocument.errors` and
  `requireNoErrors()` let a build stop on errors.
- `snark-documents`: `ResolvedDocument.ownerOf(label)` finds the element a label numbers (figure, table, listing,
  display formula, heading, bibliography item or paragraph); `ResolvedDocument.body` is the body parsed with jsoup
  (new dependency `org.jsoup:jsoup`).
- `snark-documents`: `DocumentPass` transforms a `ResolvedDocument` after numbering. Passes come from
  `RenderOptions.passes` and from context plugins (content type `snark.documentPass`) and run in `order`.
- `snark-pandoc`: `Pandoc.isAvailable()` tells whether Pandoc can be run without downloading it.
- `snark-documents`: named labels `${label("counter", "key")}` and `${section(level, "key")}`, and cross-references
  `${ref("key")}` that also resolve forward references (filled in after the document is rendered).
- `snark-documents`: `stylesheets` and `scripts` descriptor fields, and
  `${documentRef("path")}`, `${resolveRef("path")}`, `${resolvePageRef("name")}`, `${homeRef}` in document templates.
- `snark-html`: `postprocess` takes a separate `linkProcessor` for `snark:` links in `href` and `src`.
- `examples/document`: a scientific article (`data/article`, Sections 4–5 of the SNARK paper) written in Markdown with
  LaTeX formulas, one file per subsection, generated numbering, a research-blog design and interactive figures.
- `snark-ktor` tests: a topology test site (`route {}` blocks, nested sub-sites, locators in every position) and
  `TopologyConformanceTest`, which compares the static site with the Ktor server page by page and follows every
  link in both; reports in `build/topology/`.
- `snark-html`, `snark-agents`: every page of a static site, of a Ktor server and the page of a package build has
  `<meta name="snark:page" content="<full page name>">` in `head` (`HtmlPage.PAGE_META_NAME`); the page of a package
  build is the root page, with an empty name.
- `snark-check`: check `names.collision` (ERROR): two files of the package got the same data name (`intro.md` and
  `intro.html`, `x.md` and `x/index.md`), so only one of them is read. `ReWrapAction` takes an `onCollision`
  callback, `parseDirectory` and `parseDataTree` pass `NameCollision`s to theirs, and `ResearchPackage.nameCollisions`
  lists those of a package.
- `snark-agents`: the research object has a `document` node (key `document`) that `transcludes` the fragments of the
  manifest in their order; `referencesTo` counts only `refers-to` and `cites` links.
- `snark-agents`: `derived-from` links of the research object. A diagram drawn into `figures/generated/` is a node
  `diagram/<file name>` derived from the fragment with its source; a fragment (`derivedFrom` in its front matter) and
  a figure (`data-derived-from`) name their sources themselves. A link to an unknown node is left out and reported as
  `graph.target.unknown` in `ResearchObject.diagnostics`. `DiagramPass.diagramFile` gives the file of a diagram block.
- `snark-agents`: layers of metadata in the research object: nodes `layer/descriptor` and `layer/profile` with
  `hash` (SHA-256 of their metadata), and `layered-by` links of the document to them, the stronger layer first.
- `snark-agents`, `snark-cli`: operations of the derivation graph: `object.graph` (`snark graph [--dot]`, MCP
  `get_graph`), `object.impact` (`snark impact <key>...`, `find_impact`) and `object.basis` (`snark basis <key>
  [--evidence-only]`, `find_basis`); closures come with the path to each node. Schemas
  `docs/schemas/object-graph.schema.json` and `object-closure.schema.json`.
- `snark-agents`: the check `graph.cycle` (ERROR, group `structure`): a node derived from itself over `derived-from`,
  `transcludes` and `layered-by` links, with the path of the cycle. `snark-agents` adds it to the check catalog.
- `snark-agents`, `snark-cli`: `snark graph --stats` (`object.graph` with `stats`, MCP `get_graph`): nodes and links
  by type and the sizes N (leaves of the data tree), d (depth of the tree of names), L (longest derivation path)
  and the number of cycles.
- `snark-package`, `snark-agents`: kinds of nodes. The `kinds` section of a journal profile (SNARK defaults:
  `default: surface`, artifacts `observation`, code artifacts `processed`, statements `claim`, `derivedFromData:
  processed`) and `kind` in the front matter of a fragment give each node of the research object its `kind`; a node
  without one is reported as `kind.missing` (INFO).
- `snark-agents`: the check `kind.against-evidence` (WARNING, group `structure`; a profile may raise it): a node
  rests on a node of a lower kind over a `derived-from` or `transcludes` link, such as a processed figure made from a
  claim.
- `snark-agents`, `snark-cli`: the operation `version.compare` (`snark compare <old> [NEW]`, MCP `compare_versions`): Δ by
  source hashes of nodes with their kinds, the class of the edit, ↑Δ, `kind.against-evidence` problems before and
  after, and the nodes whose rendered HTML changed. `<old>` is a directory or a git reference. Schema
  `docs/schemas/version-compare.schema.json`. A `tool_call` event has the new optional field `related` (the old
  version).
- `snark-documents`: `renderDocument` marks the output of each data fragment with the comments
  `<!--snark-fragment:name-->` and `<!--/snark-fragment:name-->`; `ResolvedDocument.fragmentHtml(name)`.
- `snark-agents`, `snark-cli`: `snark compare --format md` (`VersionComparison.toMarkdown`): the report for the author in
  the language of the package: the class with what it guarantees, the changed nodes and ↑Δ with paths.
- `snark-agents`: reference edits for `version.compare` in `src/jvmTest/resources/revisions`: a base package and the
  patches `surface`, `claim`, `processed`, `observation` and `against-evidence`, checked by one parameterized test.
- `snark-check`: check `manifest.keywords.count` (WARNING): the keywords in each language number from `min` to `max`
  of the profile.
- `examples/profiles/mdpi-technologies`: journal profile of MDPI Technologies (English, required declarations,
  abstract of at most 200 words, 3 to 10 keywords as errors). The MDPI citation style is kept outside the repository,
  see `csl/MDPI.md`; until then the profile uses `snark-numeric.csl` with a small English locale.
- `examples/packages/snark-model`: the paper "Typed Content Trees, Derivation Graphs and Late Link Binding" for MDPI
  Technologies as a package of the `mdpi-technologies` profile (sections, figures, 89 sources, numbered statements);
  `PaperPackageTest` checks that its numbers agree in HTML, JATS and PDF.
- `scripts/paper-retarget.mjs`: builds the paper package under `mdpi-technologies` and `snark-journal-se` (five times
  each, taking turns), checks it under each and writes `build/paper-eval/retarget.json` (changed source lines, profile
  lines, diagnostics that differ, build time, captions without a prefix).
- `snark-agents`: `build-manifest.json` has `cache.math.hits` and `cache.math.misses`, the formulas of the build found
  in the formula cache and rendered; `MathCache` takes an `onLookup` callback and `SnarkMath.mathCacheLookups` counts
  the lookups. The outputs of a build do not change; the manifest of a warm build differs only in these counts.
- `scripts/paper-recompute.mjs`: one edit of each revision class (two in the paper, two in the reference package of
  R1-13) and a formula edit in `cache-note`, builds with an empty and a warm formula cache and `snark compare`; writes `build/paper-eval/table6.csv` with
  the columns of Table 6 and the checks `outsideImpact`, `numberShifts` and `staleFormulas`.
- `scripts/paper-eval.sh`: the evaluation of section 7 of the paper in one run (topology tests, graph statistics,
  two builds of the paper, retargeting, recomputation); writes `build/paper-eval/result.md` with the tables for the paper
  and `result.json`, and exits with the number of conditions that failed. `paper-retarget.mjs` no longer deletes the
  outputs of the other scripts.
- `scripts/paper-docx.sh <template.docx>`: the paper package as a DOCX manuscript in the MDPI Word template, made with
  Pandoc from the built HTML; a Lua filter gives every paragraph its `MDPI_*` style, numbers sections within their
  parent and adds the front and back matter from `document.yaml`.
  The script then checks the DOCX against the HTML (MDPI styles, section numbers, counts of references, tables and
  figures) and lists the `[AUTHORS: …]` placeholders that remain.
- `examples/profiles/mdpi-technologies`: cites by the MDPI style (instead of `snark-numeric.csl`, now removed) of the CSL style repository (CC BY-SA 3.0), changed
  so that citeproc-java gives the format of MDPI's reference guide; the paper's web sources are `@online` entries.
- `snark-cite`: no `https://doi.org/…` link after an entry whose style prints the DOI itself.

### Changed

- `snark-html`, `snark-ktor`: a static site and a Ktor server write the same page metadata keys `page.name` (full name
  of the page) and `page.route` (name in its site), see `SiteContext.withPageNames`. They replace the static key `name`
  and the Ktor key `route`; Ktor keeps the topology-dependent `host` and `path`.
- `snark-documents`: `ownerOf` gives the figure, not the caption paragraph, for a label in a Markdown caption
  (`figcaption > p`); the agent operation `object.get` returns the whole figure with its caption.
- `examples/document`: the article manifest has package fields (`id`, `version`, `license`, `language`,
  `contributors`) and the article directory has a `.gitattributes` that keeps LF line endings; the
  page is unchanged.
- `snark-documents`: labels carry `data-snark-counter` and `data-snark-number` attributes, references carry
  `data-snark-counter`. For a section `data-snark-number` (and `Label.number`) is composite (`2.1`); the visible
  text is unchanged.
- `snark-documents`: `FtlDocumentProcessor` collects problems as `Diagnostic` values (`ref.unknown`,
  `label.duplicate`, `template.error`) with the fragment name instead of writing them to the log, and keeps a `Label`
  (key, counter, number, fragment) for every labelled item. `document()` logs the diagnostics after the render.
- `snark-documents`: a repeated label key keeps the number of the first definition (the last one won before).
- `snark-html`: a front matter block or a YAML/JSON file that can't be parsed fails with `DataParseException`, which
  names the data item and the file and keeps the parser message.
- `snark-documents`: binary files in subdirectories of a document are served under their relative path
  (`figures/plot.png` at `<route>/figures/plot.png`) instead of the file name only.
- `snark-html`: postprocessing escapes text before processing, so a text processor may return HTML. Text inside
  `<code>` is not processed.
- `snark-html`: `${...}` expressions in Markdown are kept as literal text, so math or emphasis syntax does not break them.

### Removed

- `snark-documents`: unused `RegexDocumentProcessor`.

### Fixed

- `snark-html`: `SnarkHtml.FILE_NAME_KEY` is `fileName`; it was `contentType`, so the file name was overwritten by
  the content type. Of several items with the same data name, the first by source name is kept, not an arbitrary one.
- `snark-html`: in a static site the `pageRoute` of a page in a `route {}` block includes the block route, as on a
  Ktor server, so `#anchor` links (`resolveSmartRef`) and `resolveRelativePageRef` in a `route {}` block lead to
  the right page.
- `snark-html`: a `route {}` block of a static sub-site keeps the path of the sub-site, so its pages link to
  `sub/blog/…` instead of `blog/…`.
- `snark-html`: the path of a static sub-site continues the path of its parent, so a sub-site of the second level
  (`sub/inner`) links to its own pages.
- `snark-html`: in a static site a link to the index page of a `route {}` block or a sub-site (`blog`) leads to
  `blog/index.html`, where the page is written, instead of `blog.html`. `staticSite` traverses the site twice: the
  first pass collects the page files.
- `snark-html`: `postprocess` resolves `snark:` links and `${…}` templates in every link attribute (`href` of `a`, `area`,
  `link`; `src`; `srcset`; `poster`; `action`; `data`), not only in `a@href` and `img@src`. An attribute set in the
  block of a tag with a `snark:` link no longer throws `IllegalStateException`.
- `snark-check`: `structure.images` and `structure.links.internal` compared with the files of the package as it
  was read, so the first check after a Mermaid diagram was added reported the SVG drawn during that check as "not
  a file of the package"; they now take the files as they are after rendering.
- `snark-agents`: `snarkContext()` gave the same named context on every call, and DataForge hands out a named
  context again after it is closed: a second task run in a Gradle daemon (or a run after `snarkPackageMcp`) failed
  with "Plugin dependency must not be called eagerly". Every call now gives a new context.
- `snark-package`: `readPackage` read the `build`, `.snark` and `.git` directories of a package into its content, so a
  build output became part of the next build; they are left out, as in the version hash.
- `snark-package`: `readPackage` parsed the formula cache in `.snark/` and kept it under a filtered view that was
  walked again on every access; on the example article (209 cache files) a render took about 7 s. These
  directories are no longer read: a render takes about 0.4 s and reading the package about 0.2 s.
- `snark-documents`: the README template had template expressions outside its `noparse` block, so the module README
  could not be generated.
- `snark-html`: a static site failed with `NoSuchFileException` on a binary without a source file in a directory
  that was not created yet (the `article` example could not be rendered as a static site).
- `snark-documents`: `markup` fragments of a document descriptor were parsed but not added to the page. They are
  rendered now; the markup type is taken from `contentType` in the fragment meta, Markdown by default.
- `snark-documents`: `allDocuments` registered documents from parallel coroutines, so a Ktor site could throw
  `ConcurrentModificationException` or miss a random document after start. Documents are now registered one by one
  in the calling thread, ordered by data name.
- `snark-pandoc`: the downloaded executable was resolved against the file system root (`/pandoc-<version>/…`)
  instead of the installation directory, an existing installation directory was mistaken for the executable, and
  the Unix executable bit was set incorrectly. Pandoc tests are tagged `external` and skipped when Pandoc is absent.
- `MarkdownReader` did not register its Markdown extensions, so math, tables and `snark:` links were not parsed.
- `MarkdownReader` used the link text as the link destination, so every Markdown link pointed to its own text.
- `MarkdownReader` did not rewrite `${resolveRef(...)}` in image destinations.
- `${section()}` and `${label()}` in Markdown text were rendered as escaped HTML.
- `examples/document`: KaTeX now renders Markdown math, which is emitted without `$` delimiters.

### Known issues

- Front matter values with `: ` must be quoted: an unquoted `title: a: b` is read as a nested node, not as text.
