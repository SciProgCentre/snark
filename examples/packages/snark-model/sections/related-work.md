<!-- LLM generated code: converted from the manuscript SNARK_article_MDPI_EN_rev2.docx (R1-14 T2) -->

## ${section(1, "sec-related-work")} Related Work

TeX ${cite("knuth1984b")} and LaTeX ${cite("lamport1994")} are the standard for preparing papers in the exact sciences: about 90% of papers are submitted to arXiv as TeX sources ${cite("frankston2024")}. A LaTeX document is a program made of macros; its structure and references are known only after execution and are tied to the pages of a template, so HTML is obtained by re-executing it differently: TeX4ht ${cite("tex4ht")} from the output of compilation, LaTeXML ${cite("miller2024")} by reimplementing the macros and building an XML representation (the HTML version of arXiv runs on it ${cite("frankston2024")}), and Pandoc ${cite("macfarlane2026")} by reading a subset of LaTeX.

The conversion is incomplete (about 75% of arXiv papers convert without errors ${cite("ginev2026")}) and covers a single document rather than data and code. We therefore do not try to improve TeX-to-HTML conversion; we treat HTML as the primary format of the record and PDF as a derived one.

### ${section(2, "sec-structured-authoring-singlesource")} Structured Authoring and Single-Source Publishing

DocBook ${cite("walsh2010")} established document-level XML (Extensible Markup Language) source from which HTML, print formats and help are derived by XSLT (Extensible Stylesheet Language Transformations). DITA ${cite("oasis2018")} refined this into topic-based authoring. Its reuse mechanisms—content references, keys and conditional profiling—operate below the document level, and component content management systems built on it serve as production infrastructure in regulated industries.

Key-based addressing in DITA is the closest antecedent of the indirect addressing of Section ${ref("sec-latebound-rendering-topology")}. Keys introduce “a layer of indirection so that resources (for example, URIs, metadata, or variable text strings) can be defined at the DITA map level instead of locally in each topic” ${cite("oasis2018")}, and key scopes let different maps bind the same key differently. Single-source multi-format publishing and indirect addressing are therefore not new, and we claim neither. DITA nevertheless differs from our model in two respects: the DITA Open Toolkit resolves the key space during processing and materialises each deliverable for one output topology, and its configuration (profiles, key scopes) is resolved by the processor rather than checked by a compiler.

### ${section(2, "sec-scientific-publishing-systems")} Scientific Publishing Systems and Site Generators

**Site generators and converters.** Static site generators compile content files into a deployable tree. Jekyll ${cite("prestonwerner2024")} and Hugo ${cite("hugo2026")} use a flat per-page metadata model, usually written as YAML (YAML Ain't Markup Language) front matter. Eleventy ${cite("leatherman2025", "leatherman2024")} adds a *data cascade*, in which directory-, template- and computed-level data are merged into a page object. The cascade is the closest existing analogue of lamination (Section ${ref("sec-lamination-algebra-layered")}), but it is untyped and limited to pages. Pandoc ${cite("macfarlane2026")} is a document-level converter with no project model; cross-file numbering is supplied by filters ${cite("yakimov2026")}. Jupyter notebooks ${cite("kluyver2016")} and R Markdown ${cite("xie2018")} made the interleaving of narrative, code and results the working format of computational science.

**Quarto** ${cite("allaire2026")} compiles each source file independently into a Pandoc abstract syntax tree (AST) against the project configuration. Its *manuscript* project type assembles a paper with its notebooks into HTML, PDF, DOCX and JATS XML, and journal templates can automate formatting for a venue ${cite("erickson2024")}.

**Other systems.** Manubot ${cite("himmelstein2019")} treats a manuscript as a continuously built artefact in a Git repository and cites by persistent identifiers. Rxiv-Maker ${cite("saraiva2025")} executes embedded code during compilation, so that figures and numbers in the text are derived from the data. Typst ${cite("madje2026", "typst2026")} is a typesetting system with incremental compilation that is acquiring HTML output.

**MyST and Jupyter Book 2** ${cite("jupyterbook2025", "jupyterbook2020")} are the nearest neighbours of this work. The MyST engine parses sources into a versioned, structured AST that is published alongside the rendered site and consumed by independent renderers. It resolves cross-project references through a machine-readable manifest; the SciPy Proceedings and other venues are published on this stack ${cite("jupyterbook2025", "cockett2024")}. We share three of its premises:

- a structured representation of the project should be canonical;

- content should be addressable below the document level;

- output formats should be renderings of one representation.

### ${section(2, "sec-late-binding-elsewhere")} Late Binding Elsewhere: Sphinx, Web Frameworks and URI Design

**Sphinx.** Sphinx ${cite("brandl2026")} parses an entire project into a single document tree (doctree). A cross-reference is written in the source as a *role*—inline markup such as :ref: or :doc: with the name of the target. At parse time Sphinx does not yet know where the target will end up or what its locator will be. Instead of a finished link, it therefore inserts a placeholder node, pending_xref (a “pending cross-reference”), which records only the kind of reference and the name of the target. Once all files have been read, a separate tree-traversal phase replaces every placeholder with a real link. It computes the locator for the chosen output format, the *builder*: a relative path for HTML, \ref for LaTeX.

**Web frameworks.** In Next.js ${cite("vercel2026")}, Nuxt ${cite("nuxt2026")} and Astro ${cite("astro2024")}, the same component tree is rendered statically, on request or by incremental regeneration, and the choice is made per route. Link components and base-path settings exist so that application code does not construct locators itself. These frameworks therefore have topology independence by convention. However, nothing in their type systems prevents a component from writing a literal URL (Uniform Resource Locator), and they have no scientific content model. Type-safe links are also known in web programming languages: Servant ${cite("mestanogullari2015")} derives links from the type of an API, and Ur/Web ${cite("chlipala2015")} guarantees that links point to existing pages; Proposition ${ref("prop-parametricity")} adds topology independence to this.

**URI design.** URI Templates ${cite("gregorio2012")} and the W3C note “Cool URIs” ${cite("sauermann2008")} separate stable names from delivery locators. This matters for science: three out of four web references in papers lead to content that has changed since publication ${cite("jones2016")}. A publishing architecture adds a question: can its parsed representation violate this principle? Persistent identifiers—the DOI (Digital Object Identifier) ${cite("iso26324")}, built on the Handle System ${cite("sun2003")}, and the ARK (Archival Resource Key) ${cite("kunze2026")}—carry the separation of name and locator to the level of global infrastructure; what they lack for the research record is discussed in Section ${ref("sec-local-global-namespace")}.

### ${section(2, "sec-data-provenance-research")} Data Provenance, Research Objects and Claims

The derivation graph of Section ${ref("sec-actions-derivation-graph")} defines data provenance: why- and where-provenance ${cite("buneman2001")} and provenance semirings ${cite("green2007")} ask about the tuples of a query result the same questions that the graph asks about the nodes of a record (↓n plays the role of why-provenance, and transclusion edges that of where-provenance).

W3C PROV ${cite("moreau2013")}, research objects ${cite("bechhofer2013")} and RO-Crate ${cite("soilandreyes2022")} standardise the description and packaging of provenance, while nanopublications ${cite("groth2010")}, micropublications ${cite("clark2014")} and CRediT (Contributor Role Taxonomy) ${cite("brand2015")} standardise claims, their justification and contribution.

These models specify what to store and what to exchange, but not how a site or a paper is rendered from what is stored. In our model, the derivation graph is the build's own dependency graph and therefore cannot diverge from what was computed; the price is that it covers only derivations that pass through the build (Section ${ref("sec-derivation-is-not")}). The build graph as provenance is also known in computational workflow systems: Snakemake ${cite("molder2021")} builds a job graph from file names, CWLProv ${cite("khan2019")} records execution provenance in the PROV model, and Maneage ${cite("akhlaghi2021")} builds a paper together with its computations; in our model, by contrast, the vertices are the nodes of the record itself, including text and claims.

In the build-system classification of ${cite("mokhov2020")}, the strategy of Section ${ref("sec-evaluation-determinism-incremental")} is a suspending scheduler with constructive traces, while Nix ${cite("dolstra2004")} and Bazel ${cite("bazel2024")} hash all inputs, including tool versions. Self-adjusting computation ${cite("acar2005")} and Adapton ${cite("hammer2014")} track dependencies down to individual values; our model tracks them down to the nodes of the tree.

### ${section(2, "sec-positioning")} Positioning

**Novelty.** Each of the six principles is known on its own. Propositions ${ref("prop-lamination-band")} and ${ref("prop-determinism")} also restate known results in the terms of the model—the functional override of the Z notation ${cite("spivey1992")} and the correctness of builds with recorded dependencies ${cite("mokhov2020")}—and we include them because the later results rely on them. We regard three results as new. The first is the independence of the output from the delivery mode as an architectural property, reduced to the condition “no fragment constructs a locator itself”; this property is separated from the coherence of the delivery mode, on which link integrity depends, and it holds by parametricity when fragments are polymorphic in the locator type (Section ${ref("sec-latebound-rendering-topology")}). The second is the identification of the build's dependency graph with the derivation graph of the record: the impact of an edit and the explanation of a result are closures of this graph, from which a classification of revisions follows (Section ${ref("sec-impact-explanation-classification")}). The third is the combination, in one open architecture, of a typed project representation, per-request rendering contexts and a machine-readable interface over the same names (Section ${ref("sec-snark-architecture")}).

The re-renderable AST of MyST and the resolution phase of Sphinx come close to the first result, and PROV-based systems record richer provenance than the second; but no publishing system known to us derives these properties from structural conditions or makes the derivation graph the same object as the build.

Table ${ref("tab-related-systems")} summarises Sections ${ref("sec-structured-authoring-singlesource")}–${ref("sec-data-provenance-research")} along the constructs of the model. “By convention” means that a property holds if code follows the API of the system but is not enforced by it.

<figure class="table">

<figcaption>

**${caption("table", "tab-related-systems")}.** Related systems along the constructs of the model. Entries summarise Sections ${ref("sec-structured-authoring-singlesource")}–${ref("sec-data-provenance-research")}.

</figcaption>

| **System** | **Project representation** | **Configuration** | **Links resolved** | **Derivation recorded** | **Deliveries from one parse** |
|:---|:---|:---|:---|:---|:---|
| DITA-OT ${cite("oasis2018")} | Maps of topics | Profiles and key scopes, resolved by the processor | During processing, per deliverable | No | One output topology per run |
| Sphinx ${cite("brandl2026")} | Project doctree | Project configuration and per-file metadata | After reading, per builder | No | One builder per run |
| Quarto ${cite("allaire2026")} | Pandoc AST per file, against the project configuration | Project, directory and document metadata | When each file is rendered | No | One format per render |
| MyST, Jupyter Book 2 ${cite("jupyterbook2025", "jupyterbook2020")} | Versioned project AST, published with the site | Project and page front matter | In the AST; across projects via a manifest | No | Independent renderers of one AST |
| Eleventy ${cite("leatherman2025", "leatherman2024")} | Pages | Untyped data cascade per page | In templates | No | Static files |
| Manubot ${cite("himmelstein2019")} | Manuscript in a Git repository | Manuscript metadata | Citations by persistent identifiers | Git history | HTML and PDF per build |
| Next.js, Nuxt, Astro ${cite("vercel2026", "nuxt2026", "astro2024")} | Component tree | Per route | Link components, by convention | No | Static, on request or incremental, per route |
| Snakemake, CWLProv ${cite("molder2021", "khan2019")} | Workflow job graph | Workflow configuration | — | Execution provenance | — |
| SNARK (this paper) | Tree of named nodes, including data and claims | Ordered layers, leaf-wise merge; journal profile as a layer | At rendering, per page context | Research-object graph, computed; event log | Site, export, PDF, JATS and MCP from one resolved document |

</figure>
