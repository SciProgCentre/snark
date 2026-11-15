package space.kscience.snark.html.document

import freemarker.template.*
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.ContextAware
import space.kscience.dataforge.context.gather
import space.kscience.dataforge.misc.DfType
import space.kscience.dataforge.meta.Laminate
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.int
import space.kscience.dataforge.meta.string
import space.kscience.dataforge.meta.toMap
import space.kscience.dataforge.names.*
import space.kscience.snark.TextProcessor
import space.kscience.snark.html.PageContext
import space.kscience.snark.html.homeRef
import space.kscience.snark.html.toWebPath
import java.io.StringReader
import java.io.StringWriter

/**
 * A function of document templates: it gets the arguments as strings and the data name of the fragment that calls
 * it, and returns the HTML to insert.
 */
public fun interface TemplateFunction {
    public fun call(arguments: List<String>, fragment: String): String
}

/**
 * Adds functions to document templates. A module provides it through a context plugin as content of type
 * [DF_TYPE], so `snark-documents` does not depend on that module. A function can't replace a built-in one
 * (`label`, `ref`, `section` and others).
 */
@DfType(TemplateFunctionProvider.DF_TYPE)
public interface TemplateFunctionProvider {
    /** Functions by the name they have in a template: `cite` is called as `${cite("key")}`. */
    public val functions: Map<String, TemplateFunction>

    public companion object {
        public const val DF_TYPE: String = "snark.templateFunction"
    }
}

/**
 * Processes document text as a FreeMarker template: numbering, cross-references, document metadata and links.
 *
 * `${ref("key")}` writes an empty link; [resolveReferences] fills it after the render, when all numbers are known.
 *
 * @param page page context used for link functions, if available
 * @param strict a reference to an unknown key is an error instead of a warning
 * @param defaults metadata under the document metadata for the counter rules and the language of captions; it is
 * not visible to templates as `documentMeta`
 */
public class FtlDocumentProcessor(
    override val context: Context,
    private val document: DocumentBuilder,
    counters: Map<String, Int> = emptyMap(),
    private val page: PageContext? = null,
    private val strict: Boolean = false,
    private val defaults: Meta = Meta.EMPTY,
) : TextProcessor, ContextAware {

    private val counters = counters.toMutableMap()

    private fun getCounter(counter: String): Int = counters[counter] ?: 1

    private fun getAndIncrementCounter(counter: String): Int {
        val currentCounter = counters[counter] ?: document.documentMeta[NameToken("counter", counter).asName()].int ?: 1
        counters[counter] = currentCounter + 1
        return currentCounter
    }

    private fun resetAndGet(counter: String, value: Int = 1): Int {
        counters[counter] = value
        return value
    }

    private fun ref(counter: String, value: Int): String {
        //TODO replace by name parse in future
        val token = Name.parse(counter).last()
        return when (token.body) {
            "section" -> {
                val level = token.index?.toIntOrNull() ?: 1
                (1..level).joinToString(separator = "_") {
                    if (it == level) value.toString() else getCounter("section[$it]").toString()
                }
            }

            else -> "snark_counter_${counter}_$value"
        }
    }

    /**
     * Data name of the fragment that is rendered now. Set it before each fragment is rendered: labels, references
     * and diagnostics are attributed to it.
     */
    public var currentFragment: String = document.route.toString()

    // visible text of labelled items by key: for a section it is its own counter, not the composite number
    private val shownNumbers = mutableMapOf<String, String>()

    // labelled items in document order, by key
    private val assignedLabels = linkedMapOf<String, Label>()

    /** Labelled items defined so far, in document order, by key. */
    public val labels: Map<String, Label> get() = assignedLabels

    // every ${ref("key")}: key to the fragment that uses it
    private val referenceUses = mutableListOf<ReferenceUse>()

    /** Every `${ref("key")}` processed so far, in document order. */
    public val references: List<ReferenceUse> get() = referenceUses

    private val collectedDiagnostics = mutableListOf<Diagnostic>()

    /**
     * Problems found during the render: template errors, duplicate label keys and references to unknown keys.
     * It is complete after all fragments are rendered, because a reference may point to a label defined later.
     */
    public val diagnostics: List<Diagnostic>
        get() = collectedDiagnostics + referenceUses.filter { it.key !in assignedLabels }.map { (key, fragment) ->
            Diagnostic(
                code = "ref.unknown",
                severity = if (strict) Severity.ERROR else Severity.WARNING,
                message = "Reference to an unknown label '$key'.",
                location = Location(fragment),
                hint = "Define a label with the key '$key' or correct the key.",
            )
        }

    private fun assignLabel(key: String?, counter: String, value: Int, number: String = value.toString()) {
        if (key == null) return
        if (!keyFormat.matches(key)) collectedDiagnostics += Diagnostic(
            code = "label.format",
            severity = Severity.WARNING,
            message = "Label key '$key' is not a logical name: lower case Latin letters, digits and '-' are expected.",
            location = Location(currentFragment),
            hint = "Use a key like 'fig-tree': it becomes an element id in every output format.",
        )
        val first = assignedLabels[key]
        if (first == null) {
            assignedLabels[key] = Label(key, counter, number, currentFragment)
            shownNumbers[key] = value.toString()
        } else {
            // the number of the first definition is kept
            collectedDiagnostics += Diagnostic(
                code = "label.duplicate",
                severity = Severity.ERROR,
                message = "Label '$key' is already defined in fragment '${first.fragment}'.",
                location = Location(currentFragment),
                hint = "Label keys must be unique in a document.",
            )
        }
    }

    /**
     * Number of a section with the numbers of its upper levels: `2.1` for the first level 2 section after the second
     * level 1 section. An upper level that has no section yet gives `0`.
     */
    private fun compositeSectionNumber(level: Int, value: Int): String = (1..level).joinToString(".") {
        if (it == level) value.toString() else ((counters["section[$it]"] ?: 1) - 1).toString()
    }

    // a logical name: it is used as an element id in HTML and JATS
    private val keyFormat = Regex("[a-z][a-z0-9-]*")

    private val refRegex = Regex("""<a class="snark-ref" href="#([^"]*)"></a>""")

    /**
     * Fills `${ref("key")}` links in [html], rendered with this processor, with the numbers its counters assigned.
     * Call it after all fragments are rendered, so that references can point to items defined later.
     */
    public fun resolveReferences(html: String): String = refRegex.replace(html) { match ->
        val key = match.groupValues[1]
        val label = assignedLabels[key]
        // an unknown key keeps the placeholder; it is reported in diagnostics
        if (label == null) {
            """<a class="snark-ref" href="#$key">??</a>"""
        } else {
            """<a class="snark-ref" href="#$key" data-snark-counter="${label.counter}">${shownNumbers[key]}</a>"""
        }
    }

    private fun List<Any?>.stringArg(index: Int): String? = getOrNull(index)?.toString()

    // data attributes describe the item for other formats (PDF, JATS, checks); they are not shown
    private fun anchor(classes: String, id: String, text: String, counter: String, number: String = text): String =
        """<a class="$classes" id="$id" href="#$id" data-snark-counter="$counter" data-snark-number="$number">$text</a>"""

    // the next label of the counter in the first argument, with the optional key in the second one
    private fun label(args: List<Any?>, text: (counter: String, value: Int) -> String): String {
        val counter = args.stringArg(0) ?: "@default"
        val value = getAndIncrementCounter(counter)
        val key = args.stringArg(1)
        assignLabel(key, counter, value)
        return anchor("snark-label", key ?: ref(counter, value), text(counter, value), counter, value.toString())
    }

    /**
     * The number [value] of [counter] as a caption shows it. The rule is `numbering.counters.<counter>` over
     * `numbering.default` in the document metadata over [defaults]: `format` is the pattern of the number (`({n})`), `prefix` is
     * the word before it, one string or a string per language; the language is `language` of the document.
     */
    private fun captionText(counter: String, value: Int): String {
        val meta = Laminate(document.documentMeta, defaults)
        val numbering = meta["numbering"]
        val rule = Laminate(numbering?.get("counters")?.get(NameToken(counter).asName()), numbering?.get("default"))
        val number = (rule["format"].string ?: "{n}").replace("{n}", value.toString())
        val prefix = rule["prefix"]?.let { prefix ->
            prefix.string
                ?: meta["language"].string?.let { prefix[NameToken(it).asName()].string }
                // no text in the language of the document: the first language in the order of codes
                ?: prefix.items.entries.sortedBy { it.key.toString() }.firstNotNullOfOrNull { it.value.string }
        }
        // a no-break space keeps the word and the number on one line
        return listOfNotNull(prefix, number).joinToString(Typography.nbsp.toString())
    }

    private val ftlConfig = Configuration(Configuration.VERSION_2_3_32).apply {
        defaultEncoding = "UTF-8"
        templateExceptionHandler = TemplateExceptionHandler { te: TemplateException, _, _ ->
            collectedDiagnostics += Diagnostic(
                code = "template.error",
                severity = Severity.ERROR,
                message = "Template error: " + (te.message?.lineSequence()?.firstOrNull() ?: te.toString()),
                location = Location(currentFragment),
            )
        }
    }

    private val data: Map<String, Any> = buildMap {
        put("documentName", document.route.toStringUnescaped())

        // ${label("figure")} or ${label("figure", "fig-tree")}
        put("label", TemplateMethodModelEx { args: List<Any?> -> label(args) { _, value -> value.toString() } })

        // ${caption("figure", "fig-tree")}: the same label shown as the counter rule tells, for example `Figure 3`
        put("caption", TemplateMethodModelEx { args: List<Any?> -> label(args, ::captionText) })

        // ${section(2)} or ${section(2, "sec-names")}
        put("section", TemplateMethodModelEx { args: List<Any?> ->
            val level: Int = args.stringArg(0)?.toIntOrNull() ?: 1
            val counter = getAndIncrementCounter("section[$level]")
            val key = args.stringArg(1)
            val number = compositeSectionNumber(level, counter)
            assignLabel(key, "section[$level]", counter, number)
            anchor("snark-section snark-label", key ?: ref("section[$level]", counter), counter.toString(), "section[$level]", number)
        })

        // ${ref("fig-tree")}: a link to a labelled item; its number is filled in by resolveReferences
        put("ref", TemplateMethodModelEx { args: List<Any?> ->
            val key = args.stringArg(0) ?: ""
            referenceUses += ReferenceUse(key, currentFragment)
            """<a class="snark-ref" href="#$key"></a>"""
        })

        put("documentMeta", document.documentMeta.toMap().plus(
            "get" to TemplateMethodModelEx { args: List<Any?> ->
                val nameString = args.stringArg(0) ?: ""
                document.documentMeta[nameString.parseAsName()].string ?: "@null"
            }
        ))

        // functions of other modules, for example cite() of snark-cite; a built-in function keeps its name
        context.gather<TemplateFunctionProvider>(TemplateFunctionProvider.DF_TYPE, inherit = true)
            .entries.sortedBy { it.key.toString() }
            .forEach { (_, provider) ->
                provider.functions.forEach { (name, function) ->
                    putIfAbsent(name, TemplateMethodModelEx { args: List<Any?> -> function.call(args.map { it.toString() }, currentFragment) })
                }
            }

        if (page != null) {
            // ${documentRef("figures/plot.png")}: a file from the document directory
            put("documentRef", TemplateMethodModelEx { args: List<Any?> ->
                page.resolveRef(document.route.toWebPath() + "/" + (args.stringArg(0) ?: ""))
            })
            // resolved when used: a document that does not link to the site root should not ask for its address
            put("homeRef", TemplateScalarModel { page.homeRef })
            put("resolveRef", TemplateMethodModelEx { args: List<Any?> -> page.resolveRef(args.stringArg(0) ?: "") })
            put("resolvePageRef", TemplateMethodModelEx { args: List<Any?> ->
                page.resolvePageRef((args.stringArg(0) ?: "").parseAsName())
            })
        }
    }

    override fun process(text: CharSequence): String {
        if (!text.contains("\${") && !text.contains("<#")) return text.toString()
        val template = Template("fragment", StringReader(text.toString()), ftlConfig)
        return StringWriter().also {
            template.process(data, it)
        }.toString()
    }
}
