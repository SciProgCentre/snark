package space.kscience.snark.cite

import space.kscience.dataforge.context.AbstractPlugin
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.PluginFactory
import space.kscience.dataforge.context.PluginTag
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.names.Name
import space.kscience.dataforge.names.asName
import space.kscience.snark.html.document.DocumentPass
import space.kscience.snark.html.document.TemplateFunction
import space.kscience.snark.html.document.TemplateFunctionProvider

/**
 * Template functions for citations. They write empty markers; the citation pass fills them when the whole document
 * is rendered and the order of the citations is known:
 *
 * - `${cite("peng2011")}`, `${cite("peng2011", "baker2016")}` — a citation of one or several sources;
 * - `${citeAt("peng2011", "с. 12")}` — a citation with the place in the source;
 * - `${bibliography()}` — the place of the reference list.
 */
public object CiteFunctions : TemplateFunctionProvider {
    public const val CITE_CLASS: String = "snark-cite"
    public const val BIBLIOGRAPHY_CLASS: String = "snark-bibliography"
    public const val KEYS_ATTRIBUTE: String = "data-keys"
    public const val LOCATOR_ATTRIBUTE: String = "data-locator"

    /** The fragment that cites: the citation pass reports problems with it and removes the attribute. */
    public const val FRAGMENT_ATTRIBUTE: String = "data-fragment"

    private fun String.attribute(): String =
        replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;")

    private fun marker(fragment: String, keys: List<String>, locator: String? = null): String {
        // a key is one word; keys are separated by spaces in the attribute
        val list = keys.flatMap { it.split(Regex("""\s+""")) }.filter { it.isNotEmpty() }.joinToString(" ")
        val locatorAttribute = locator?.takeIf { it.isNotBlank() }?.let { " $LOCATOR_ATTRIBUTE=\"${it.attribute()}\"" } ?: ""
        return "<span class=\"$CITE_CLASS\" $KEYS_ATTRIBUTE=\"${list.attribute()}\"$locatorAttribute " +
                "$FRAGMENT_ATTRIBUTE=\"${fragment.attribute()}\"></span>"
    }

    override val functions: Map<String, TemplateFunction> = mapOf(
        "cite" to TemplateFunction { keys, fragment -> marker(fragment, keys) },
        "citeAt" to TemplateFunction { arguments, fragment -> marker(fragment, arguments.take(1), arguments.getOrNull(1)) },
        "bibliography" to TemplateFunction { _, fragment ->
            "<section class=\"$BIBLIOGRAPHY_CLASS\" $FRAGMENT_ATTRIBUTE=\"${fragment.attribute()}\"></section>"
        },
    )
}

/**
 * Citations in documents: adds the template functions of [CiteFunctions] and a [CitePass] configured by the
 * metadata of each document to the documents of the context.
 */
public class SnarkCite : AbstractPlugin() {
    override val tag: PluginTag get() = Companion.tag

    override fun content(target: String): Map<Name, Any> = when (target) {
        TemplateFunctionProvider.DF_TYPE -> mapOf("cite".asName() to CiteFunctions)
        // the pass takes the bibliography, the style and the locale from the metadata of each document
        DocumentPass.DF_TYPE -> mapOf("cite".asName() to CitePass())
        else -> super.content(target)
    }

    public companion object : PluginFactory<SnarkCite> {
        override val tag: PluginTag = PluginTag("snark.cite")
        override fun build(context: Context, meta: Meta): SnarkCite = SnarkCite()
    }
}
