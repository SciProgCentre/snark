package space.kscience.snark.html.document

import space.kscience.dataforge.meta.Meta
import kotlin.test.Test
import kotlin.test.assertEquals

class LabelOwnerTest {

    private fun anchor(key: String) = """<a class="snark-label" id="$key" href="#$key">1</a>"""

    @Test
    fun ownerIsTheNearestLabelledElement() {
        // label key to its counter and the expected owner, written as tag or tag.class
        val cases = mapOf(
            "fig-a" to ("figure" to "figure"),
            "tab-a" to ("table" to "table"),
            "lst-a" to ("listing" to "pre"),
            "eq-a" to ("equation" to "div.math-block"),
            "sec-a" to ("section[2]" to "h3"),
            "ref-a" to ("reference" to "li"),
            "def-a" to ("definition" to "p"),
            "fig-caption" to ("figure" to "p"),
            "fig-markdown" to ("figure" to "figure"),
        )
        val html = """
            <figure><img src="a.png"><figcaption>Figure ${anchor("fig-a")}</figcaption></figure>
            <figure><img src="c.png"><figcaption><p><strong>Figure ${anchor("fig-markdown")}.</strong> Caption.</p></figcaption></figure>
            <table><caption>Table ${anchor("tab-a")}</caption><tr><td>x</td></tr></table>
            <pre><code>Listing ${anchor("lst-a")}</code></pre>
            <div class="math math-block">a^2 \tag{${anchor("eq-a")}}</div>
            <h3>${anchor("sec-a")} Names</h3>
            <ol><li><p>${anchor("ref-a")} Author. Title.</p></li></ol>
            <ul><li><p><strong>Definition ${anchor("def-a")}</strong> Text.</p></li></ul>
            <div class="figure-static"><img src="b.png"></div><p>Figure ${anchor("fig-caption")}. A caption below.</p>
        """.trimIndent()
        val labels = cases.map { (key, case) -> Label(key, case.first, "1", "doc.body") }
        val document = ResolvedDocument(
            DocumentDescriptor.empty(), Meta.EMPTY, html, LabelIndex(labels.associateBy { it.key }),
            emptyList(), emptyMap(), emptyList()
        )

        val owners = labels.associate { label ->
            label.key to document.ownerOf(label)?.let { owner ->
                if (owner.hasClass("math-block")) "${owner.normalName()}.math-block" else owner.normalName()
            }
        }
        assertEquals(cases.mapValues { it.value.second }, owners)
        assertEquals(null, document.ownerOf(Label("missing", "figure", "1", "doc.body")))
    }
}
