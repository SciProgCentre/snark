@file:OptIn(DFExperimental::class)

package space.kscience.snark.html

import io.ktor.http.ContentType
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.io.readByteArray
import space.kscience.dataforge.actions.Action
import space.kscience.dataforge.actions.mapping
import space.kscience.dataforge.actions.transform
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.PluginFactory
import space.kscience.dataforge.context.PluginTag
import space.kscience.dataforge.data.*
import space.kscience.dataforge.io.*
import space.kscience.dataforge.io.yaml.YamlMetaFormat
import space.kscience.dataforge.io.yaml.YamlPlugin
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.set
import space.kscience.dataforge.meta.string
import space.kscience.dataforge.misc.DFExperimental
import space.kscience.dataforge.misc.UnsafeKType
import space.kscience.dataforge.names.*
import space.kscience.dataforge.provider.dfType
import space.kscience.dataforge.workspace.*
import space.kscience.snark.*
import java.net.URLConnection
import java.nio.file.Files
import java.nio.file.Path
import kotlin.coroutines.cancellation.CancellationException
import kotlin.io.path.extension
import kotlin.io.path.isRegularFile
import kotlin.reflect.typeOf

context(snark: SnarkHtml)
public fun <T : Any, R : Any> DataTree<T>.transform(action: Action<T, R>, meta: Meta = Meta.EMPTY): DataTree<R> =
    action.execute(this, meta, snark.context)

/**
 * A plugin used for rendering a [DataTree] as HTML
 */
public class SnarkHtml : WorkspacePlugin() {
    public val snark: Snark by require(Snark)
    private val yaml by require(YamlPlugin)
    public val io: IOPlugin get() = yaml.io

    override val tag: PluginTag get() = Companion.tag

    override fun content(target: String): Map<Name, Any> = when (target) {
        SnarkReader::class.dfType -> mapOf(
            Name.of("html") to RawHtmlReader,
            Name.of("markdown") to MarkdownReader,
            Name.of("json") to SnarkReader<Meta>(JsonMetaFormat, ContentType.Application.Json.toString()),
            Name.of("yaml") to SnarkReader<Meta>(YamlMetaFormat, "text/yaml", "yaml"),
        )

        else -> super.content(target)
    }

    /**
     * Returns the content type of the given name and meta.
     */
    public fun getContentType(name: Name, meta: Meta): String = meta[CONTENT_TYPE_KEY].string ?: run {
        val filePath = meta[FileDataTree.FILE_PATH_KEY]?.string ?: name.toString()
        URLConnection.guessContentTypeFromName(filePath) ?: Path.of(filePath).extension
    }

    internal fun prepareHeaderAction(onCollision: (NameCollision) -> Unit = {}): ReWrapAction<Any> = ReWrapAction(
        type = typeOf<Any>(),
        newMeta = { name ->
            val contentType = getContentType(name, this)
            set(FILE_NAME_KEY, name.last().toStringUnescaped())
            set(CONTENT_TYPE_KEY, contentType)
        },
        onCollision = { target, sources -> onCollision(NameCollision.of(target, sources)) },
    ) { name, _, type ->
        name.replaceLast { token ->
            val extension = token.body.substringAfterLast('.')
            if (type != typeOf<Binary>()) {
                NameToken(token.body.removeSuffix(".$extension"))
            } else {
                token
            }
        }
    }

    public val removeIndexAction: ReWrapAction<Any> = removeIndexAction {}

    internal fun removeIndexAction(onCollision: (NameCollision) -> Unit): ReWrapAction<Any> = ReWrapAction(
        typeOf<Any>(),
        onCollision = { target, sources -> onCollision(NameCollision.of(target, sources)) },
    ) { name, _, _ ->
        if (name.endsWith("index")) name.cutLast() else name
    }

    /**
     * Parses the provided markup string and returns the parsed result as a [PageFragment].
     *
     * @param name The name associated with the markup being parsed, used for metadata context.
     * @param markup The string containing the markup to be parsed.
     * @param meta The metadata associated with the parsing process, providing additional context and configuration.
     * @return A [PageFragment] that represents the parsed content of the markup.
     * @throws IllegalArgumentException if no appropriate parser is found for the given name and metadata.
     */
    public fun parseMarkup(name: Name, markup: String, meta: Meta): PageFragment {
        val contentType = getContentType(name, meta)

        val parser = snark.readers.values.filterIsInstance<SnarkHtmlReader>().filter { parser ->
            contentType in parser.inputContentTypes
        }.maxByOrNull {
            it.priority
        } ?: error("Parser for name $name and meta $meta not found")

        //ignore data for which parser is not found

        val preprocessor = meta[TextProcessor.TEXT_PREPROCESSOR_KEY]?.let { snark.preprocessor(it) }
        return if (preprocessor == null) {
            parser.readFrom(markup)
        } else {
            parser.readFrom(preprocessor.process(markup))
        }
    }

    /**
     * Determines the content type for each item and searches for best suitable [SnarkReader] in the context to read the data.
     *
     * Of preprocessor node with key [TextProcessor.TEXT_PREPROCESSOR_KEY] id defined in meta, interpret data as text and preprocess it.
     *
     * Data without parsers is returned as raw [Binary].
     */
    public val parseAction: Action<Binary, Any> = Action.mapping {
        val contentType = getContentType(name, meta)

        meta[CONTENT_TYPE_KEY] = contentType

        val parser: SnarkReader<Any>? = snark.readers.values.filter { parser ->
            contentType in parser.inputContentTypes
        }.maxByOrNull {
            it.priority
        }

        @OptIn(UnsafeKType::class)
        result(parser?.outputType ?: typeOf<Binary>()) { data ->

            //ignore data for which parser is not found
            if (parser == null) {
                data
            } else {
                //apply text preprocessor if needed
                val preprocessor = meta[TextProcessor.TEXT_PREPROCESSOR_KEY]?.let {
                    snark.preprocessor(it)
                }
                try {
                    //parse without preprocessing if no preprocessor is defined
                    if (preprocessor == null) {
                        parser.readFrom(data)
                    } else {
                        //if preprocessor is defined, read data as string and process it
                        //TODO provide encoding
                        val string = data.toByteArray().decodeToString()
                        parser.readFrom(preprocessor.process(string))
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // name the data item and its file: parser messages do not tell where the text comes from
                    val source = meta[FileDataTree.FILE_PATH_KEY].string?.let { " (file '$it')" } ?: ""
                    throw DataParseException("Can't parse data '$name'$source: ${e.messageChain()}", e)
                }
            }
        }

    }
//
//    public val layoutAction: Action<Any, Any> = Action.mapping {
//
//    }

    private val allDataNotNull: DataSelector<Any>
        get() = DataSelector { workspace, _ -> workspace.data.filterByType() }

    /**
     * A task wrapping [parseAction].
     */
    public val parse: TaskReference<Any> by task<Any>({
        description = "Parse all data for which reader is resolved"
    }) {
        from(allDataNotNull).filterByType<Binary>().transform(parseAction, updateScope = context)
    }


    public companion object : PluginFactory<SnarkHtml> {
        override val tag: PluginTag = PluginTag("snark.html")

        public val FILE_NAME_KEY: Name = Name.of("fileName")

        public val CONTENT_TYPE_KEY: Name = Name.of("contentType")

        override fun build(context: Context, meta: Meta): SnarkHtml = SnarkHtml()

        private val byteArrayIOReader = IOReader { source ->
            source.readByteArray()
        }

        internal val byteArraySnarkParser = SnarkReader(byteArrayIOReader)

    }
}


/**
 * Temporary function until DataForge 0.10.3
 */
context(snark: SnarkHtml)
private suspend fun <T : Any> DataSink<T>.launchWriteFrom(
    source: DataTree<T>,
    prefix: Name = Name.EMPTY,
): Job {
    writeAll(source, prefix)
    return snark.context.launch {
        source.updates.collect {
            write(prefix + it, source.read(it))
        }
    }
}

/**
 * Parse raw data tree into html primitives
 *
 * @param onCollision receives every group of items that got the same data name (`intro.md` and `intro.html` are both
 * `intro`); the first item of a group by source name is kept
 */
public fun SnarkHtml.parseDataTree(
    binaries: DataTree<Binary>,
    meta: Meta = Meta.EMPTY,
    observe: Boolean = true,
    onCollision: (NameCollision) -> Unit = {},
): DataTree<Any> = DataTree<Any> {
    //put all binaries
    node(Name.EMPTY, binaries)
    //override ones which could be parsed
    if (observe) {
        observeNode(Name.EMPTY, context, binaries.transform(parseAction, meta))
    } else {
        node(Name.EMPTY, binaries.transform(parseAction, meta))
    }
}.transform(prepareHeaderAction(onCollision), meta).transform(removeIndexAction(onCollision), meta)


/**
 * Parse a raw data directory tree into html primitives
 *
 * @param skip names of top-level directories that are not read at all, such as caches and build outputs
 * @param onCollision receives every group of files that got the same data name, see [parseDataTree]
 */
public fun SnarkHtml.parseDirectory(
    path: Path,
    observe: Boolean = false,
    skip: Set<String> = emptySet(),
    onCollision: (NameCollision) -> Unit = {},
): DataTree<Any>{
    val directoryTree = io.readDirectory(path, monitor = observe, includeExtensions = true)
    // a skipped directory is dropped from the file tree before parsing, so none of its files is parsed
    val rawDataTree: DataTree<Binary> = if (skip.isEmpty()) directoryTree else {
        val kept = buildMap<Name, Data<Binary>> {
            directoryTree.data?.let { put(Name.EMPTY, it) }
            directoryTree.items.filterKeys { it.body !in skip }.forEach { (token, tree) ->
                tree.asSequence(token.asName()).forEach { put(it.name, it.unwrap()) }
            }
        }
        @OptIn(UnsafeKType::class)
        DataTree(directoryTree.dataType, kept)
    }

    return try {
        parseDataTree(rawDataTree, onCollision = onCollision)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // DataForge reads front matter while the tree is built and does not tell which file is broken: find it
        val (file, cause) = Files.walk(path).use { files ->
            files.filter { it.isRegularFile() && path.relativize(it).getName(0).toString() !in skip }.sorted().toList()
        }.firstNotNullOfOrNull { file ->
            runCatching { io.readEnvelopeFile(file, true) }.exceptionOrNull()?.let { file to it }
        } ?: throw e
        throw DataParseException("Can't read metadata of file '$file': ${cause.messageChain()}", cause)
    }
}

/**
 * A data item or a file can't be parsed. The message names the item or the file and keeps the parser message.
 */
public class DataParseException(message: String, cause: Throwable) : RuntimeException(message, cause)

private fun Throwable.messageChain(): String =
    generateSequence(this) { it.cause }.mapNotNull { it.message }.distinct().joinToString(": ")

///**
// * Read directory
// */
//context(snark: SnarkHtml)
//public suspend fun DataSink<Binary>.directory(path: Path, prefix: Name = Name.EMPTY, monitor: Boolean = true) {
//    if(monitor) {
//        launchWriteFrom(snark.io.readDirectory(path, true), prefix = prefix)
//    } else{
//        writeAll(prefix, snark.io.readDirectory(path, false))
//    }
//}

/**
 * Read the parsed data tree by providing [builder] for raw binary data tree
 */
public fun SnarkHtml.buildDataTree(
    meta: Meta = Meta.EMPTY,
    builder: DataTreeBuilder<Binary>.() -> Unit,
): DataTree<Any> = parseDataTree(DataTree<Binary> { builder() }, meta)


context(snark: SnarkHtml)
public fun DataTreeBuilder<Binary>.resourceDirectory(
    resource: String,
    name: Name = resource.replace("/", ".").parseAsName(),
    classLoader: ClassLoader = Thread.currentThread().contextClassLoader,
) {
    snark.context.launch {
        node(name, snark.io.readResourceDirectory(resource, classLoader))
    }
}