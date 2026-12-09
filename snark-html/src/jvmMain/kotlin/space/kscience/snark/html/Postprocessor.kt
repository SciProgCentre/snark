package space.kscience.snark.html

import kotlinx.html.*
import space.kscience.dataforge.meta.string
import space.kscience.dataforge.names.parseAsName
import space.kscience.snark.TextProcessor
import space.kscience.snark.html.language.resolveAssetRef
import java.net.URI

public class WebPageTextProcessor(private val page: PageContext) : TextProcessor {

    /**
     * A basic [TextProcessor] that replaces `${...}` expressions in text. The following expressions are recognised:
     * * `homeRef` resolves to [homeRef]
     * * `resolveRef("...")` -> [PageContext.resolveRef]
     * * `resolveAssetRef("...")` -> [PageContext.resolveAssetRef]
     * * `resolvePageRef("...")` -> [PageContext.resolvePageRef]
     * * `pageMeta.get("...")` -> [PageContext.pageMeta] get string method
     * Otherwise return unchanged string
     */
    override fun process(text: CharSequence): String = text.replace(functionRegex) { match ->
        when (match.groups["target"]?.value) {
            "homeRef" -> page.homeRef
            "resolveRef" -> {
                val refString = match.groups["name"]?.value ?: error("resolveRef requires a string (quoted) argument")
                page.resolveRef(refString)
            }

            "resolveAssetRef" -> {
                val refString = match.groups["name"]?.value
                    ?: error("resolveAssetRef requires a string (quoted) argument")
                page.resolveAssetRef(refString)
            }

            "resolvePageRef" -> {
                val refString = match.groups["name"]?.value
                    ?: error("resolvePageRef requires a string (quoted) argument")
                page.resolvePageRef(refString.parseAsName())
            }

            "pageMeta.get" -> {
                val nameString = match.groups["name"]?.value
                    ?: error("resolvePageRef requires a string (quoted) argument")
                page.pageMeta[nameString.parseAsName()].string ?: "@null"
            }

            "siteMeta.get" -> {
                val nameString = match.groups["name"]?.value
                    ?: error("resolvePageRef requires a string (quoted) argument")
                page.site.siteMeta[nameString.parseAsName()].string ?: "@null"
            }

            else -> match.value
        }
    }.replace(attributeRegex) { match ->
        val uri = URI(match.groups["uri"]!!.value)
        val path = uri.path.removePrefix("/")
        val snarkUrl = when (uri.authority) {
            "homeRef" -> page.homeRef
            "ref" -> page.resolveRef(path)
            "page" -> page.resolvePageRef(path.parseAsName())
            "pageMeta" -> page.pageMeta[path.parseAsName()].string ?: "@null"
            "siteMeta" -> page.site.siteMeta[path.parseAsName()].string ?: "@null"
            else -> match.value
        }
        snarkUrl
    }

    public companion object {
        internal val functionRegex = """\$\{(?<target>[\w.]*)(?:\((?:"|&quot;)(?<name>.*)(?:"|&quot;)\))?\}""".toRegex()
        // a link ends at a quote or a space, so each candidate of a `srcset` is a separate link
        private val attributeRegex = """(?<uri>snark://([^"'\s<>]*))""".toRegex()
    }
}

/**
 * Locator attributes by tag: links in them are resolved by the link processor of [Postprocessor].
 */
internal val LOCATOR_ATTRIBUTES: Map<String, Set<String>> = mapOf(
    "a" to setOf("href"), "area" to setOf("href"), "link" to setOf("href"),
    "img" to setOf("src", "srcset"), "script" to setOf("src"), "iframe" to setOf("src"),
    "source" to setOf("src", "srcset"), "audio" to setOf("src"), "video" to setOf("src", "poster"),
    "track" to setOf("src"), "embed" to setOf("src"), "form" to setOf("action"), "object" to setOf("data"),
)

/**
 * A view of [tag] in which `snark:` links and `${…}` templates in locator attributes are processed. Attributes are
 * read when the tag is written, so an attribute set in the block of the tag is processed too.
 */
private class LocatorTag(private val tag: Tag, private val linkProcessor: TextProcessor) : Tag by tag {
    private val locators = LOCATOR_ATTRIBUTES.getValue(tag.tagName)

    private fun process(key: String, value: String): String =
        if (key in locators && ("snark://" in value || "\${" in value)) linkProcessor.process(value) else value

    override val attributes: MutableMap<String, String>
        get() = tag.attributes.mapValuesTo(LinkedHashMap()) { (key, value) -> process(key, value) }

    override val attributesEntries: Collection<Map.Entry<String, String>> get() = attributes.entries
}

/**
 * A tag consumer wrapper that wraps existing [TagConsumer] and adds postprocessing.
 *
 */
public class Postprocessor<out R>(
    public val page: PageContext,
    private val consumer: TagConsumer<R>,
    private val textProcessor: TextProcessor,
    private val linkProcessor: TextProcessor = textProcessor,
) : TagConsumer<R> by consumer {

    // the views of open tags with locator attributes; later changes of a tag are passed on as changes of its view
    private val views = java.util.IdentityHashMap<Tag, Tag>()

    private fun viewOf(tag: Tag): Tag = views[tag] ?: tag

    override fun onTagStart(tag: Tag) {
        if (tag.tagName == "code") codeDepth++
        val view = if (tag.tagName in LOCATOR_ATTRIBUTES) LocatorTag(tag, linkProcessor).also { views[tag] = it } else tag
        consumer.onTagStart(view)
    }

    override fun onTagAttributeChange(tag: Tag, attribute: String, value: String?) {
        consumer.onTagAttributeChange(viewOf(tag), attribute, value)
    }

    override fun onTagEvent(tag: Tag, event: String, value: (kotlinx.html.org.w3c.dom.events.Event) -> Unit) {
        consumer.onTagEvent(viewOf(tag), event, value)
    }

    // text inside <code> (code blocks and inline code) is left as is
    private var codeDepth = 0

    override fun onTagEnd(tag: Tag) {
        if (tag.tagName == "code") codeDepth--
        consumer.onTagEnd(views.remove(tag) ?: tag)
    }

    /**
     * Text is HTML-escaped before processing, so a processor may insert markup (for example, numbered anchors).
     * Text without changes, and text inside `<code>`, is passed on unchanged.
     */
    override fun onTagContent(content: CharSequence) {
        if (codeDepth > 0) return consumer.onTagContent(content)
        val escaped = content.toString().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        val processed = textProcessor.process(escaped)
        if (processed == escaped) {
            consumer.onTagContent(content)
        } else {
            consumer.onTagContentUnsafe { +processed }
        }
    }

    override fun onTagContentUnsafe(block: Unsafe.() -> Unit) {
        val proxy = object : Unsafe {
            override fun String.unaryPlus() {
                consumer.onTagContentUnsafe {
                    textProcessor.process(this@unaryPlus).unaryPlus()
                }
            }
        }
        proxy.block()
    }
}

//TODO replace postprocessor with markdown render plugin?

/**
 * Applies [processor] to text rendered in [block] and [linkProcessor] to `snark:` links and `${…}` templates in locator
 * attributes (`href`, `src`, `srcset`, `poster`, `action`, `data` of the tags that have them).
 */
context(page: PageContext)
public fun FlowContent.postprocess(
    processor: TextProcessor = WebPageTextProcessor(page),
    linkProcessor: TextProcessor = processor,
    block: context(PageContext) FlowContent.() -> Unit,
) {
    val fc = object : FlowContent by this {
        override val consumer: TagConsumer<*> = Postprocessor(page, this@postprocess.consumer, processor, linkProcessor)
    }

    fc.block()
}