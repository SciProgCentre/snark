<!-- LLM generated code: converted from the manuscript SNARK_article_MDPI_EN_rev2.docx (R1-14 T2) -->

## ${section(1, "sec-formal-model-research")} Formal Model of the Research Record

### ${section(2, "sec-names-content-trees")} Names and Content Trees

Let Σ be a countable alphabet of *tokens*. A **name** is a finite sequence n = ⟨t₁, …, tₖ⟩ ∈ Σ\*. We write ε for the empty name, n·m for concatenation and \|n\| for length; n ≼ m means that n is a prefix of m (read: m lies in the subtree rooted at n). Let 𝒩 = Σ\*.

Let 𝒱 be a set of typed scalar values. A **metadata map** is a finite partial function μ: 𝒩 ⇀ 𝒱; we denote the set of all such functions by ℳ. Metadata are themselves addressed by names, so a configuration key can be a path (page.title, citation.style) rather than a flat string.

Let 𝒢(T) be the set of goals of type T: deferred computations that, when forced, yield a value in T or a failure; nothing requires that a goal ever be forced. In practice T is a top type, and the type of a leaf is given by a metadata key. The trees are typed nevertheless: an action maps 𝒟(T₁) to 𝒟(T₂) (Definition ${ref("def-action")}), and in SNARK a tree is a value of type DataTree\<T\> whose parameter is checked by the compiler (Section ${ref("sec-modules-dataforge-foundations")}); a top type is the case of a heterogeneous tree.

**${caption("definition", "def-content-tree")}** (Content tree). A content tree of type T is a pair D = (δ, β). Here δ: 𝒩 ⇀ ℳ × 𝒢(T) is a finite partial function that assigns to each leaf name a metadata map and a goal, and β: 𝒩 ⇀ ℳ assigns metadata to branch names; dom(β) is prefix-closed and contains every proper prefix of every element of dom(δ). We denote by 𝒟(T) the set of content trees of type T and by N = \|dom(δ)\| the number of leaves.

Directories and files map to branches and leaves, but synthetic nodes with no file on disk—an index, a feed, a summary table—are also elements of dom(δ); hence intermediate and negative results and interpretations are nodes of the same tree as the text of the paper (R1).

### ${section(2, "sec-lamination-algebra-layered")} Lamination: An Algebra of Layered Metadata

**${caption("definition", "def-lamination")}** (Lamination). Define ⊕: ℳ × ℳ → ℳ by (μ₁ ⊕ μ₂)(n) = μ₁(n) if n ∈ dom(μ₁); μ₂(n) if n ∈ dom(μ₂) \\ dom(μ₁); and undefined otherwise. The left operand takes precedence.

**${caption("proposition", "prop-lamination-band")}** (Lamination is a left-regular band). (ℳ, ⊕) is a monoid with identity ∅ which, for all μ, ν, ρ ∈ ℳ, satisfies: (1) idempotence, μ ⊕ μ = μ; (2) associativity, (μ ⊕ ν) ⊕ ρ = μ ⊕ (ν ⊕ ρ); (3) left regularity, μ ⊕ ν ⊕ μ = μ ⊕ ν. The operation is not commutative.

**Proof of Proposition ${ref("prop-lamination-band")}.** (1) and (2) follow by case analysis on Definition ${ref("def-lamination")}. For (3): if n ∈ dom(μ), both sides give μ(n); if n ∈ dom(ν) \\ dom(μ), both give ν(n); otherwise both are undefined. The empty function is a two-sided identity; non-commutativity is shown by μ = {a ↦ 1} and ν = {a ↦ 2}. □

This is the functional override of the Z notation ${cite("spivey1992")} with left-operand precedence, and bands satisfying (3) are called left-regular ${cite("brown2000")}. Hence a stack of layers can be flattened once into a single μ, the result depends on the order of the layers but not on their grouping, and lamination is safe to expose as a public API (application programming interface).

**Flat and tree-shaped metadata.** Definition ${ref("def-lamination")} merges leaf-wise over full names; a node-wise merge, in which the subtree of the upper layer replaces the whole subtree beneath it, would lose page.author when page.author is in the site layer and page.title in the page layer. The kind of operation in the implementation is therefore a proof obligation (Section ${ref("sec-modules-dataforge-foundations")}).

<figure>
<img src="${documentRef("figures/lamination.png")}" alt="Lamination of four layers: the item's front matter, the directory defaults, the site layer and the venue profile">
<figcaption>

**${caption("figure", "fig-lamination")}.** Lamination of four layers: the item's front matter, the directory defaults, the site layer and the venue profile. The merge is leaf-wise over full names, so a key set only in a lower layer is preserved. (a) Placed last, the venue profile supplies defaults that every layer above it overrides. (b) Placed first, it imposes its values: global numbering replaces the per-page numbering of the site layer.

</figcaption>
</figure>

**${caption("definition", "def-effective-meta")}** (Effective metadata). Let D = (δ, β) be a content tree, n ∈ dom(δ) a leaf with δ(n) = (μₙ, gₙ), and μₓ the ambient metadata (the site and venue layers). The effective metadata of n are μ̂(n) = μₙ ⊕ β(pₖ₋₁) ⊕ β(pₖ₋₂) ⊕ ⋯ ⊕ β(ε) ⊕ μₓ, where ε = p₀ ≺ p₁ ≺ ⋯ ≺ pₖ₋₁ ≺ n enumerates the proper prefixes of n in dom(β).

By Proposition ${ref("prop-lamination-band")}, this expression is unambiguous and is computed in O(\|n\|) lamination steps. By left regularity, the result is stable under repeated lamination on the right (below) with any ancestor layer: μ̂(n) ⊕ β(p) = μ̂(n).

**Venue profiles as layers.** The requirements of a venue (citation style, abstract length, section order) form a layer μᵥ, so retargeting (P6) changes an ambient layer rather than the source. Placed last in μₓ, the profile supplies defaults that the author can override; placed first, as μᵥ ⊕ μ̂(n), it imposes mandatory rules. SNARK does not impose rules by placement: the journal profile is laminated last, and its mandatory rules are verified by checks (Section ${ref("sec-packages-journal-profiles")}), so a profile cannot silently override a processing parameter.

### ${section(2, "sec-actions-derivation-graph")} Actions and the Derivation Graph

**${caption("definition", "def-action")}** (Action). An action is a map A: 𝒟(T₁) × ℳ → 𝒟(T₂) whose second argument is a configuration. An action is pointwise if there exist an **injective** name map ν: 𝒩 ⇀ 𝒩 and a kernel f: ℳ × T₁ → T₂ such that A(D, c) has the leaf set ν(dom(δ)) and, for every n, the goal at ν(n) evaluates to f(μ̂(n) ⊕ c, force(gₙ)).

Injectivity of ν is a hypothesis: otherwise one output name would require two goals; the composition of pointwise actions is pointwise. Non-pointwise actions—folds and joins of subtrees—express aggregates: an index, a bibliography, a summary table. The metadata of an item take precedence over the configuration of an action: data override the transformation, as in DataForge ${cite("nozik2018")}.

**${caption("definition", "def-derivation-graph")}** (Derivation graph). Let D be the tree of the whole record: the source nodes together with the outputs of every action. Vertices are staged names (n, s), where s is a processing stage: the output of a name-preserving action is a new vertex (n, s′) that differs from its input (n, s) only by the stage, so a pipeline from raw bytes to a parsed and a rendered node under one name contributes three vertices and no cycle. We write n for (n, s) where the stage is clear from context. The derivation graph of D, G(D) = (V, E), has the vertex set V of staged names (n, s) with n ∈ dom(δ) ∪ dom(β), extended by the vertices of the external layers (the site layer and the venue profile of Definition ${ref("def-effective-meta")}), and edges of three kinds: (i) a **data edge** m → n if the kernel that produced the goal at n consumed the value at m; (ii) a **lamination edge** p → n if p ∈ dom(β) and p ≺ n, that is, if β(p) enters μ̂(n) by Definition ${ref("def-effective-meta")}, and also from the vertex of an external layer to every leaf; (iii) a **transclusion edge** m → n if the fragment at n embeds the rendered value of m. A reference from n to m—a link that names m in order to point to it—is not an edge.

Excluding references is the point of the definition: a change to m does not change the value of an n that refers to it (at most its locator changes, which is a property of the topology, Section ${ref("sec-latebound-rendering-topology")}), whereas transclusion copies the content of m into n. If every hyperlink were a dependency, the graph would be useless for the questions of Section ${ref("sec-impact-explanation-classification")}; only late binding makes it possible to separate the two cases.

**${caption("assumption", "asm-acyclicity")}** (Acyclicity). G(D) is acyclic.

For data and lamination edges, acyclicity holds by construction; for transclusions it is a requirement, and an implementation must detect transclusion cycles; references may form cycles freely.

For a set of vertices X, we write ↑X for the set of vertices reachable from X and ↓X for the set of vertices from which X is reachable; both include X. ↑X is the *forward closure* of X (everything X can affect), and ↓X is its *backward closure* (everything X depends on).

### ${section(2, "sec-evaluation-determinism-incremental")} Evaluation: Determinism and Incremental Correctness

**${caption("definition", "def-cache-key")}** (Cache key). Let H be a collision-resistant hash function and h a content hash on byte sequences. For a leaf n produced by a kernel f from inputs I(n), κ(n) = H(ver ‖ enc(μ̂(n)) ‖ h(I(n)) ‖ id(f)), where ver is the tuple of versions of the framework, its plugins and every external tool that a kernel invokes (such as Pandoc or the template engine) and enc is a canonical encoding of metadata.

The input hash h(I(n)) invalidates a file changed without a change to its metadata, and ver makes the cache hermetic, as in Nix ${cite("dolstra2004")} and Bazel ${cite("bazel2024")}; for a derived node, I(n) consists of the values of its predecessors, and the keys are found by a pass in topological order.

**Key granularity.** Encoding the whole μ̂(n) is sound but coarse. An edit of the site layer changes κ at every leaf where the changed key is not shadowed by a lower layer, including observations and processed results that never read it, so Aff contains almost every leaf even when no value changes (Corollary ${ref("cor-revision-invariants")}). A finer key replaces enc(μ̂(n)) by the encoding of the keys that f actually read, recorded during evaluation as build systems with dynamic dependencies do ${cite("mokhov2020")}. Proposition ${ref("prop-determinism")} holds for this key unchanged, because for a pure kernel the keys it reads are determined by the values it has read; Aff then excludes the vertices that do not read the edited key. The same read sets are needed to check condition (ii) of Definition ${ref("def-vertex-kinds")}.

**${caption("proposition", "prop-determinism")}** (Determinism and incremental correctness). Suppose that (i) all kernels are pure, (ii) H and h have no collisions on the inputs that occur and (iii) Assumption ${ref("asm-acyclicity")} holds. Then the following hold. (a) Determinism. Evaluating any set of goals yields values that do not depend on the scheduling order or on which other goals were evaluated; a failure determined by the inputs counts as the value of its goal, whereas resource failures, such as a timeout or exhausted memory, abort the evaluation and are outside the proposition. (b) Correctness. Let D′ be obtained from D by an edit, and let Aff = {n : κ′(n) ≠ κ(n)}. Re-evaluating exactly the goals in Aff, while reusing cached values at all other nodes, yields a tree equal node by node to evaluating D′ from scratch. (c) Cost. Finding Aff requires recomputing μ̂ and κ for every leaf. Computing the keys takes O(N · d · \|μ\|) lamination work for tree depth d and average metadata size \|μ\|, plus hashing of the inputs, linear in their total size; re-evaluation takes Θ(k) kernel calls, where k = \|Aff\|.

**Proof of Proposition ${ref("prop-determinism")} (sketch).** (a) Goals are pure and the graph is acyclic, so evaluation is confluent, and memoisation preserves values. (b) The key κ determines the kernel, its configuration and its inputs; if κ′(n) = κ(n), the absence of collisions and purity give the same value, and the nodes in Aff are recomputed. (c) Each μ̂(n) costs O(\|n\|) lamination steps (Definition ${ref("def-effective-meta")}). □

Part (c) refines a common claim: a build with cache keys costs not Θ(k), because the traversal that finds Aff remains, but not Θ(N) parses and renderings either; a kernel that reads the clock or the network silently violates hypothesis (i). So does an external tool whose version is missing from ver.

### ${section(2, "sec-impact-explanation-classification")} Impact, Explanation and Classification of Revisions

The derivation graph and purity reduce three questions from Section ${ref("sec-capabilities")}—what a change affects (P7), why a result changed (P2, P5) and what kind of version a new one is (P7)—to questions about closures.

**${caption("proposition", "prop-impact")}** (Impact and explanation). Suppose that hypotheses (i)–(iii) of Proposition ${ref("prop-determinism")} hold and the toolchain is unchanged. Let D′ be obtained from D by an edit, and let Δ ⊆ V be the set of vertices whose own inputs or own metadata the edit changed: for a leaf, its source bytes or μₙ; for a branch, β(p); for an external layer, its content. Then the following hold. (a) Impact. Every vertex whose value differs between D and D′ lies in ↑Δ; in particular, Aff ⊆ ↑Δ for the set Aff of Proposition ${ref("prop-determinism")}. (b) Explanation. If the value at n differs between D and D′, then ↓n ∩ Δ ≠ ∅: some changed vertex lies on a derivation path leading into n. (c) Tightness. ↑Δ is the smallest set that can be computed from G and Δ alone and is guaranteed to contain every changed vertex: for every v ∈ ↑Δ there exist a tree, an edit with the same Δ and pure kernels consistent with G under which v changes.

**Proof of Proposition ${ref("prop-impact")}.** (a) By induction on the topological order of G: if n ∉ ↑Δ, then n ∉ Δ, and the predecessors of n do not lie in ↑Δ and, by the induction hypothesis, are unchanged; hence the kernel of n receives the same inputs, metadata and embedded values, by purity yields the same value, and κ′(n) = κ(n). (b) is the contrapositive of (a). (c) Take a path from u ∈ Δ to v on which every kernel copies the value of its predecessor verbatim into its output. □

Part (a) tells the reader of a new version that it suffices to recheck ↑Δ; part (b) explains a change in a result by the set ↓n ∩ Δ and the paths into n; and part (c) shows that this bound cannot be improved without comparing values, that is, without *early cut-off* ${cite("mokhov2020")}. Tightness concerns what can be known from G alone: for the kernels of a real record, ↑Δ may contain many vertices whose values do not change, and Section ${ref("sec-recomputation")} compares the two sets.

To classify revisions, one needs to know what content each vertex holds. Problem P5 distinguishes objective and subjective content; adding the distinction between content and its presentation yields four kinds.

**${caption("definition", "def-vertex-kinds")}** (Vertex kinds). A kind assignment assigns to each vertex one of four kinds, k: V → {O, P, C, S}: **observation** (O: recorded data not derived within the record), **processed** result (P: obtained from other vertices by a kernel that requires no authorial judgement), **claim** (C: authored content—an interpretation, attribution, hypothesis or argument) or **surface** (S: presentation—layout, styling, rendering of other vertices for a venue). Let r(O) = 3, r(P) = 2, r(C) = 1 and r(S) = 0. The assignment is well formed if (i) r(k(u)) ≥ r(k(v)) for every data or transclusion edge u → v of G and (ii) the kernel that produces a vertex v reads from the effective metadata only keys set by layers of rank at least r(k(v)). Layers are vertices too (Definition ${ref("def-derivation-graph")}), so the kind assignment covers branch vertices and external layers, and the rank of a layer is the rank of its vertex; the front matter μₙ of a vertex n belongs to n itself and has rank r(k(n)).

Well-formedness encodes the direction of evidence—from observations to processing, claims and presentation, but not back—so a fit whose model was chosen on the strength of a hypothesis is itself a claim, and the kernels of observations and processing read no keys of the styling layer. A kind is an ordinary metadata key. Condition (i) is checked on G (Figure ${ref("fig-derivation-graph")}); condition (ii) needs, in addition, the set of keys that each kernel reads, which the build records together with the cache key (Section ${ref("sec-evaluation-determinism-incremental")}).

**${caption("definition", "def-revision-class")}** (Revision class). For an edit with change set Δ, the revision class is cls(Δ) = max{r(k(v)) : v ∈ Δ}. The four classes are called **surface** (0), **interpretive** (1), **computational** (2) and **empirical** (3). The affected claims of the edit are the set ↑Δ ∩ k⁻¹(C).

**${caption("corollary", "cor-revision-invariants")}** (Invariants of a revision class). Under the hypotheses of Proposition ${ref("prop-impact")} and a kind assignment that is well formed in both D and D′: (a) cls(Δ₁ ∪ Δ₂) = max(cls(Δ₁), cls(Δ₂)); (b) every vertex v with r(k(v)) \> cls(Δ) has the same value in D and D′. In particular, an interpretive revision changes no observation and no processed result; a computational revision changes no observation; and a surface revision changes the presentation of the record and nothing else.

**Proof of Corollary ${ref("cor-revision-invariants")}.** (a) follows from the definition of the maximum. (b) By induction on the topological order of G: if r(k(v)) \> cls(Δ), then v ∉ Δ; its predecessors have rank at least r(k(v)) (condition (i)) and are unchanged, and the keys it reads are set by layers of rank at least r(k(v)) (condition (ii)), which do not lie in Δ; by purity, v does not change. □

Correcting a typo in the discussion is an interpretive revision, a corrected calibration script is a computational one, and a repeated radiocarbon measurement is an empirical one (Figure ${ref("fig-derivation-graph")}). The class indicates where a change occurs, not how significant it is; but a revision described as minor cannot silently change the evidence on which the conclusions rest. Well-formedness must therefore be checked after every edit: a venue profile placed first (Section ${ref("sec-lamination-algebra-layered")}) that starts to set a key read by a processing kernel makes the assignment ill-formed in D′, and the edit is then reported as a violation rather than classified as a surface revision.

<figure>
<img src="${documentRef("figures/derivation-graph.png")}" alt="Derivation graph of the excavation record, laid out by vertex kind">
<figcaption>

**${caption("figure", "fig-derivation-graph")}.** Derivation graph of the excavation record, laid out by vertex kind. For the re-measured sample (Δ), ↑Δ is shaded: the date estimate, both claims, the report section and the slides; the edit is empirical. The porosity analysis is guaranteed not to change; the report's citation of the typology is a reference, not an edge. Solid arrows are data and transclusion edges; the dashed arrow is a reference.

</figcaption>
</figure>

**${caption("definition", "def-agents")}** (Agents and authored claims). Every vertex v may carry in its metadata a set of agents A(v): those who recorded an observation, wrote or ran a kernel, or authored a claim. A claim vertex n additionally carries a status s(n) ∈ {open, supported, refuted, withdrawn}. The evidential basis of n is ↓n \\ {n}, and its contributors are contrib(n) = ⋃ {A(v) : v ∈ ↓<sub>DT</sub>n}, where ↓<sub>DT</sub>n is the backward closure of n along data and transclusion edges only: the author of a styling layer does not become a contributor to every claim.

A hypothesis is an ordinary vertex whose status changes; resolving it is an interpretive revision that flags the claims ↑{n} ∩ k⁻¹(C) for re-examination. The contributors to a claim (P8) are read from the record; the graph gives no weights, so it does not settle the order of authors, and CRediT roles ${cite("brand2015")} remain a human statement. In SNARK, an append-only event log records every operation with its actor and the kind of actor (human, agent or service), and a claim event names the nodes it is about and its evidence (Section ${ref("sec-packages-journal-profiles")}).

### ${section(2, "sec-latebound-rendering-topology")} Late-Bound Rendering and Topology Independence

**${caption("definition", "def-topology")}** (Deployment topology). A deployment topology is a map τ: 𝒩 × 𝒩 ⇀ ℒ, where ℒ is a set of locators. It assigns to a source name p (the page being emitted) and a target name n the locator in ℒ—a relative or absolute path, a URL or a section number—by which p refers to n, and for each p the map τ(p, ·) is injective on its domain. A topology is absolute if τ(p, n) does not depend on p.

A relative path such as ../results.html depends on the emitting page; an absolute URL does not. External links are outside the model. A node rendered inside another page, such as a figure, is addressed by the locator of that page together with an anchor (results.html#fig-2), so anchors are locators like any other.

**${caption("definition", "def-fragment")}** (Fragment; locator position). Fragments are given by the grammar φ ::= text(s) \| elem(t, a, φ₁ ⋯ φⱼ) \| link(t, a, n, φ₁ ⋯ φⱼ) \| loc(n) \| val(q) \| ctr(c), where s is a literal string, t a tag, a a set of literal attributes, n a name, q a metadata name and c a counter name. A rendering context supplies a source name p, a topology τ, a metadata map μ and a counter state χ. Rendering ⟦φ⟧ is defined by structural recursion. text and elem render literally. link renders an element with tag t and attributes a, plus a locator attribute (such as href or src) whose value is τ(p, n). loc(n) renders the text τ(p, n). val(q) renders μ(q), and ctr(c) renders χ(c). The locator positions of an output are the values of its locator attributes, however they were produced, and the text produced by loc. A fragment is locator-clean if no literal attribute set a contains a locator attribute. A parse function is late-binding if it maps source bytes to a fragment rather than to rendered output.

An eager parser emits \<a href="../results/index.html"\>, with the topology already chosen; a late-binding parser emits link(a, ∅, results, …). The definition is syntactic: a URL emitted as text or through val does not count as a locator position.

**${caption("definition", "def-counter-equivalence")}** (Counter equivalence). Rendering contexts c₁ and c₂ are counter-equivalent if, for every source name p, they supply the same counter state—that is, if the assignment of numbers is determined by a traversal order that is a property of the content tree and not of the delivery mode.

**${caption("definition", "def-coherence")}** (Coherence). A delivery mode materialises each page p at a location λ(p). The mode is coherent with a topology τ if, for every pair of pages p and n, following the locator τ(p, n) from λ(p) reaches λ(n).

**${caption("proposition", "prop-topology-independence")}** (Topology independence and link integrity). Let D be a content tree of locator-clean fragments. Let c₁ and c₂ be counter-equivalent rendering contexts that agree on everything except their topologies τ₁ and τ₂, which have the same domain, containing every name referenced in D. Then: (a) for every page p, every locator position in ⟦φₚ⟧c₂ holds a value from the image of τ₂(p, ·), and ⟦φₚ⟧c₁ = σₚ(⟦φₚ⟧c₂), where σₚ = τ₁(p, ·) ∘ τ₂(p, ·)⁻¹ is applied at locator positions and acts as the identity elsewhere; (b) if a delivery mode is coherent with τᵢ, every locator in its output under cᵢ reaches the page it names.

**Proof of Proposition ${ref("prop-topology-independence")}.** (a) By structural induction on φ: the output of text and elem does not depend on the context and contains no locator positions; for link and loc, the locator positions hold τ₁(p, n) = σₚ(τ₂(p, n)) and τ₂(p, n), which is well defined because τ₂(p, ·) is injective; val and ctr agree by hypothesis and by Definition ${ref("def-counter-equivalence")}. (b) The locator τᵢ(p, n) reaches λ(n) by Definition ${ref("def-coherence")}. □

Part (a) turns “links are bound late” into a condition that can be checked by the type of a fragment (Proposition ${ref("prop-parametricity")}) or by a test, and part (b) is an acceptance criterion for a deployment. The two failures are independent: a fragment with a literal href violates (a), while a topology that assigns the root page \<base\>/.html when the file is index.html satisfies (a) but violates (b); checking SNARK's code against the model did find failures of the second kind (Section ${ref("sec-topologies-static-requesttime")}). Because the definition of a locator position is syntactic, a locator written as text or through val escapes part (a); a test of a deployment should therefore also search the output for locator-like strings outside locator positions.

**Topology independence by typing.** Locator-cleanliness is a syntactic condition on the division into fragments. In a system where fragments are arbitrary programs, it is a convention that the code must observe. It becomes a theorem if the fragment type does not let a fragment construct a locator at all. Parameterise the output type by the type of locators as Out(L): a functor whose map Out(f) applies f at locator positions and is the identity elsewhere. Let a fragment be a polymorphic function φ: ∀L. Ctx(L) → Out(L), where Ctx(L) contains the topology τ: 𝒩 × 𝒩 ⇀ L and components that do not mention L.

**${caption("proposition", "prop-parametricity")}** (Topology independence). Let φ be parametric in L, and let the rendering of a page p consult the topology only through τ(p, ·). Then (a) for every f: L → L′ and every context c, Out(f)(φ<sub>L</sub>(c)) = φ<sub>L′</sub>(c\[τ ↦ f ∘ τ\]). (b) Let π(p, n) = n, and let Nₚ = φ<sub>𝒩</sub>(c\[τ ↦ π\]) be the rendering of page p in name space, where every locator is replaced by the name it denotes. Then every rendering of p satisfies φ<sub>L</sub>(c) = Out(τ(p, ·))(Nₚ). (c) Consequently, Proposition ${ref("prop-topology-independence")}(a) holds for any two topologies without the hypothesis of locator-cleanliness.

**Proof of Proposition ${ref("prop-parametricity")}.** (a) is the free theorem of the type of φ ${cite("reynolds1983", "wadler1989")}: a function polymorphic in L can obtain values of type L only from its argument and therefore commutes with any map applied to them. For (b), take L = 𝒩, τ = π and f = τ(p, ·) in (a), relying on the second condition. For (c): φ<sub>L</sub>(c₁) = Out(τ₁(p, ·))(Nₚ) = Out(σₚ)(Out(τ₂(p, ·))(Nₚ)) = Out(σₚ)(φ<sub>L</sub>(c₂)) by the functoriality of Out and the injectivity of τ₂(p, ·). □

The condition “no fragment constructs a locator itself” thus coincides with the parametricity of the fragment in the locator type, and the name-space rendering Nₚ is the topology-free object of which every deployment is an image. The caveats are the usual ones: a language without run-time type inspection and without universal equality ${cite("wadler1989")}. SNARK's fragments are not polymorphic in L (locators are strings), so for SNARK the guarantee is the conventional one (Proposition ${ref("prop-topology-independence")}). Making the fragments polymorphic would not by itself turn the guarantee into a theorem in Kotlin, which has run-time type tests, reified type parameters and equality on every object; a practical approximation is an opaque locator type without a public constructor, together with a static check that rejects string literals in locator attributes.

**Why counter equivalence is a hypothesis.** In request-time rendering, a handler renders *one* page and does not traverse the whole tree, so without global counter state materialised in advance the counters cannot be assumed equal; an implementation must state whether it satisfies Definition ${ref("def-counter-equivalence")}.

**${caption("corollary", "cor-one-parse")}** (One parse, many renderings). A content tree parsed once can be rendered in any two topologies of the same output type—for example, as a static file tree and as a route table that renders on request—without re-parsing and without a second source representation. Under the hypotheses of Proposition ${ref("prop-topology-independence")}, the results agree on everything except locators, and the links of each deployment work wherever that deployment is coherent.

A linear print document is a different output type, and extending the result to different output types remains open.

Proposition ${ref("prop-parametricity")} also yields a test oracle: both renderings, mapped back into name space, must give the same Nₚ; this is a metamorphic relation ${cite("chen2018", "segura2016")} that requires no expected output.
