<!-- LLM generated code: converted from the manuscript SNARK_article_MDPI_EN_rev2.docx (R1-14 T2) -->

## ${section(1, "sec-snark-architecture")} SNARK Architecture

SNARK is an open-source Kotlin ${cite("jetbrains2026a")} framework that realises the content tree, lamination, journal profiles and late-bound delivery of the model (Table ${ref("tab-conformance")}); it is built on DataForge ${cite("nozik2018")}, a Kotlin library for scientific data processing. We describe the journal branch at commit f67d209 (version 0.3.0-dev-4), which passed the acceptance gate of its first release (Section ${ref("sec-evaluation")}); commit 3eb0311 of the dev branch, to which Section ${ref("sec-topologies-static-requesttime")} refers, is its ancestor.

### ${section(2, "sec-modules-dataforge-foundations")} Modules and DataForge Foundations

snark-core provides readers and text processors on top of DataForge; snark-html, page and site contexts, Markdown, static generation and multilingual support; snark-documents, linear documents; snark-ktor, request-time delivery on Ktor ${cite("jetbrains2026b")}; and snark-gradle-plugin, the build, deployment and an MCP server ${cite("mcp2025")}. The journal branch adds snark-package (packages and journal profiles), snark-math (formulas and diagrams at build time), snark-cite (citation styles), snark-check (checks), snark-pdf, snark-jats, snark-cli and snark-agents (the operation catalog, the package server and the event log).

**Meta.** Meta is an immutable recursive tree of typed values with hierarchical names that implements ℳ of Section ${ref("sec-names-content-trees")}.

**Data and goals.** Data\<T\> couples Meta with a *goal*—a memoised deferred computation that starts its dependencies before itself and keeps their list (the data edges of Definition ${ref("def-derivation-graph")}); this graph lives in the memory of the build but is not persisted.

**DataTree.** DataTree\<T\> is a hierarchical collection of Data\<T\> addressed by Name (Definition ${ref("def-content-tree")}): a subdirectory is a branch, a file is a leaf, front matter is μₙ, and an @meta file is β(p).

**Laminate.** Laminate implements ⊕ over a list of layers: the value at a node is taken from the first layer that has one, and a child node is the laminate of the subtrees under that key in all layers. A read by full name descends through all layers in parallel and takes the value from the first layer that defines that name; this is a leaf-wise merge, so the obligation of Section ${ref("sec-lamination-algebra-layered")} is met. The effective metadata of a page are its own metadata laid over those of the enclosing sites.

**Workspace.** Workspace tasks declare their dependencies by name, and on request only the backward closure ↓ of the goal is computed.

### ${section(2, "sec-separating-data-placement")} Separating Data Placement from Page Layout

The snark-html documentation separates data placement from layout: a page is declared by a route, a data tree and a layout; data outside the tree are invisible to the layout, the layout does not care how the data are delivered, and the tree does not care how it will be rendered.

The site definition (HtmlSite) and the layout (HtmlPage) are functions of a context and contain no locators; the data tree of a page is an upper bound on ↓p, and a change confined to layout code is a surface revision (Definition ${ref("def-revision-class")}).

Pages and sites are values that can be stored in a data tree and addressed by name. The same values—the parsed tree and the site definition—are therefore passed both to the static build (staticSite) and to a Ktor route table (routing { site(…) }) without re-parsing: this is Corollary ${ref("cor-one-parse")} in code.

### ${section(2, "sec-parsing-preprocessing-postprocessing")} Parsing, Preprocessing and Postprocessing

Parsing is a pointwise action (Definition ${ref("def-action")}): for each item it determines the content type from the contentType key or the file name, writes it into the metadata, selects a reader and returns a new goal under the same name.

**Readers.** A reader declares an output type, input content types—MIME (Multipurpose Internet Mail Extensions) types or file extensions—and a priority; readers are discovered in the context by type, and a distribution can override a built-in reader without modifying the framework. Out of the box there are Markdown and HTML readers, which produce page fragments, and YAML and JSON (JavaScript Object Notation) readers, which produce Meta; mathematics and bibliography are provided by Pandoc.

**Assembling the parsed tree.** Parsed items are laminated over the raw bytes, after which names lose their extension (intro.md → intro) and a trailing index (docs.index → docs). Renaming (ReWrapAction) carries over the goal and its dependencies, so a graph vertex receives a new name but not a new identity.

Definition ${ref("def-action")} requires name maps to be injective. Both maps are injective if the directory contains no pairs such as intro.md and intro.html or docs.md and docs/index.md. The implementation does not yet check this convention.

Preprocessing works on raw bytes and metadata inside the parsing kernel and, being a pure function, is fully cacheable; postprocessing runs at rendering time, when the page context is available, and resolves everything that cannot be known from a single file. This boundary coincides with the boundary between early and late binding (Definition ${ref("def-fragment")}).

### ${section(2, "sec-deferred-fragments-indirect")} Deferred Fragments and Indirect Addressing

PageFragment implements the fragment of Definition ${ref("def-fragment")}: it is a function that renders itself in a page context, PageContext, which supplies the site, the host (known only from the request), the page metadata, the source name p and resolvePageRef—the topology τ, specific to each delivery mode. A fragment that follows the API obtains locators only from the context, although it can also write a literal locator, since locators are strings.

**Reference and transclusion.** resolvePageRef yields a locator, whereas resolvePageFragment yields content and is therefore a dependency (Definition ${ref("def-derivation-graph")}). The published flag keeps a node in the record without outputting it: an unpublished negative result remains an addressable vertex (P1).

Markdown is parsed by a general-purpose parser, so late binding is carried through an intermediate URI scheme: the reader rewrites authored expressions such as `${resolvePageRef("name")}` into the URI snark://page/name, and a postprocessing TagConsumer resolves them at delivery time relative to the page context.

Every link expressed by name passes through this interception, but the interception does not recognise a literal locator such as \[results\](../results.html), so the hypothesis of Proposition ${ref("prop-topology-independence")}(a) is enforced for links by name and remains a convention elsewhere.

### ${section(2, "sec-topologies-static-requesttime")} Topologies: Static, Request-Time, Nested and Multilingual

Rendering separates *what* is rendered—the tree of fragments—from *how* it is delivered (Figure ${ref("fig-consumers")}). Delivery modes share the code that renders fragments and differ in the topology they install and in the way they traverse the tree.

<figure>
<img src="${documentRef("figures/consumers.png")}" alt="One resolved record, four consumers">
<figcaption>

**${caption("figure", "fig-consumers")}.** One resolved record, four consumers. Static delivery traverses the site once and writes one file per page in τ_static. Request-time delivery installs Ktor route handlers, each of which renders one page in τ_dyn, built from the incoming request. Export writes the article into one directory with links relative to the article file. The machine interface returns nodes by their addresses and needs no topology. Under the hypotheses of Proposition ${ref("prop-topology-independence")}, the outputs of the three renderings agree up to the substitution σ.

</figcaption>
</figure>

**Static and request-time delivery.** The static context writes page r to r.html (the root page to index.html), and its topology maps n to \<base\>/n.html; the request-time context installs a Ktor route for every page, takes the host from the request and maps index pages to the parent route. The difference between the two resolvePageRef implementations is exactly the σ of Proposition ${ref("prop-topology-independence")}.

Sub-site paths differ: in request-time delivery the path is appended to the parent's path, whereas in static mode it is taken from the sub-site's own route only, so a sub-site nested more than one level deep is statically incoherent. Comparing renderings does not reveal this (property (a) holds), but checking against Definition ${ref("def-coherence")} does; two violations of the same kind have been fixed in the commit described (Section ${ref("sec-topologies-coherence")}).

**Nested sites and languages.** The topology is a component of the context, so a sub-site is a subtree rendered in a modified topology. multiLanguageSite makes each language a sub-site whose data tree is the language branch laid over the default branch; this is lamination on trees, so a missing translation is served in the default language, and an edit made in the default language reaches all languages.

### ${section(2, "sec-linear-documents-machinereadable")} Linear Documents and the Machine-Readable Interface

snark-documents reads descriptors (document.yaml) as linear documents—ordered lists of fragments, including references to data from elsewhere on the site, without duplication. Numbering is provided by counters of the FreeMarker template engine, whose scope is one document with the traversal order taken from the descriptor, so Definition ${ref("def-counter-equivalence")} is satisfied; references to a number are not yet supported. Sites have no counters of their own: numbered content is rendered through the resolved document of Section ${ref("sec-packages-journal-profiles")}, whose numbers are computed once for every format and delivery mode, as the acceptance gate confirms (Section ${ref("sec-determinism-agreement-across")}).

The MCP server serves the resources snark://tree, snark://metadata/\<name\> and snark://data/\<name\>, together with a design-hint prompt that collects the hints of a node and its ancestors; this gives an agent the material for the reconstruction check of P9. The package server of Section ${ref("sec-packages-journal-profiles")}, snark mcp, exposes the operations of the catalog instead and returns nodes by their addresses (Figure ${ref("fig-consumers")}); manuscript text in its answers is marked as untrusted, so that an agent does not follow instructions written in it.

**Addressing by name.** Resources are identified by names without a topology: an agent sees the record as the name space of Proposition ${ref("prop-parametricity")} and receives sources with their own metadata μₙ (serving μ̂(n) is a straightforward extension).

**Hints compose by concatenation.** Instructions accumulate, whereas a configuration has a single effective value, so lamination suits metadata but not hints.

### ${section(2, "sec-packages-journal-profiles")} Packages, Journal Profiles and Operations

The journal branch adds a layer over the core that turns a record into a submission. A package is a directory with a manifest, text fragments, figures, a bibliography and artifacts; its version is a SHA-256 hash over its files. A journal profile is a directory with metadata of its own—required manifest fields, numbering rules, citation style, theme and the severity of checks. It is laminated after the metadata of the document, so it supplies defaults (Section ${ref("sec-lamination-algebra-layered")}), and its mandatory rules are verified by snark check rather than imposed by placement. The same package is built for another venue by naming another profile.

From the package and the profile, SNARK renders one resolved document: canonical HTML with numbers, cross-references, formulas as MathML, diagrams as SVG and the bibliography already in place. The site, the export into one directory, PDF and JATS are produced from it, so numbering agrees across formats by construction. Every capability is an operation of one catalog with a typed input and output—reading a node, checking, building—and the command-line interface and the MCP server are generated from that catalog. Each node of a package version has the address snark://\<journal\>/\<package-id\>@\<versionHash\>#\<key\>, and every call of an operation is appended to an event log with its actor, the kind of actor, the address and the hash of the result.

The derivation graph of Section ${ref("sec-actions-derivation-graph")} is computed over the research object of a package: its vertices are the document, the fragments, the labelled items, the sources, the diagrams, the artifacts, the declarations and the two metadata layers—the package descriptor and the journal profile. The edges are references, citations, part-of, transclusion, derivation and layering; a derivation edge is declared in the front matter of a fragment or on an element of the text, and a diagram is derived from the fragment that draws it. Each vertex has a kind (Definition ${ref("def-vertex-kinds")}), assigned by rules in the defaults that a profile can override: an artifact is an observation, a code artifact or an item derived from data is processed, a statement is a claim and the rest is surface. Three operations answer the queries of Proposition ${ref("prop-impact")}: snark graph returns the graph, snark impact the closure ↑Δ of a set of vertices with a path to each vertex reached, and snark basis the closure ↓n, optionally only over derivation and transclusion. snark compare takes two versions of a package, finds Δ by the hash of each vertex's source, gives the revision class (Definition ${ref("def-revision-class")}) and ↑Δ, and lists the vertices whose rendered HTML changed; checks report a cycle in the graph and a vertex that rests on evidence of a lower kind, so that the kind assignment of Corollary ${ref("cor-revision-invariants")} is well formed.

### ${section(2, "sec-conformance-snark-model")} Conformance of SNARK to the Model

Table ${ref("tab-conformance")} lists the constructs of Section ${ref("sec-formal-model-research")} with their counterparts in SNARK. The content tree, lamination, journal profiles, late-bound delivery in three topologies, global node addresses and the machine interface are implemented, and determinism and agreement of numbers are confirmed by the acceptance gate (Section ${ref("sec-evaluation")}). The derivation graph is computed over the research object rather than over the build goals of DataForge, and the queries built on it—impact, explanation and revision classes—are operations of the catalog; Section ${ref("sec-recomputation")} checks the impact estimate on five edits.

<figure class="table">

<figcaption>

**${caption("table", "tab-conformance")}.** Constructs of the model and their status in SNARK (journal branch, version 0.3.0-dev-4).

</figcaption>

| **Construct of the model** | **Counterpart in SNARK** | **Status** |
|:---|:---|:---|
| Names, metadata, content tree (Definition ${ref("def-content-tree")}) | Name, Meta, DataTree\<T\>; packages with logical keys (Sections ${ref("sec-modules-dataforge-foundations")}, ${ref("sec-packages-journal-profiles")}) | Implemented |
| Lamination, effective metadata (Definitions ${ref("def-lamination")} and ${ref("def-effective-meta")}) | Laminate (Section ${ref("sec-modules-dataforge-foundations")}) | Implemented; leaf-wise merge |
| Venue profile as a layer (Section ${ref("sec-lamination-algebra-layered")}) | Journal profile (Section ${ref("sec-packages-journal-profiles")}) | Implemented; laminated last, mandatory rules checked |
| Pointwise actions, injective name maps (Definition ${ref("def-action")}) | Parsing action, ReWrapAction (Section ${ref("sec-parsing-preprocessing-postprocessing")}) | Implemented; injectivity not checked |
| Derivation graph (Definition ${ref("def-derivation-graph")}) | Graph of the research object, snark graph (Section ${ref("sec-packages-journal-profiles")}) | Implemented over the research object, with derivation and layer edges; build goals not included |
| Determinism (Proposition ${ref("prop-determinism")}(a)) | Build pipeline (Section ${ref("sec-packages-journal-profiles")}) | Confirmed: byte-identical rebuilds (Section ${ref("sec-determinism-agreement-across")}) |
| Cache key κ (Definition ${ref("def-cache-key")}) | Formula cache keyed by renderer and source; build manifest with tool versions | Partial: formulas and network checks |
| Impact and explanation (Proposition ${ref("prop-impact")}) | snark impact and snark basis (Section ${ref("sec-packages-journal-profiles")}) | Implemented; impact is an upper bound on five edits (Section ${ref("sec-recomputation")}) |
| Vertex kinds, revision classes (Definitions ${ref("def-vertex-kinds")} and ${ref("def-revision-class")}) | Kind rules in the defaults and the profile; snark compare (Section ${ref("sec-packages-journal-profiles")}) | Implemented; well-formedness of kinds checked |
| Agents, claim status, contributors (Definition ${ref("def-agents")}) | Event log with actors and claim events (Section ${ref("sec-packages-journal-profiles")}) | Partial |
| Locator-clean fragments (Definition ${ref("def-fragment")}) | PageFragment, snark:// URIs (Section ${ref("sec-deferred-fragments-indirect")}) | Enforced for links by name; literal locators not detected |
| Topologies and coherence (Definitions ${ref("def-topology")} and ${ref("def-coherence")}) | Static, Ktor and export contexts (Sections ${ref("sec-topologies-static-requesttime")}, ${ref("sec-packages-journal-profiles")}) | Implemented; nested sub-sites statically incoherent |
| Counter equivalence (Definition ${ref("def-counter-equivalence")}) | One resolved document for every format (Section ${ref("sec-packages-journal-profiles")}) | Confirmed across HTML, PDF and JATS (Section ${ref("sec-determinism-agreement-across")}) |
| Parametric fragments (Proposition ${ref("prop-parametricity")}) | — | Not applicable: locators are strings |
| Machine-readable interface (R8) | snark mcp over the operation catalog (Sections ${ref("sec-linear-documents-machinereadable")}, ${ref("sec-packages-journal-profiles")}) | Implemented |
| Global names (Section ${ref("sec-local-global-namespace")}) | snark://\<journal\>/\<package-id\>@\<versionHash\>#\<key\> | Implemented; no resolution service |

</figure>
