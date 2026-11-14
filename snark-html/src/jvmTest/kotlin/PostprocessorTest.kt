package space.kscience.snark.html

import kotlinx.html.a
import kotlinx.html.code
import kotlinx.html.img
import kotlinx.html.p
import space.kscience.snark.TextProcessor
import kotlin.test.Test
import kotlin.test.assertEquals

class PostprocessorTest {

    @Test
    fun textIsEscapedBeforeProcessingAndCodeIsSkipped() {
        val html = renderInPage {
            postprocess(TextProcessor { text -> text.toString().replace("x", "<b>y</b>") }) {
                p { +"a < x" }
                p { +"a < b" }
                code { +"x < b" }
            }
        }
        // the processor may return HTML, the source text is escaped; text inside <code> is not processed
        assertEquals("<p>a &lt; <b>y</b></p><p>a &lt; b</p><code>x &lt; b</code>", html)
    }

    @Test
    fun snarkLinksAreResolvedInAttributes() {
        val html = renderInPage {
            postprocess {
                a(href = "snark://page/a.b") { +"page" }
                img(src = "snark://ref/x.png")
            }
        }
        assertEquals(
            """<a href="http://test/a/b.html">page</a><img src="http://test/x.png">""",
            html
        )
    }
}
