package space.kscience.snark.agents

import kotlinx.serialization.Serializable
import space.kscience.dataforge.meta.Meta
import space.kscience.snark.html.document.DataDocumentFragment
import space.kscience.snark.html.document.DocumentFragment
import space.kscience.snark.html.document.ListDocumentFragment
import space.kscience.snark.html.document.ResolvedDocument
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
 * [ResearchObject.CITES] entries of the reference list.
 *
 * @param type [ResearchObject.REFERS_TO], [ResearchObject.CITES], [ResearchObject.PART_OF] or [ResearchObject.TRANSCLUDES]
 * @param target key of the node the link points to
 */
@Serializable
public data class ObjectLink(val type: String, val target: String)

/**
 * A node of a research object: the document, a fragment of the text, a labelled item, an artifact or a declaration.
 *
 * @param address address of the node with the version hash, see [objectAddress]
 * @param type `document`, `fragment`, `section`, `figure`, `table`, `equation`, `listing`, `statement`, `reference`,
 * `artifact` or `declaration`
 * @param key name of the node, unique in the object. A labelled item has the key of its label; other nodes have
 * the type as a prefix: `fragment/model.intro`, `artifact/1`, `declaration/conflicts`; the document is `document`
 * @param number number of a labelled item as shown to the reader
 * @param fragment data name of the fragment that defines a labelled item
 */
@Serializable
public data class ObjectNode(
    val address: String,
    val type: String,
    val key: String,
    val number: String? = null,
    val fragment: String? = null,
    val links: List<ObjectLink> = emptyList(),
)

/**
 * The research object as a graph: a view computed from a package and its rendered document, not a store.
 *
 * @param nodes the document, fragments in document order, then labelled items in document order, artifacts and
 * declarations
 */
public class ResearchObject(public val nodes: List<ObjectNode>) {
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

        /** Type and key of the node of the document itself. */
        public const val DOCUMENT: String = "document"

        public const val FRAGMENT: String = "fragment"
        public const val STATEMENT: String = "statement"
        public const val REFERENCE: String = "reference"
        public const val ARTIFACT: String = "artifact"
        public const val DECLARATION: String = "declaration"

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

            // the document transcludes the fragments of the manifest, in its order
            val documentNode = node(
                DOCUMENT, DOCUMENT,
                links = pkg.document.fragments.dataNames().distinct().map { ObjectLink(TRANSCLUDES, fragmentKey(it)) },
            )
            val labels = document.labels.labels
            // fragments of the manifest, then the manifest itself if it defines or uses labels
            val fragmentNames = (pkg.document.fragments.dataNames() +
                    labels.values.map { it.fragment } + document.references.map { it.fragment }).distinct()

            val fragments = fragmentNames.map { name ->
                // a reference to an unknown label has no node to point to; it is a diagnostic of the document
                val links = document.references.filter { it.fragment == name }.mapNotNull { labels[it.key] }.distinct()
                    .map { ObjectLink(if (typeOf(it.counter) == REFERENCE) CITES else REFERS_TO, it.key) }
                node(FRAGMENT, fragmentKey(name), links = links)
            }
            val items = labels.values.map { label ->
                node(
                    typeOf(label.counter), label.key, label.number, label.fragment,
                    listOf(ObjectLink(PART_OF, fragmentKey(label.fragment)))
                )
            }
            val artifacts = pkg.descriptor.artifacts.indices.map { node(ARTIFACT, "$ARTIFACT/${it + 1}", links = emptyList()) }
            val declarations = (pkg.descriptor.declarations ?: Meta.EMPTY).items.keys.map { it.toString() }.sorted()
                .map { node(DECLARATION, "$DECLARATION/$it", links = emptyList()) }

            return ResearchObject(listOf(documentNode) + fragments + items + artifacts + declarations)
        }
    }
}
