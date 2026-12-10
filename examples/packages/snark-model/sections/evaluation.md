<!-- LLM generated code: converted from the manuscript SNARK_article_MDPI_EN_rev2.docx (R1-14 T2) -->

## ${section(1, "sec-evaluation")} Evaluation

We evaluate SNARK with the acceptance gate of its first release, G0 "Articles build", which checks the claims of the model that can be observed on built articles: determinism (Proposition ${ref("prop-determinism")}(a)), agreement of numbers across formats (Definition ${ref("def-counter-equivalence")}), independence of link targets from the topology (Proposition ${ref("prop-topology-independence")}) and the machine interface (R8). The gate was run on 17 November 2026 by the script scripts/g0.sh on the journal branch (version 0.3.0-dev-4) under Windows 11 with OpenJDK 23.0.2, Pandoc 3.14, Microsoft Edge (Chromium) for PDF and mermaid-cli 12.2.0; with a warm formula cache it takes about two minutes. The script, its record and the three packages are published with the source code (Data Availability Statement). Measurements of recomputation and retargeting are reported in Sections ${ref("sec-recomputation")} and ${ref("sec-retargeting")}.

### ${section(2, "sec-test-records")} Test Records

Table ${ref("tab-g0-articles")} lists the three articles of the gate. The first is the formal-model section of an earlier, Russian-language version of this paper; it contains every kind of numbered object that SNARK supports. The other two are new packages created with snark init from the example journal profile; their manifests declare that an AI assistant prepared them. Computed by snark graph, the research objects of the three records have N = 10, 6 and 6 leaves, and the object of this paper has N = 12; no name is deeper than d = 2, the longest derivation path has length L = 1, and no graph has a cycle. The object of this paper has 185 nodes and 401 links.

<figure class="table">

<figcaption>

**${caption("table", "tab-g0-articles")}.** Articles of the acceptance gate G0.

</figcaption>

| **Article** | **Language** | **Content** |
|:---|:---|:---|
| Formal-model section of an earlier version of this paper | Russian | 387 formulas, 3 figures, 2 diagrams, tables, listings, numbered statements, 12 sources |
| cache-note | Russian | Sections, a definition, an equation, a table, a Mermaid diagram, 3 sources |
| trace-review | English | A definition, an equation, a listing, a table, 2 sources |

</figure>

### ${section(2, "sec-determinism-agreement-across")} Determinism and Agreement Across Formats

Table ${ref("tab-g0-conditions")} gives the eight conditions of the gate; all eight pass. Each article was built twice as HTML, PDF and JATS. The two builds gave byte-identical HTML, JATS and, in this run, PDF; an earlier run once saw two Chromium prints differ, so the comparison of PDF keeps a normalisation of structure identifiers. Numbers and reference targets agree in the three formats because all of them are produced from one resolved document (Section ${ref("sec-packages-journal-profiles")}); tests compare captions, equation numbers, bookmarks and link targets of the first article in PDF and JATS, and every JATS cross-reference of the other two resolves (8 and 7 targets, none unresolved).

The first article reports five errors in strict mode, and the gate counts them as expected: it contains one section of the paper, so its references to five other sections have no target. Building and checking report the same errors and exit with code 1; the other two articles report none. An MCP client connected to snark mcp over standard input and output, read a fragment by its key, ran the check and the build, and each call appeared in the event log with the outcome ok.

<figure class="table">

<figcaption>

**${caption("table", "tab-g0-conditions")}.** Conditions of the acceptance gate G0 and the construct of the model each one tests.

</figcaption>

| **Condition** | **Construct** | **Result** |
|:---|:---|:---|
| The three articles build as HTML, PDF and JATS | — | Pass |
| Numbers and reference targets agree in HTML, PDF and JATS | Counter equivalence (Definition ${ref("def-counter-equivalence")}) | Pass |
| HTML reads with JavaScript and the network off: formulas as MathML (387, 5 and 4), diagrams as SVG | — | Pass |
| JATS is valid against JATS 1.4 | — | Pass |
| Two builds give byte-identical HTML, JATS and PDF | Determinism (Proposition ${ref("prop-determinism")}(a)) | Pass |
| The checker writes JSON and HTML reports; the exit code follows the errors | — | Pass |
| Static site, Ktor server and export give the same link targets | Topology independence (Proposition ${ref("prop-topology-independence")}) | Pass |
| An MCP client reads a fragment by key, runs check and build; the calls are in the event log | Machine interface (R8), event log | Pass |

</figure>

The gate was run on a development machine, not on a continuous-integration server. The stylesheet of the example profile imports web fonts; offline the page falls back to local fonts and stays readable.

### ${section(2, "sec-topologies-coherence")} Topologies and Coherence

The topology condition of the gate renders the first article as a static site, on a Ktor server and as an export into one directory, and compares the sets of pairs "reference → target exists" from the three renderings: the sets are equal. The test covers references inside one article. Links between pages, route blocks and nested sub-sites are covered by a separate test of a site in which each page is rendered statically and on request, every locator in a locator position is replaced by the name it denotes, and the results are compared (the metamorphic relation of Section ${ref("sec-latebound-rendering-topology")}); every locator is also followed from its page to check that it reaches the page it names (Definition ${ref("def-coherence")}). The test site has 10 pages with 30 locator positions in each topology. Before the corrections of the static context (commit 8edd512), the two renderings differed in 9 positions on 5 pages—in 7 the targets had different names after σ, in 2 a fragment had read a value of the topology—and 10 values of a topology (5 per topology) appeared outside locator positions; following the locators found 15 violations in the static rendering (13 missing targets, 2 targets on a wrong page) and 5 missing targets in the rendering on request. After the corrections all these numbers are 0.

Checking the static context against Definition ${ref("def-coherence")} had earlier found two violations that a comparison of renderings cannot reveal, because both renderings agree up to σ. In one, the static context wrote the root page to index.html, whereas its topology referred to it as \<base\>/.html. In the other, the context of a sub-site had an empty path, so links to the pages of the sub-site lacked its prefix. Commit 3eb0311 makes the empty page name resolve to index.html and takes the path of a sub-site from its route. Sub-sites nested more than one level deep remain statically incoherent (Section ${ref("sec-topologies-static-requesttime")}).

### ${section(2, "sec-recomputation")} Recomputation

SNARK keeps no persistent cache of rendered pages; it caches rendered formulas by the identifier of the renderer and the source of the formula, and the build manifest records the versions of the external tools and the hash of every output. For one edit of each revision class (Definition ${ref("def-revision-class")})—a reworded paragraph, a reworded claim, a corrected processing parameter and a replaced measurement—and for an edited formula, Table ${ref("tab-recomputation")} compares the size of Δ, the forward closure ↑Δ, the formulas rendered again and the outputs whose hash changed, together with the times of a build with an empty and with a warm cache. The edits of data, code and formulas are made in two other packages, because this paper has no data file, no code file and no TeX formula: the processing and measurement edits in a test package with one data file and one script, the formula edit in cache-note. Each edit was made in a copy of its package, and snark compare gave Δ, the revision class, ↑Δ and the vertices whose rendered HTML changed; the old version was built once, and the new one five times with an empty formula cache and five times with the cache of the old version, after two builds that were not counted.

In every edit the nodes that changed lay within ↑Δ, and only formulas whose source changed were rendered again: no node outside ↑Δ changed, not even by a number, and the MathML taken from the cache was the same as the one rendered with an empty cache. ↑Δ is an upper bound but a coarse one: the reworded claim changes 3 nodes, while ↑Δ holds 84, because the definition lies in a fragment whose items and their referrers all enter the closure (Proposition ${ref("prop-impact")}(c)). The formula cache does not shorten the build: SNARK renders the whole page again, and most of the time is spent on the PDF, so cold and warm builds take the same time. The edits of code and data change the copied file and the PDF, whose identifier is derived from the version hash of the package; the page and the JATS stay the same, because the article does not show the code or the data. Build times vary between runs on the same machine; they are given as the median of five builds with the minimum and the maximum.

<figure class="table">

<figcaption>

**${caption("table", "tab-recomputation")}.** Recomputation after one edit of each revision class and an edited formula. Times are the median (minimum–maximum) of five builds, run of 10 December 2026.

</figcaption>

| **Edit** | **Package** | **Class** | **\|Δ\|** | **\|↑Δ\|** | **Changed nodes** | **Formulas rendered again** | **Changed outputs** | **Cold build, s** | **Warm build, s** |
|:---|:---|:---|:---|:---|:---|:---|:---|:---|:---|
| Reworded paragraph | This paper | Surface | 1 | 4 | 2 | 0 | 3 | 10.8 (10.4–11.2) | 10.6 (8.3–11.1) |
| Reworded claim | This paper | Interpretive | 2 | 84 | 3 | 0 | 3 | 10.8 (10.2–10.9) | 10.7 (10.2–11.4) |
| Corrected processing parameter | Test package | Computational | 1 | 2 | 1 | 0 | 2 | 6.0 (6.0–6.3) | 6.2 (5.9–6.2) |
| Replaced measurement | Test package | Empirical | 1 | 2 | 1 | 0 | 2 | 5.9 (5.8–6.1) | 5.8 (5.8–5.9) |
| Edited formula | cache-note | Surface | 2 | 5 | 3 | 1 | 3 | 7.6 (7.5–9.1) | 7.6 (7.4–8.8) |

</figure>

### ${section(2, "sec-retargeting")} Retargeting

A package names its journal profile, and the command line can replace it: the same package is built for another venue without changing its sources. The package of this paper was built five times under its MDPI Technologies profile and five times under the example profile, in turn, and checked under each. Retargeting the paper from one profile to the other changed no line of its sources. The MDPI profile has 382 lines (the profile 50, the MDPI citation style 270, its locale 62) and took 14 hours to write, once per venue; the example profile has 629 lines, 402 of them stylesheets. The median build took 11.0 s (10.1–13.0 s) under the MDPI profile and 12.4 s (10.4–13.3 s) under the example profile; the difference is smaller than the spread of either. The only diagnostics that differ are requirements of a venue on content: the example profile requires a Russian title, abstract and keywords, which a profile cannot write; the author adds them, and the check names them. Formatting is thus moved by the profile, while content is checked. The comparison with the median of 14 hours per manuscript reported in ${cite("leblanc2019")} holds only in this form: a profile is written once per venue, and retargeting a manuscript does not edit its source.
