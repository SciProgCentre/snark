<!-- LLM generated code: converted from the manuscript SNARK_article_MDPI_EN_rev2.docx (R1-14 T2) -->

## ${section(1, "sec-concept-research-record")} Concept: The Research Record and What It Enables

Before introducing the formal model (Section ${ref("sec-formal-model-research")}), we describe the approach from the user's point of view, using an example to which we return later.

### ${section(2, "sec-record-by-example")} A Record by Example

Consider the record of the archaeological expedition from P5. Its directory contains:

- a table of measurements of a find (finds/A17/measurements) and the result of radiocarbon analysis (finds/A17/radiocarbon);

- processing that estimates from them the porosity (analysis/porosity) and a calendar date (analysis/date-estimate), with parameters such as the calibration curve;

- participants' claims about the period of the find (claims/A17-period) and its purpose (claims/A17-use), each with its own author and status;

- texts for readers: a report section (report/section-3) and conference slides (conference/slides).

From these data one needs to produce a presentation, a paper and a report to the funder, and to give software agents access to the data. All items form a single tree; the name of an item follows its path in the directory, for example claims/A17-period, and does not depend on where and how the item will be shown.

Each item has metadata—a title, authors, a language, a template, processing parameters. To show an item to a reader, the system renders it into a target format, and a link between items becomes a locator. Unlike a name, a locator depends on the delivery mode: a generator will write chapters/results to chapters/results.html and refer to it by a relative path, a server will serve the route /chapters/results on a host known only from the request, and a print document will give a section number. We call a delivery mode a deployment, and the correspondence between names and locators in it a deployment topology.

### ${section(2, "sec-six-principles")} Six Principles

The approach rests on six principles. In Section ${ref("sec-formal-model-research")} each of them is made precise as a property of the model.

1.  **Addressability.** Every artefact of the record—data, a figure, a text fragment, a claim—is a node of a single tree, identified by a name and not by its place in the output.

2.  **One source, many target formats.** The website, the manuscript in a venue's format, the data export and the machine-readable interface are all produced from the same tree, not from separate sources.

3.  **Unambiguous metadata.** Metadata layers are laminated by a fixed rule, so the settings of every item are uniquely determined, and submission to another venue amounts to replacing a single layer.

4.  **Provenance is recorded by the build itself.** To rebuild a date after a sample has been re-measured, the build must know which data the date was obtained from. We propose to keep this information in the record as a derivation graph, so that the provenance of every result is visible without a separate description.

5.  **Deterministic processing.** Transformations have no side effects and are executed on demand, so the order of computation does not affect the result, and after an edit only the computation that depends on it is redone.

6.  **Late link binding.** Links are stored as names and become locators only at rendering time, when the topology is known, so one parsed record can be delivered in any mode.

None of these principles is new in itself; the predecessors of each are traced in Section ${ref("sec-related-work")}. Our goal is a model in which all six principles hold simultaneously and principles 3–6 are provable properties rather than postulates.

### ${section(2, "sec-capabilities")} Capabilities

Together, the principles open up a number of capabilities. One parsed record can be delivered as static files, by a server on request and to programs by name via MCP (Model Context Protocol), and a translation is a tree laid over the original one. This is implemented in SNARK. So is submission to another venue by replacing a layer, through journal profiles (Section ${ref("sec-packages-journal-profiles")}); Section ${ref("sec-conformance-snark-model")} gives the status of every construct of the model in SNARK. The following exist so far only in the model: answers to questions about an edit (what depends on a re-dated sample and what is guaranteed not to have changed); the kind of a new version; participants' contributions; and recommendations that work in any delivery mode (Section ${ref("sec-recommendations-over-record")}).
