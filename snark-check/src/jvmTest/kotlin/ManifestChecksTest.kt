package space.kscience.snark.check

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// LLM generated code: tests of the manifest checks (R0-07 T2)
class ManifestChecksTest {

    private val profile = """
        id: demo-journal
        version: 1
        required: [title.en, abstract.en, contributors, declarations.conflicts]
        checks:
          "manifest.abstract.length": { maxWords: 5 }
    """.trimIndent()

    private fun messages(root: Path, manifest: String): List<String> = runBlocking {
        runChecks(checkContext(root, manifest, profile), manifestChecks).results
            .onEach { assertTrue(!it.diagnostic.hint.isNullOrBlank(), "No hint: ${it.diagnostic}") }
            .map { "${it.check}: ${it.diagnostic.message}" }
    }

    @Test
    fun aGoodManifestPasses(@TempDir root: Path) {
        val manifest = """
            id: good-2026
            license: MIT OR (Apache-2.0 WITH LLVM-exception)
            language: ru
            title: { ru: "Заголовок", en: "Title" }
            abstract: { ru: "Короткая аннотация.", en: "A short abstract." }
            keywords: { ru: [модель], en-GB: [model] }
            contributors:
              - name: Ivanov I. I.
                orcid: "https://orcid.org/0000-0002-1825-0097"
                email: ivanov@example.org
                affiliations:
                  - { name: SPC, ror: "https://ror.org/05dxps055" }
            declarations:
              conflicts: none
        """.trimIndent()
        assertEquals(emptyList(), messages(root, manifest))
    }

    @Test
    fun aBadManifestIsReported(@TempDir root: Path) {
        val manifest = """
            id: bad-2026
            license: Apache 2
            language: english
            title: { ru: "Заголовок", en: " " }
            abstract: { en: "one two three four five six" }
            authors:
              - name: Ivanov I. I.
            contributors:
              - name: Ivanov I. I.
                orcid: 0000-0002-1825-0098
                email: ivanov@
                affiliations:
                  - { name: SPC, ror: "https://ror.org/I5dxps055" }
            declarations:
              conflicts: ""
        """.trimIndent()
        assertEquals(
            listOf(
                "manifest.abstract.length: The abstract in 'en' has 6 words, more than 5.",
                "manifest.authors.alias: The manifest has both 'authors' and 'contributors'; 'contributors' are used.",
                "manifest.format: The ORCID '0000-0002-1825-0098' of contributor 1 is not valid.",
                "manifest.format: The ROR identifier 'https://ror.org/I5dxps055' of an affiliation of contributor 1 is not valid.",
                "manifest.format: The e-mail 'ivanov@' of contributor 1 is not valid.",
                "manifest.format: The language 'english' of 'language' is not a language tag.",
                "manifest.format: The license 'Apache 2' is not an SPDX license expression.",
                "manifest.required: The manifest has no 'declarations.conflicts', which the journal requires.",
                "manifest.required: The manifest has no 'title.en', which the journal requires.",
            ),
            messages(root, manifest).sorted(),
        )
    }

    @Test
    fun mdpiProfileLimitsAbstractAndKeywords(@TempDir root: Path) = runBlocking {
        val profile = Path.of("../examples/profiles/mdpi-technologies/profile.yaml").readText()
        fun limits(words: Int, keywords: Int): List<String> = runBlocking {
            val manifest = """
                id: paper-$words
                abstract: { en: "${List(words) { "word" }.joinToString(" ")}" }
                keywords: { en: [${List(keywords) { "k$it" }.joinToString()}] }
            """.trimIndent()
            runChecks(checkContext(root.resolve("p$words"), manifest, profile), manifestChecks).results
                .filter { it.check == "manifest.abstract.length" || it.check == "manifest.keywords.count" }
                .map { "${it.check} ${it.diagnostic.severity}" }.sorted()
        }
        assertEquals(listOf("manifest.abstract.length ERROR", "manifest.keywords.count ERROR"), limits(254, 11))
        assertEquals(emptyList(), limits(186, 10))
    }

    @Test
    fun spdxExpressionsAndOrcidDigits() {
        listOf("CC-BY-4.0", "gpl-3.0-or-later", "MIT AND (BSD-3-Clause OR LicenseRef-Own)", "GPL-2.0+").forEach {
            assertTrue(Spdx.isValid(it), it)
        }
        listOf("", "MIT AND", "(MIT", "MIT WITH MIT", "Unknown-1.0").forEach { assertFalse(Spdx.isValid(it), it) }
        // the check digit may be X
        assertTrue(ManifestFormatCheck.isValidOrcid("0000-0002-1694-233X"))
    }
}
