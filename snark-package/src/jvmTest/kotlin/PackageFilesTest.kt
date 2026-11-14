package space.kscience.snark.pkg

import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class PackageFilesTest {

    private fun Path.file(path: String, text: String) {
        resolve(path).apply { parent.createDirectories() }.writeText(text)
    }

    private fun Path.sample(): Path = apply {
        file("a.txt", "hello\n")
        file("dir/b.txt", "world\n")
    }

    @Test
    fun hashIsTheSha256OfTheSha256sumList(@TempDir directory: Path) {
        val files = listPackageFiles(directory.sample())

        assertEquals(
            "5891b5b522d5df086d0ff0b110fbd9d21bb4fc7163af34d08286a2e846f6be03  a.txt\n" +
                    "e258d248fda94c63753607f7c4494ee0fcbe92f1a76bfdac795c9d84101eb317  dir/b.txt\n",
            canonicalFileList(files)
        )
        // the value printed by `sha256sum` for this list
        assertEquals("sha256:c565d5de8cfcca4d37d6dd978b301ec960e6e5919e0a36eb1d2d9e535e007d67", versionHash(files))
        assertEquals(listOf(6L, 6L), files.map { it.size })
        // the order of the files does not matter
        assertEquals(versionHash(files), versionHash(files.reversed()))

        // one changed byte changes the hash
        directory.file("dir/b.txt", "World\n")
        assertNotEquals(versionHash(files), versionHash(listPackageFiles(directory)))
    }

    @Test
    fun excludedFilesDoNotAffectTheHash(@TempDir directory: Path) {
        val hash = versionHash(listPackageFiles(directory.resolve("clean").sample()))

        val root = directory.resolve("dirty").sample()
        root.file(".git/HEAD", "ref")
        root.file(".snark/cache/x", "cache")
        root.file("build/out.html", "output")
        root.file("code/build/out.bin", "nested build directory")
        root.file("notes.tmp", "temporary")
        root.file("dir/draft.tmp", "temporary")
        root.file("drafts/old.md", "draft")
        root.file("dir/keep.md", "kept")
        root.file(SNARK_IGNORE_FILE, "# comment\n\n*.tmp\n/drafts/\n")

        // only the kept file and the ignore file itself are added
        assertEquals(
            listOf(SNARK_IGNORE_FILE, "a.txt", "dir/b.txt", "dir/keep.md"),
            listPackageFiles(root).map { it.path }
        )
        assertNotEquals(hash, versionHash(listPackageFiles(root)))
        val withoutAdded = listPackageFiles(root).filter { it.path == "a.txt" || it.path == "dir/b.txt" }
        assertEquals(hash, versionHash(withoutAdded))
    }

    @Test
    fun cyrillicPathsGiveTheSameHashInAnyUnicodeForm(@TempDir directory: Path) {
        // "й" as one character and as "и" with a combining breve
        val composed = directory.resolve("composed").apply { file("рисунки/край.md", "text") }
        val decomposed = directory.resolve("decomposed").apply { file("рисунки/край.md", "text") }

        assertEquals(listOf("рисунки/край.md"), listPackageFiles(composed).map { it.path })
        assertEquals(versionHash(listPackageFiles(composed)), versionHash(listPackageFiles(decomposed)))
    }
}
