package space.kscience.snark.agents

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import space.kscience.dataforge.data.get
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.string
import space.kscience.dataforge.meta.toJson
import space.kscience.dataforge.names.parseAsName
import space.kscience.snark.html.document.DataDocumentFragment
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.DocumentFragment
import space.kscience.snark.html.document.ListDocumentFragment
import space.kscience.snark.html.document.Location
import space.kscience.snark.html.document.ResolvedDocument
import space.kscience.snark.html.document.Severity
import space.kscience.snark.math.DiagramPass
import java.security.MessageDigest
import space.kscience.snark.pkg.JournalProfile
import space.kscience.snark.pkg.ResearchPackage

/**
 * Address of a package version or, with a [key], of its node:
 * `snark://<journal>/<package-id>@<versionHash>#<key>`. The journal is the identifier of the [profile].
 */
public fun objectAddress(profile: JournalProfile, pkg: ResearchPackage, key: String? = null): String =
    "snark://${profile.id}/${pkg.descriptor.id}@${pkg.versionHash}" + (key?.let { "#$it" } ?: "")

/**
 * A link from a node to another node of the same object.
 *
 * A link is stored at the node that depends on its target: the document [ResearchObject.TRANSCLUDES] its fragments, a
 * labelled item is [ResearchObject.PART_OF] its fragment, a fragment [ResearchObject.REFERS_TO] items and
 * [ResearchObject.CITES] entries of the reference list, a node is [ResearchObject.DERIVED_FROM] what it was made
 * from, the document is [ResearchObject.LAYERED_BY] its layers of metadata, the stronger one first. The impact of an
 * edit follows the links backwards, the basis of a node follows them forwards.
 *
 * @param type [ResearchObject.REFERS_TO], [ResearchObject.CITES], [ResearchObject.PART_OF], [ResearchObject.TRANSCLUDES],
 * [ResearchObject.DERIVED_FROM] or [ResearchObject.LAYERED_BY]
 * @param target key of the node the link points to
 */
@Serializable
public data class ObjectLink(val type: String, val target: String)

/**
 * A node of a research object: the document, a fragment of the text, a labelled item, a drawn diagram, an artifact or
 * a declaration.
 *
 * @param address address of the node with the version hash, see [objectAddress]
 * @param type `document`, `fragment`, `section`, `figure`, `table`, `equation`, `listing`, `statement`, `reference`,
 * `diagram`, `artifact`, `declaration` or `layer`
 * @param key name of the node, unique in the object. A labelled item has the key of its label; other nodes have
 * the type as a prefix: `fragment/model.intro`, `diagram/8524db2f0f84288b` (the name of its file in
 * `figures/generated`), `artifact/1`, `declaration/conflicts`; the document is `document`
 * @param number number of a labelled item as shown to the reader
 * @param fragment data name of the fragment that defines a labelled item or holds the source of a diagram
 * @param hash `sha256:` of the content of the node; for now only a layer has it: the SHA-256 of its metadata as JSON
 * with sorted keys
 * @param kind what the node is as evidence, one of [ResearchObject.KIND_RANKS]: `observation`, `processed`, `claim`
 * or `surface`; null if the profile gives none
 */
@Serializable
public data class ObjectNode(
    val address: String,
    val type: String,
    val key: String,
    val number: String? = null,
    val fragment: String? = null,
    val links: List<ObjectLink> = emptyList(),
    val hash: String? = null,
    val kind: String? = null,
)

/**
 * The research object as a graph: a view computed from a package and its rendered document, not a store.
 *
 * @param nodes the document, fragments in document order, then labelled items and diagrams in document order,
 * artifacts, declarations and the layers of metadata
 * @param diagnostics problems of the graph, such as a link to an unknown node ([TARGET_UNKNOWN_CODE]); such a link
 * is left out
 */
public class ResearchObject(
    public val nodes: List<ObjectNode>,
    public val diagnostics: List<Diagnostic> = emptyList(),
) {
    private val byKey = nodes.associateBy { it.key }

    public operator fun get(key: String): ObjectNode? = byKey[key]

    public fun byType(type: String): List<ObjectNode> = nodes.filter { it.type == type }

    /** Nodes that refer to the node [key] or cite it. */
    public fun referencesTo(key: String): List<ObjectNode> =
        nodes.filter { node -> node.links.any { it.target == key && (it.type == REFERS_TO || it.type == CITES) } }

    public companion object {
        public const val REFERS_TO: String = "refers-to"
        public const val CITES: String = "cites"
        public const val PART_OF: String = "part-of"
        public const val TRANSCLUDES: String = "transcludes"
        public const val DERIVED_FROM: String = "derived-from"
        public const val LAYERED_BY: String = "layered-by"

        /** Type and key of the node of the document itself. */
        public const val DOCUMENT: String = "document"

        public const val FRAGMENT: String = "fragment"
        public const val STATEMENT: String = "statement"
        public const val REFERENCE: String = "reference"
        public const val ARTIFACT: String = "artifact"
        public const val DECLARATION: String = "declaration"
        public const val DIAGRAM: String = "diagram"
        public const val LAYER: String = "layer"

        /** The layer of the package manifest, `document.yaml`. */
        public const val DESCRIPTOR_LAYER: String = "layer/descriptor"

        /** The layer of the journal profile. */
        public const val PROFILE_LAYER: String = "layer/profile"

        /** Metadata key of a fragment with the keys of the nodes it is derived from: `derivedFrom: [artifact/1]`. */
        public const val DERIVED_FROM_KEY: String = "derivedFrom"

        /** Attribute of a labelled element (a figure) with the keys it is derived from, separated by spaces. */
        public const val DERIVED_FROM_ATTRIBUTE: String = "data-derived-from"

        /** Code of the diagnostic for a link to a node that the object does not have. */
        public const val TARGET_UNKNOWN_CODE: String = "graph.target.unknown"

        /** Kinds of nodes by rank: an edit of a node of a higher rank may change more of what the reader is told. */
        public val KIND_RANKS: Map<String, Int> = mapOf("observation" to 3, "processed" to 2, "claim" to 1, "surface" to 0)

        /** Metadata key of a fragment with its own kind: `kind: claim`. */
        public const val KIND_KEY: String = "kind"

        /** Code of the diagnostic for a node that the profile gives no kind. */
        public const val KIND_MISSING_CODE: String = "kind.missing"

        private val itemTypes = setOf("figure", "table", "equation", "listing", REFERENCE)

        /** Key of the fragment node for the data name [fragment]. */
        public fun fragmentKey(fragment: String): String = "$FRAGMENT/$fragment"

        /**
         * Node type of a label by its counter: a section level is `section`, `figure`, `table`, `equation`,
         * `listing` and `reference` are themselves, any other counter (`definition`, `proposition`) is `statement`.
         */
        public fun typeOf(counter: String): String = when {
            counter.startsWith("section") -> "section"
            counter in itemTypes -> counter
            else -> STATEMENT
        }

        /** `sha256:` of [meta] as JSON with the keys of every object sorted, so that the order of a file does not matter. */
        internal fun metaHash(meta: Meta): String {
            fun JsonElement.sorted(): JsonElement = when (this) {
                is JsonObject -> JsonObject(entries.sortedBy { it.key }.associate { it.key to it.value.sorted() })
                is JsonArray -> JsonArray(map { it.sorted() })
                else -> this
            }
            val bytes = meta.toJson().sorted().toString().toByteArray(Charsets.UTF_8)
            return "sha256:" + MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        }

        /**
         * [nodes] with their kinds by the section `kinds` of the profile: the metadata of a fragment, then the kind
         * of an artifact in the manifest (`byArtifactKind`), then `byType`; a node derived from an observation gets
         * `derivedFromData`, unless the fragment sets its kind; the rest get `default`. A node left without a kind is
         * reported to [diagnostics].
         */
        private fun withKinds(pkg: ResearchPackage, profile: JournalProfile, nodes: List<ObjectNode>, diagnostics: MutableList<Diagnostic>): List<ObjectNode> {
            val kinds = profile.meta["kinds"]
            fun known(kind: String?) = kind?.takeIf { it in KIND_RANKS }
            val own = nodes.associate { node ->
                node.key to when (node.type) {
                    FRAGMENT -> known(pkg.content[node.key.substringAfter('/').parseAsName()]?.meta?.get(KIND_KEY).string)
                    else -> null
                }
            }
            val base = nodes.associate { node ->
                val artifact = if (node.type == ARTIFACT) node.key.substringAfter('/').toIntOrNull()
                    ?.let { pkg.descriptor.artifacts.getOrNull(it - 1)?.kind } else null
                node.key to (own[node.key] ?: artifact?.let { known(kinds?.get("byArtifactKind")?.get(it).string) }
                    ?: known(kinds?.get("byType")?.get(node.type).string))
            }
            val fromData = known(kinds?.get("derivedFromData").string)
            val default = known(kinds?.get("default").string)
            return nodes.map { node ->
                val derived = fromData?.takeIf {
                    own[node.key] == null && node.links.any { it.type == DERIVED_FROM && base[it.target] == "observation" }
                }
                val kind = derived ?: base[node.key] ?: default
                if (kind == null) diagnostics += Diagnostic(
                    KIND_MISSING_CODE, Severity.INFO, "The node '${node.key}' has no kind.",
                    (node.fragment ?: node.key.takeIf { node.type == FRAGMENT }?.substringAfter('/'))?.let { Location(it) },
                    "Give the type ${node.type} a kind in `kinds.byType` of the profile, or `kinds.default`.",
                )
                node.copy(kind = kind)
            }
        }

        private fun List<DocumentFragment>.dataNames(): List<String> = flatMap {
            when (it) {
                is DataDocumentFragment -> listOf(it.name.toString())
                is ListDocumentFragment -> it.fragments.dataNames()
                else -> emptyList()
            }
        }

        /**
         * Builds the graph of [pkg] for the journal of [profile].
         *
         * @param document the package rendered from its root: the data name of the document directory is empty,
         * so fragment names are names in [ResearchPackage.content]
         */
        public fun build(pkg: ResearchPackage, profile: JournalProfile, document: ResolvedDocument): ResearchObject {
            fun node(type: String, key: String, number: String? = null, fragment: String? = null, links: List<ObjectLink>) =
                ObjectNode(objectAddress(profile, pkg, key), type, key, number, fragment, links)

            // the document transcludes the fragments of the manifest, in its order, and is layered by the manifest and
            // the profile, the stronger layer first
            val layers = listOf(DESCRIPTOR_LAYER to pkg.descriptor.meta, PROFILE_LAYER to profile.meta)
                .map { (key, meta) -> node(LAYER, key, links = emptyList()).copy(hash = metaHash(meta)) }
            val documentNode = node(
                DOCUMENT, DOCUMENT,
                links = pkg.document.fragments.dataNames().distinct().map { ObjectLink(TRANSCLUDES, fragmentKey(it)) } +
                        layers.map { ObjectLink(LAYERED_BY, it.key) },
            )
            val labels = document.labels.labels
            // fragments of the manifest, then the manifest itself if it defines or uses labels
            val fragmentNames = (pkg.document.fragments.dataNames() +
                    labels.values.map { it.fragment } + document.references.map { it.fragment }).distinct()

            val fragments = fragmentNames.map { name ->
                // a reference to an unknown label has no node to point to; it is a diagnostic of the document
                val links = document.references.filter { it.fragment == name }.mapNotNull { labels[it.key] }.distinct()
                    .map { ObjectLink(if (typeOf(it.counter) == REFERENCE) CITES else REFERS_TO, it.key) }
                // explicit links of the front matter
                val derived = pkg.content[name.parseAsName()]?.meta?.get(DERIVED_FROM_KEY)?.value?.list
                    ?.map { ObjectLink(DERIVED_FROM, it.string) }.orEmpty()
                node(FRAGMENT, fragmentKey(name), links = links + derived)
            }
            val items = labels.values.map { label ->
                val derived = document.ownerOf(label)?.attr(DERIVED_FROM_ATTRIBUTE).orEmpty()
                    .split(' ').filter { it.isNotBlank() }.map { ObjectLink(DERIVED_FROM, it) }
                node(
                    typeOf(label.counter), label.key, label.number, label.fragment,
                    listOf(ObjectLink(PART_OF, fragmentKey(label.fragment))) + derived
                )
            }
            // a drawn diagram is derived from the fragment with its source: the fragment of the nearest label before
            // it, as the diagram pass finds it; a diagram used twice is one node
            val diagrams = LinkedHashMap<String, ObjectNode>()
            var fragment: String? = null
            document.body.allElements.forEach { element ->
                labels[element.id()]?.let { fragment = it.fragment }
                val file = DiagramPass.diagramFile(element) ?: return@forEach
                val key = "$DIAGRAM/${file.substringAfterLast('/').substringBeforeLast('.')}"
                diagrams.getOrPut(key) {
                    node(DIAGRAM, key, fragment = fragment, links = listOfNotNull(fragment?.let { ObjectLink(DERIVED_FROM, fragmentKey(it)) }))
                }
            }
            val artifacts = pkg.descriptor.artifacts.indices.map { node(ARTIFACT, "$ARTIFACT/${it + 1}", links = emptyList()) }
            val declarations = (pkg.descriptor.declarations ?: Meta.EMPTY).items.keys.map { it.toString() }.sorted()
                .map { node(DECLARATION, "$DECLARATION/$it", links = emptyList()) }

            // a link to a node that does not exist is left out and reported
            val nodes = listOf(documentNode) + fragments + items + diagrams.values + artifacts + declarations + layers
            val keys = nodes.map { it.key }.toSet()
            val diagnostics = mutableListOf<Diagnostic>()
            val checked = nodes.map { node ->
                val (known, unknown) = node.links.partition { it.target in keys }
                unknown.forEach { link ->
                    diagnostics += Diagnostic(
                        TARGET_UNKNOWN_CODE, Severity.WARNING,
                        "The node '${node.key}' is ${link.type} '${link.target}', which is not a node of the object.",
                        (node.fragment ?: node.key.takeIf { node.type == FRAGMENT }?.substringAfter('/'))?.let { Location(it) },
                        "Correct the key: it is a key of a node such as `artifact/1`, `fragment/intro` or `fig-plot`.",
                    )
                }
                if (unknown.isEmpty()) node else node.copy(links = known)
            }
            return ResearchObject(withKinds(pkg, profile, checked, diagnostics), diagnostics)
        }
    }
}
