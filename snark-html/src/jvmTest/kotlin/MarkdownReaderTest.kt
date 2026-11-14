package space.kscience.snark.html

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFalse

class MarkdownReaderTest {

    private fun render(markdown: String): String = renderInPage { fragment(MarkdownReader.readFrom(markdown)) }

    @Test
    fun linkKeepsItsDestination() {
        assertContains(render("[text](https://example.org)"), """<a href="https://example.org">text</a>""")
    }

    @Test
    fun gfmTable() {
        val html = render("| a | b |\n|---|---|\n| 1 | 2 |")
        assertContains(html, "<table>")
        assertContains(html, "<td>2</td>")
    }

    @Test
    fun mathWithoutDelimiters() {
        val html = render("Inline \$a^2\$ and\n\n\$\$\nb^2\n\$\$")
        assertContains(html, Regex("""<span class="math[^"]*">a\^2</span>"""))
        assertContains(html, Regex("""<div class="math math-block">b\^2\s*</div>"""))
        assertFalse("$" in html)
    }

    @Test
    fun templateExpressionsAreKeptVerbatim() {
        // quotes are escaped by the HTML serializer only; the text node is the expression itself
        val label = "\${label(&quot;figure&quot;, &quot;fig-a&quot;)}"
        val html = render("Figure \${label(\"figure\", \"fig-a\")} and **bold \${label(\"figure\", \"fig-a\")}**")
        assertContains(html, "Figure $label and <strong>bold $label</strong>")
    }

    @Test
    fun snarkLinksReachThePostprocessor() {
        val html = render("[page](snark://page/x) ![image](\${resolveRef(\"x.png\")})")
        // a snark: link is not touched; a template in a destination becomes a snark: link
        assertContains(html, """<a href="snark://page/x">page</a>""")
        assertContains(html, """<img src="snark://ref/x.png" alt="image">""")
    }
}
