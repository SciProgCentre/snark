package space.kscience.snark.agents

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.jsoup.Jsoup
import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.snark.cite.SnarkCite
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.pkg.canonicalFileList
import space.kscience.snark.pkg.findProfile
import space.kscience.snark.pkg.readPackage
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// LLM generated code: the double build test of R0-10 T2

class BuildTest {

    private fun copy(from: Path, to: Path) = Files.walk(from).use { paths ->
        paths.forEach { path ->
            val target = to.resolve(from.relativize(path).toString())
            if (path.isDirectory()) target.createDirectories() else Files.copy(path, target)
        }
    }

    private fun files(directory: Path): Map<String, ByteArray> = Files.walk(directory).use { paths ->
        paths.filter { it.isRegularFile() }.toList()
    }.associate { directory.relativize(it).joinToString("/") to it.readBytes() }.toSortedMap()

    @Test
    fun aSecondBuildGivesTheSameFiles(@TempDir directory: Path) = runBlocking {
        // formulas stay TeX without the math plugin, so the build needs no Pandoc
        val context = Context {
            plugin(SnarkHtml)
            plugin(SnarkCite)
            plugin(SnarkAgents)
        }
        val source = Path.of("../examples/document/data/article")
        val profile = context.request(SnarkHtml).readPackage(source).findProfile(userProfiles = null).profile
        // the build writes into the package, so a copy is built
        val root = directory.resolve("article")
        copy(source, root)
        val pkg = context.request(SnarkHtml).readPackage(root)

        // the operation of the catalog
        val session = OperationContext(pkg, profile, Actor(ActorKind.AGENT, "agent", scopes = setOf(BUILD_SCOPE)), MemoryEventLog())
        val input = buildJsonObject { put("formats", JsonArray(listOf(JsonPrimitive("html")))) }
        val result = Json.decodeFromJsonElement(
            BuildResult.serializer(), context.request(SnarkAgents).runner().run("package.build", session, input)
        )
        val out = root.resolve("build/snark")
        val first = files(out)

        // the manifests: the file list of the version, the outputs with their hashes, no tool that was not used
        assertEquals(canonicalFileList(pkg.files), out.resolve(PACKAGE_FILE_LIST).readText())
        val manifest = result.manifest
        assertEquals(manifest, Json.decodeFromString(BuildManifest.serializer(), out.resolve(BUILD_MANIFEST).readText()))
        assertEquals(BuildPackageInfo("snark-2026-0001", 1, pkg.versionHash), manifest.pkg)
        assertEquals(BuildTools(snarkVersion, null, null, null), manifest.tools)
        assertEquals(first.keys - setOf(PACKAGE_FILE_LIST, BUILD_MANIFEST), manifest.outputs.map { it.path }.toSet())
        assertTrue("html/theme/article.css" in first && "html/figures/pipeline.png" in first)
        // the known dangling section references are errors of the strict build, and the build still has its files
        assertEquals(5, manifest.diagnostics["ERROR"])
        assertTrue(result.errors)

        // the page links its stylesheets and files relative to itself, and every one of them is there
        val page = Jsoup.parse(out.resolve("html/index.html").readText())
        val links = page.select("link[href], script[src], img[src]").map { it.attr("href").ifEmpty { it.attr("src") } }
        assertTrue("theme/article.css" in links && "assets/script.js" in links)
        links.forEach { assertTrue("html/$it" in first, "missing $it") }

        // a second build of the package read again, with its build output in it, gives the same bytes
        val again = context.request(SnarkHtml).readPackage(root)
        assertEquals(pkg.versionHash, again.versionHash)
        SnarkCommands.build(context, again, profile, BuildOptions(setOf(BuildFormat.HTML)))
        val second = files(out)
        assertEquals(first.keys, second.keys)
        first.forEach { (path, bytes) -> assertContentEquals(bytes, second.getValue(path), path) }
    }
}
