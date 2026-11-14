package space.kscience.snark.ktor

import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import space.kscience.snark.html.HtmlSite
import space.kscience.snark.html.document.allDocuments
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.jupiter.api.io.TempDir

class AllDocumentsTest {

    @Test
    fun allDocumentsAreRegisteredOnEveryStart(@TempDir dataDirectory: Path) {
        val routes = (1..20).map { "doc$it" }
        routes.forEach { name ->
            val directory = dataDirectory.resolve(name).createDirectories()
            directory.resolve("document.yaml").writeText(
                """
                title: Document $name
                fragments:
                  - type: data
                    name: body
                """.trimIndent()
            )
            directory.resolve("body.md").writeText("Text of $name")
        }

        repeat(30) { start ->
            testApplication {
                application {
                    routing {
                        site(dataPath = dataDirectory.toString(), site = HtmlSite { allDocuments() })
                    }
                }
                routes.forEach { route ->
                    assertEquals(HttpStatusCode.OK, client.get("/$route").status, "Start $start, document $route")
                }
            }
        }
    }
}
