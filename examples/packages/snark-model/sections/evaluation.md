<!-- LLM generated code: converted from the manuscript SNARK_article_MDPI_EN_rev2.docx (R1-14 T2) -->

## ${section(1, "sec-evaluation")} Evaluation

We evaluate SNARK with the acceptance gate of its first release, G0 "Articles build", which checks the claims of the model that can be observed on built articles: determinism (Proposition ${ref("prop-determinism")}(a)), agreement of numbers across formats (Definition ${ref("def-counter-equivalence")}), independence of link targets from the topology (Proposition ${ref("prop-topology-independence")}) and the machine interface (R8). The gate was run on 17 November 2026 by the script scripts/g0.sh on the journal branch (version 0.3.0-dev-4) under Windows 11 with OpenJDK 23.0.2, Pandoc 3.14, Microsoft Edge (Chromium) for PDF and mermaid-cli 12.2.0; with a warm formula cache it takes about two minutes. The script, its record and the three packages are published with the source code (Data Availability Statement). Measurements of recomputation and retargeting are reported in Sections ${ref("sec-recomputation")} and ${ref("sec-retargeting")}.

### ${section(2, "sec-test-records")} Test Records

Table ${ref("tab-g0-articles")} lists the three articles of the gate. The first is the formal-model section of an earlier, Russian-language version of this paper; it contains every kind of numbered object that SNARK supports. The other two are new packages created with snark init from the example journal profile; their manifests declare that an AI assistant prepared them. \[AUTHORS: add the number of leaves N and the depth d of each record once the graph statistics of the research object are available.\]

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

The topology condition of the gate renders the first article as a static site, on a Ktor server and as an export into one directory, and compares the sets of pairs "reference → target exists" from the three renderings: the sets are equal. The test covers references inside one article. Links between pages, route blocks and nested sub-sites are covered by a separate test of a site in which each page is rendered statically and on request, every locator in a locator position is replaced by the name it denotes, and the results are compared (the metamorphic relation of Section ${ref("sec-latebound-rendering-topology")}); every locator is also followed from its page to check that it reaches the page it names (Definition ${ref("def-coherence")}). \[AUTHORS: report the numbers of pages, locator positions, mismatches and violations before and after the corrections of the static context.\]

Checking the static context against Definition ${ref("def-coherence")} had earlier found two violations that a comparison of renderings cannot reveal, because both renderings agree up to σ. In one, the static context wrote the root page to index.html, whereas its topology referred to it as \<base\>/.html. In the other, the context of a sub-site had an empty path, so links to the pages of the sub-site lacked its prefix. Commit 3eb0311 makes the empty page name resolve to index.html and takes the path of a sub-site from its route. Sub-sites nested more than one level deep remain statically incoherent (Section ${ref("sec-topologies-static-requesttime")}).

### ${section(2, "sec-recomputation")} Recomputation

SNARK keeps no persistent cache of rendered pages; it caches rendered formulas by the identifier of the renderer and the source of the formula, and the build manifest records the versions of the external tools and the hash of every output. For one edit of each revision class (Definition ${ref("def-revision-class")})—a reworded paragraph, a reworded claim, a corrected processing parameter and a replaced measurement—and for an edited formula, Table ${ref("tab-recomputation")} compares the size of Δ, the forward closure ↑Δ, the formulas rendered again and the outputs whose hash changed, together with the times of a build with an empty and with a warm cache. \[AUTHORS: fill in Table ${ref("tab-recomputation")} from the evaluation script.\]

<figure class="table">

<figcaption>

**${caption("table", "tab-recomputation")}.** Recomputation after one edit of each revision class. \[AUTHORS: measured values.\]

</figcaption>

| **Edit** | **Class** | **\|Δ\|** | **\|↑Δ\|** | **Formulas rendered again** | **Changed outputs** | **Cold build, s** | **Warm build, s** |
|:---|:---|:---|:---|:---|:---|:---|:---|
| Reworded paragraph | Surface |  |  |  |  |  |  |
| Reworded claim | Interpretive |  |  |  |  |  |  |
| Corrected processing parameter | Computational |  |  |  |  |  |  |
| Replaced measurement | Empirical |  |  |  |  |  |  |
| Edited formula | Surface |  |  |  |  |  |  |

</figure>

### ${section(2, "sec-retargeting")} Retargeting

A package names its journal profile, and the command line can replace it: the same package is built for another venue without changing its sources. \[AUTHORS: build the package of this paper under the example profile and under a profile of MDPI Technologies, and report the number of source lines changed, the size of each profile and the build time, compared with the median of 14 hours per manuscript reported in ${cite("leblanc2019")}.\]
