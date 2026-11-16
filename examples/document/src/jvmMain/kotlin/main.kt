package center.sciprog.snark.documents

import io.ktor.server.application.Application
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondRedirect
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.html.style
import kotlinx.html.unsafe
import space.kscience.snark.html.HtmlSite
import space.kscience.snark.cite.SnarkCite
import space.kscience.snark.pkg.JournalProfile
import space.kscience.snark.pkg.allPackageDocuments
import space.kscience.snark.ktor.snarkApplication
import kotlin.io.path.Path
import java.nio.file.Path
import space.kscience.dataforge.context.ContextBuilder
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.put
import space.kscience.snark.math.SnarkMath

/**
 * The journal profile a document names in its manifest (`profile: <id>`). It is looked for in `profiles/<id>` above
 * the data directory, which finds `examples/profiles`; a document without a profile gets the default one.
 */
fun exampleProfile(id: String?): JournalProfile = JournalProfile.find(id, dataDirectory).profile

/** The directory of the example data; each package in it keeps generated files (diagrams, formula cache) there. */
val dataDirectory: Path = Path("data")

/**
 * Citations by the style of the journal profile; formulas as MathML and diagrams as SVG files drawn at build time.
 * Pandoc is the one installed by the tests of `snark-pandoc` unless it is on the `PATH`. Diagrams committed in
 * `figures/generated/` are used as they are; with [renderDiagrams] missing ones are drawn by `mmdc`.
 */
fun ContextBuilder.examplePlugins(renderDiagrams: Boolean = true) {
    plugin(SnarkCite)
    plugin(SnarkMath, Meta {
        "pandoc" put "../../snark-pandoc/pandoc"
        "render" put renderDiagrams
    })
}

@Suppress("unused")
fun Application.renderAllDocuments() {
    snarkApplication(
        contextBuilder = { examplePlugins() },
        dataPath = dataDirectory.toString(),
        site = HtmlSite {
            allPackageDocuments(
                headers = {
                    style {
                        unsafe {
                            +"""
                                body { max-width: 900px; margin: 0 auto; padding: 0 16px; font-family: serif; line-height: 1.5; }
                                .snark-figure { margin: 1.5em 0; text-align: center; }
                                .snark-image { max-width: 100%; }
                                .snark-figure-caption, .snark-table-caption, .snark-listing-caption { font-size: 0.9em; }
                                blockquote { margin: 1em 0; padding: 0.5em 1em; border-left: 3px solid #999; background: #f6f6f6; }
                                table { border-collapse: collapse; margin: 0.5em auto 1.5em; }
                                th, td { border-top: 1px solid #999; border-bottom: 1px solid #999; padding: 4px 8px; }
                                pre { overflow-x: auto; }
                            """.trimIndent()
                        }
                    }
                },
                dataDirectory = dataDirectory,
            ) { id -> exampleProfile(id) }
        }
    )

    routing {
        get("/") {
            call.respondRedirect("lorem/ipsum")
        }
    }
}

fun main() {
    embeddedServer(CIO, port = 8080, module = Application::renderAllDocuments).start(wait = true)
}