package space.kscience.snark.math

import space.kscience.dataforge.misc.DfType

/**
 * A formula as the author wrote it.
 *
 * @param tex TeX source without the `$` delimiters
 * @param display `true` for a display formula, `false` for an inline one
 */
public data class MathSource(val tex: String, val display: Boolean)

/**
 * The result of rendering one [MathSource].
 */
public sealed interface MathResult {
    /** @param mathml the content of a `math` element, without the element itself */
    public data class Ok(val mathml: String) : MathResult

    /** @param message the reason given by the renderer */
    public data class Failed(val message: String) : MathResult
}

/**
 * An engine that turns TeX into MathML at build time.
 *
 * A renderer is provided by a context plugin as content of type [DF_TYPE].
 */
@DfType(MathRenderer.DF_TYPE)
public interface MathRenderer {
    /** Name and version of the engine, for example `pandoc-3.1.11`. It is a part of the cache key. */
    public val id: String

    /**
     * Render [sources] in one batch. The result has one item per source, in the same order.
     */
    public suspend fun render(sources: List<MathSource>): List<MathResult>

    public companion object {
        public const val DF_TYPE: String = "snark.mathRenderer"
    }
}

/**
 * Render [sources] taking known formulas from [cache]. Formulas missing in the cache are rendered in one batch,
 * each distinct formula once, and successful results are stored.
 */
public suspend fun MathRenderer.render(sources: List<MathSource>, cache: MathCache): List<MathResult> {
    val known: MutableMap<MathSource, MathResult> = HashMap()
    val missing = sources.distinct().filter { source ->
        val cached = cache[id, source]
        if (cached != null) known[source] = MathResult.Ok(cached)
        cached == null
    }
    if (missing.isNotEmpty()) {
        val rendered = render(missing)
        check(rendered.size == missing.size) {
            "Math renderer '$id' returned ${rendered.size} results for ${missing.size} formulas"
        }
        missing.zip(rendered).forEach { (source, result) ->
            if (result is MathResult.Ok) cache[id, source] = result.mathml
            known[source] = result
        }
    }
    return sources.map { known.getValue(it) }
}
