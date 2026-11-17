package space.kscience.snark.agents

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.defaultForFilePath
import io.ktor.server.application.Application
import io.ktor.server.response.cacheControl
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondBytesWriter
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.http.CacheControl
import io.ktor.utils.io.writeStringUtf8
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.html.aside
import kotlinx.html.h2
import kotlinx.html.id
import kotlinx.html.li
import kotlinx.html.script
import kotlinx.html.span
import kotlinx.html.style
import kotlinx.html.ul
import kotlinx.html.unsafe
import space.kscience.dataforge.context.Context
import space.kscience.snark.pkg.stylesheets
import kotlin.io.path.isRegularFile
import kotlin.io.path.readBytes

// LLM generated code: the preview server of R0-10 T6

/** Paths of the preview server that are not files of the package. */
public object PreviewPaths {
    /** The Server-Sent Events of the page: `data: reload` when the package changed. */
    public const val EVENTS: String = "/snark/events"

    /** The `id` of the diagnostics panel of the page. */
    public const val PANEL: String = "snark-preview-diagnostics"
}

// local and inline: the page asks the server for reloads and loads nothing else
private val reloadScript = "new EventSource('${PreviewPaths.EVENTS}').onmessage = function () { location.reload(); };"

private val panelStyle = """
    #${PreviewPaths.PANEL} { position: fixed; bottom: 0; right: 0; max-width: 40em; max-height: 40vh; overflow: auto;
      background: #fffbe6; border: 1px solid #c9a800; padding: 0.5em 1em; font: 13px sans-serif; z-index: 1000; }
    #${PreviewPaths.PANEL} .error { color: #b00020; } #${PreviewPaths.PANEL} .warning { color: #8a6d00; }
""".trimIndent()

private val skipped = setOf("build", ".snark", ".git")

/**
 * Serves the article of [live] for the author while it is written: `/` is the page as the site shows it, rendered
 * leniently, with a panel of the diagnostics and a script that reloads the page; the files of the package and the
 * stylesheets of the profile are served by their paths. On each signal of [changes] the new version is rendered
 * first and then the pages are told to reload, so a reload shows the new text at once.
 *
 * @param renderContext the context that renders the package
 */
public fun Application.packagePreview(live: LivePackage, renderContext: Context, changes: Flow<Unit>) {
    val reloads = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
    var served = live.context().pkg.versionHash
    launch {
        changes.collect {
            val context = runCatching { live.context() }.getOrNull() ?: return@collect
            if (context.pkg.versionHash != served) {
                runCatching { context.document(renderContext) }
                served = context.pkg.versionHash
                reloads.emit(Unit)
            }
        }
    }

    routing {
        get("/") {
            val context = live.context()
            val document = context.document(renderContext)
            val page = articlePage(
                document, context.pkg, context.profile,
                extraHead = { style { unsafe { +panelStyle } } },
                extraBody = {
                    aside {
                        id = PreviewPaths.PANEL
                        h2 { +"Preview: ${document.diagnostics.size} diagnostics" }
                        ul {
                            document.diagnostics.forEach { d ->
                                li(d.severity.name.lowercase()) {
                                    span { +"${d.severity.name.lowercase()} ${d.code}" }
                                    d.location?.let { +" (${it.fragment}${it.line?.let { l -> ":$l" } ?: ""})" }
                                    +": ${d.message}"
                                    d.hint?.let { +" — $it" }
                                }
                            }
                        }
                    }
                    script { unsafe { +reloadScript } }
                },
            )
            call.response.cacheControl(CacheControl.NoStore(null))
            call.respondText(page, ContentType.Text.Html)
        }

        get(PreviewPaths.EVENTS) {
            call.response.cacheControl(CacheControl.NoCache(null))
            call.respondBytesWriter(ContentType.Text.EventStream) {
                writeStringUtf8(": connected\n\n")
                flush()
                reloads.collect {
                    writeStringUtf8("data: reload\n\n")
                    flush()
                }
            }
        }

        get("/{path...}") {
            val segments = call.parameters.getAll("path").orEmpty()
            val path = segments.joinToString("/")
            val context = live.context()
            val file = when {
                segments.isEmpty() || segments.any { it.isEmpty() || it == "." || it == ".." } -> null
                segments.first() in skipped -> null
                path in context.profile.stylesheets -> context.profile.root?.resolve(path)
                else -> context.pkg.root.resolve(path).normalize().takeIf { it.startsWith(context.pkg.root) }
            }
            if (file != null && file.isRegularFile()) {
                call.response.cacheControl(CacheControl.NoStore(null))
                call.respondBytes(file.readBytes(), ContentType.defaultForFilePath(path))
            } else {
                call.respondText("Not a file of the package: /$path", status = HttpStatusCode.NotFound)
            }
        }
    }
}
