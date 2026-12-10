<!-- LLM generated code: converted from the manuscript SNARK_article_MDPI_EN_rev2.docx (R1-14 T2) -->

## ${section(1, "sec-conclusions")} Conclusions

Starting from problems of research practice, we derived requirements for a publishing system whose subject is the research record and built a formal model: a project is a typed tree of named nodes, metadata layers are laminated by a fixed rule, transformations form a derivation graph, and links are resolved at rendering time relative to a topology. We proved that lamination is unambiguous; that evaluation is deterministic and incrementally correct; that the impact and the explanation of an edit are closures of the derivation graph, which yields a classification of revisions; and that rendering does not depend on the topology as long as no fragment constructs a locator itself.

SNARK implements the content tree, metadata lamination, journal profiles and late-bound delivery to a static site, a server, an export, PDF, JATS and an MCP interface; on three articles its acceptance gate confirmed byte-identical rebuilds and the agreement of numbers and link targets across formats and topologies, and on five edits every changed node lay within the impact computed over the derivation graph (Table ${ref("tab-conformance")}); checking the code against the model revealed coherence violations in the static topology that are invisible when renderings are compared, and two of them have been fixed.

The model also shows where a recommender system could be added without losing topology independence: the log is kept outside the record, recommendations refer to items by name, and ranking models trained on implicit feedback ${cite("sidana2021", "burashnikova2021")} could be complemented by structural recommendations drawn from the derivation graph; implementing and evaluating such a module is future work.

We regard as new the combination of known principles in a model in which they are proved rather than postulated, and in which the build's dependency graph is itself the derivation graph of the record.

The namespace of the model is local and covers a single record. SNARK already gives every node of a package version a global address. The next step is to resolve such addresses across records and semantic archives and to let derivation edges cross records, which existing identifiers such as the DOI are not structured enough to support.
