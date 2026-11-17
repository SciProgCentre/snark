package space.kscience.snark.cli

import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.context.Context
import space.kscience.snark.agents.MemoryEventLog
import space.kscience.snark.agents.PackageWatcher
import space.kscience.snark.agents.PreviewPaths
import space.kscience.snark.agents.SnarkAgents
import space.kscience.snark.agents.packagePreview
import space.kscience.snark.agents.packageServer
import space.kscience.snark.html.SnarkHtml
import java.net.ServerSocket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Path
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// LLM generated code: the test of `snark preview` (R0-10 T6)
class PreviewTest {

    @Test
    fun anEditOfAFragmentReloadsThePage(@TempDir directory: Path) {
        // the text is in a subdirectory, where the monitor of DataForge 0.12 sees nothing
        val root = directory.resolve("article")
        root.resolve("text").createDirectories()
        root.resolve("document.yaml").writeText("id: preview-test\ntitle: Preview test\nfragments:\n  - { type: data, name: text.body }\n")
        val fragment = root.resolve("text/body.md")
        fragment.writeText("First text, see ${'$'}{ref(\"missing\")}.\n")
        directory.resolve("outside.txt").writeText("not a file of the package")

        val context = Context { plugin(SnarkHtml); plugin(SnarkAgents) }
        val live = packageServer(context, root, null, MemoryEventLog())
        val port = ServerSocket(0).use { it.localPort }
        val server = embeddedServer(CIO, host = PreviewCommand.PREVIEW_HOST, port = port) {
            packagePreview(live, context, PackageWatcher(root).changes())
        }.start(wait = false)
        try {
            val http = HttpClient.newHttpClient()
            fun get(path: String) = http.send(
                HttpRequest.newBuilder(URI("http://127.0.0.1:$port$path")).build(), HttpResponse.BodyHandlers.ofString()
            )

            // the page: the article, the panel of the diagnostics (the reference is only a warning) and the script
            val page = get("/").body()
            assertContains(page, "Preview test")
            assertContains(page, "First text")
            assertContains(page, "id=\"${PreviewPaths.PANEL}\"")
            assertContains(page, "warning ref.unknown")
            assertContains(page, "new EventSource('${PreviewPaths.EVENTS}')")

            // the events of the page, read line by line
            val lines = LinkedBlockingQueue<String>()
            http.sendAsync(
                HttpRequest.newBuilder(URI("http://127.0.0.1:$port${PreviewPaths.EVENTS}")).build(),
                HttpResponse.BodyHandlers.ofLines(),
            ).thenAccept { response -> Thread { response.body().forEach(lines::add) }.apply { isDaemon = true }.start() }
            assertEquals(": connected", lines.poll(10, TimeUnit.SECONDS))

            // the author saves the fragment: the page is told to reload and shows the new text
            val saved = System.nanoTime()
            fragment.writeText("Second text.\n")
            var event: String?
            do event = lines.poll(10, TimeUnit.SECONDS) while (event != null && event.isBlank())
            assertEquals("data: reload", event)
            println("Reload event ${(System.nanoTime() - saved) / 1_000_000} ms after the save")
            assertContains(get("/").body(), "Second text")

            // files of the package are served, caches and anything outside the package are not
            assertEquals(200, get("/text/body.md").statusCode())
            assertEquals(404, get("/.snark/events.jsonl").statusCode())
            assertEquals(404, get("/%2E%2E/outside.txt").statusCode())
            assertTrue(get("/text/%2E%2E/%2E%2E/outside.txt").statusCode() == 404)
        } finally {
            server.stop(100, 1000)
        }
    }
}
