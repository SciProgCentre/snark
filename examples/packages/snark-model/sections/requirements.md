<!-- LLM generated code: converted from the manuscript SNARK_article_MDPI_EN_rev2.docx (R1-14 T2) -->

## ${section(1, "sec-research-practice-architectural")} From Research Practice to Architectural Requirements

### ${section(2, "sec-problems-research-practice")} Problems of Research Practice

In working on the question of what a scientific paper is for, the research community has run into a serious problem: target results become blurred and cannot be presented in compact form. The number of scientific papers submitted to journals has grown several-fold over the last few years as software agents are increasingly built into working processes. Peer review, too, is partly carried out with the help of software agents, which makes it possible to sustain the previous pace of publication. We have systematised the problems in the field that are key today and that most affect how a result is presented to the scientific community.

Besides the users who create and read artefacts, we take into account payers (institutions, funders, companies) and consumers of the record—reviewers, editors and software agents ${cite("pugliese2026")}.

**P1. Focus on the final result.** Tools and formats are designed for a finished paper. A result that does not make it into the paper—a failed experiment, a negative result, an abandoned analysis—finds no use. The result that is eventually published is compressed into the narrow frame of a paper, talk or report. What is lost is not only the negative result ${cite("rosenthal1979", "fanelli2012")} but also the intermediate states that connect the published result with its data.

**P2. Irreproducible methods.** A researcher who needs a result usually also needs the method by which it was obtained: the problem statement, the experimental design, the raw, intermediate and final data, the processing and the interpretation. Published research code often fails to run in the form in which it was published ${cite("trisovic2022")}. The steps between the data and their graphical interpretation are rarely recorded in a form that can be re-executed or even inspected ${cite("peng2011")}.

**P3. Scattered context.** The materials used to obtain a result are scattered across cloud folders, local disks, correspondence and paper notes. No *accompanying context* is attached to the result. When the result is needed again, the context has to be recovered by searching.

**P4. Heterogeneous terminology and formats.** Neighbouring groups describe related results in different terms and formats. In a literature review or a joint project they have to be reconciled by hand, and the reconciliation itself is recorded nowhere.

**P5. Objective and subjective content.** A research record mixes two kinds of content. One is objective in principle: measurements, coordinates, instrument readings. The other is subjective and has an author: an interpretation, an attribution, a hypothesis.

An example from archaeology, worked through in the discussions described in Section ${ref("sec-problems-research-practice")}, makes the distinction concrete. The example is illustrative: it is assembled from typical steps of field and laboratory work and does not follow the records of a particular excavation. During an excavation, the position, dimensions and material of each artefact are recorded and, where needed, a radiocarbon date is determined. The artefact is then assigned to a period and a culture through cross-references to known typologies, and its purpose is proposed under the name of an author. The attribution depends on the measurements and on earlier attributions. A hypothesis may remain open for years and then be confirmed or refuted.

Something entirely new is rare. Every claim rests on a chain of cross-references, much as a reader of an encyclopaedia follows links from article to article. A record that does not distinguish the two kinds of content and does not capture the chain cannot show which conclusions rest on which observations.

**P6. Retargeting and reporting.** The same result moves between venues. A conference rejects it; the group revises it in light of the reviews and submits it elsewhere—with different formatting rules and a different emphasis. Grant and institutional reporting adds staged deliverables, supporting documents and compliance with formatting standards. Today every retargeting is a manual transformation of the source.

**P7. Opaque revisions.** A preprint may be revised to fix typos, to correct a technical error in the analysis or to report a refined experiment. These edits have different consequences for the reader, but version control systems record only that the text has changed. The reader cannot learn from the record whether the new version changes any conclusion and, if it does, why.

**P8. Contribution and authorship.** Journals increasingly require a clear statement of who did what ${cite("brand2015")}, and in large groups disputes arise over the order in which the authors are listed. Today each author's contribution is reconstructed from memory rather than read from the record of the work.

**P9. Comprehensibility.** A record should minimise the gap between what the author meant to say and what the reader understood. In face-to-face communication, much of the meaning is carried by accompanying context that never makes it into the paper. A record that keeps the context attached to the result and exposes it in machine-readable form makes one more check possible: can an independent reader—a person or a program—reconstruct the result from its description?

### ${section(2, "sec-problems-constructs")} From Problems to Constructs

Table ${ref("tab-traceability")} traces the path from each problem to a requirement and from each requirement to the architectural construct that addresses it. Each construct is defined in Section ${ref("sec-formal-model-research")}, and its realisation in SNARK is discussed in Section ${ref("sec-snark-architecture")}; Section ${ref("sec-conformance-snark-model")} gives its status.

<figure class="table">

<figcaption>

**${caption("table", "tab-traceability")}.** Traceability from problems of research practice (Section ${ref("sec-problems-constructs")}) to architectural requirements and constructs of the model.

</figcaption>

| **Problems** | **Requirement** | **Construct (Section)** |
|:---|:---|:---|
| P1, P3 | R1. Every artefact of the record, final or not, is a named node of a single tree with attached metadata | content tree; synthetic nodes (5.1) |
| P4, P6 | R2. Configuration is composed from ordered layers; a venue profile is a layer, not a copy of the source | effective metadata (5.2) |
| P6 | R3. Every output is a rendering of one tree; links name their targets but not their locations | fragments; topologies (5.6) |
| P2, P5 | R4. Every derivation from data is recorded as a dependency between names | actions; derivation graph (5.3) |
| P2 | R5. Recomputation is deterministic and touches only what an edit affects | purity; cache key (5.4) |
| P5, P7 | R6. The impact of a change and the explanation of a changed output are computable; revisions are classified by where in the record the change occurs | closures; revision classes (5.5) |
| P5, P8 | R7. Subjective nodes carry the names of their authors; contributors to a claim are read from the derivation graph | authored claims (5.5) |
| P4, P9 | R8. The tree, its metadata and specifications are open to software agents by name | machine-readable interface (6.6) |

</figure>

### ${section(2, "sec-remains-out-scope")} What Remains Out of Scope

The discussion also brought up needs that the content architecture should not meet by itself. They include:

- tracking deadlines, milestones and staged deliverables under grants and contracts;

- estimating the time a group needs to retarget a rejected manuscript before the next suitable conference;

- preparing supporting documents and collecting signatures;

- paid services for formatting and compliance checking.

All of these are tasks of project management and work organisation, and we exclude them from the model. The architecture helps with them only indirectly: a venue profile as a metadata layer (R2) makes retargeting cheaper, and a record with explicit versions and derivations makes the progress of the work visible.

We also exclude the economics of the system. The participants noted that the user of such a system is rarely the one who pays for it, as with institutional journal subscriptions. This matters for adoption but not for the architecture.
