package space.kscience.snark.check

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

// LLM generated code: explanations of diagnostic codes for `diagnostic.explain` (R0-11 T3)

/**
 * What a diagnostic code means.
 *
 * @param check the check that reports the code; `null` for codes of the runner
 * @param summary what the result says
 * @param cause the typical reason
 * @param fix how to fix it
 */
@Serializable
public data class DiagnosticExplanation(
    val code: String,
    val check: String? = null,
    val summary: String,
    val cause: String,
    val fix: String,
)

/** Explanations of every code that a check report can hold: the checks of the catalog and the codes they pass on. */
public object DiagnosticCatalog {
    public val explanations: Map<String, DiagnosticExplanation> by lazy {
        val text = DiagnosticCatalog::class.java.getResource("diagnostics.json")!!.readText()
        Json.decodeFromString(ListSerializer(DiagnosticExplanation.serializer()), text).associateBy { it.code }
    }

    /** The explanation of [code], or `null` if the code is unknown. */
    public fun explain(code: String): DiagnosticExplanation? = explanations[code]
}
