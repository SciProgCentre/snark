package space.kscience.snark.check

import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.misc.DfType
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.ResolvedDocument
import space.kscience.snark.pkg.JournalProfile
import space.kscience.snark.pkg.ResearchPackage

// LLM generated code: the check API of R0-07 T1

/**
 * A response of the network as checks see it.
 *
 * @param date the date of the data, `YYYY-MM-DD`; a cached response keeps the date it was received
 */
public data class CheckHttpResponse(val status: Int, val body: String, val date: String)

/**
 * The network for checks. It is a parameter of a check run, so tests give a stub with saved responses.
 */
public fun interface CheckHttp {
    /** Requests [url]; fails with an exception if the network can't be reached. */
    public suspend fun get(url: String): CheckHttpResponse

    /** Requests the headers of [url] only; the body of the response is empty. By default it is [get]. */
    public suspend fun head(url: String): CheckHttpResponse = get(url)

    public companion object {
        /** No network: every request fails, so network checks are reported as not run. */
        public val NONE: CheckHttp = CheckHttp { url -> throw java.io.IOException("No network for '$url'") }
    }
}

/**
 * Everything a check may look at.
 *
 * @param document the package rendered in strict mode; checks take the diagnostics of rendering from it
 * @param offline network checks are not run
 */
public data class CheckContext(
    val pkg: ResearchPackage,
    val profile: JournalProfile,
    val document: ResolvedDocument,
    val offline: Boolean,
    val http: CheckHttp = CheckHttp.NONE,
)

/**
 * One check of the catalog. A check is provided by a context plugin as content of type [DF_TYPE].
 *
 * A check reports problems with the severity it considers right; the journal profile may change it
 * (`checks.<id>.severity`: `error`, `warning`, `info` or `off`). Every `ERROR` and `WARNING` must have a hint.
 */
@DfType(PackageCheck.DF_TYPE)
public interface PackageCheck {
    /** Stable identifier, for example `cite.doi.exists`. */
    public val id: String

    /** `manifest`, `structure`, `references`, `artifacts` or `declarations`. */
    public val group: String

    /** The check needs the network: it is not run offline. */
    public val network: Boolean

    /**
     * @param config settings of this check from the journal profile (`checks.<id>`), empty if there are none
     */
    public suspend fun run(context: CheckContext, config: Meta): List<Diagnostic>

    public companion object {
        public const val DF_TYPE: String = "snark.check"
    }
}
