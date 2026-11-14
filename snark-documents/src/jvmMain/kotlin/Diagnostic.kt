package space.kscience.snark.html.document

/**
 * Severity of a [Diagnostic]. [NOT_RUN] marks a check that could not be performed.
 */
public enum class Severity { ERROR, WARNING, INFO, NOT_RUN }

/**
 * A place in the document sources.
 *
 * @param fragment name of the fragment in the data tree
 * @param line line in the fragment source, if known
 */
public data class Location(val fragment: String, val line: Int? = null)

/**
 * A problem found while a document is rendered or checked. All modules report problems with this structure.
 *
 * @param code stable identifier of the problem kind, for example `ref.unknown`
 * @param message one sentence in English
 * @param hint how to fix the problem
 */
public data class Diagnostic(
    val code: String,
    val severity: Severity,
    val message: String,
    val location: Location?,
    val hint: String? = null,
)

/**
 * A labelled item of a document.
 *
 * @param key logical name, equal to the element id
 * @param counter counter that numbers the item: `figure`, `section[2]`, `reference`
 * @param number number as shown to the reader
 * @param fragment data name of the fragment that defines the item
 */
public data class Label(
    val key: String,
    val counter: String,
    val number: String,
    val fragment: String,
)
