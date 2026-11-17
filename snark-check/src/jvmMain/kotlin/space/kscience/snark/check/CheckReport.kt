package space.kscience.snark.check

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.string
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.Location
import space.kscience.snark.html.document.Severity
import kotlin.coroutines.cancellation.CancellationException

// LLM generated code: the check report and the check runner of R0-07 T1

/**
 * A diagnostic with the check that reported it.
 */
public data class CheckResult(val check: String, val group: String, val diagnostic: Diagnostic)

/**
 * The result of checking a package: the same for an author and for an editor.
 *
 * @param profile the journal profile as `id@version`
 * @param tool the version of SNARK
 * @param results sorted by group, code and location
 * @param summary the number of results of every severity, in the order of [Severity]
 * @param level the reproducibility level reached: `U0`, `U1` or `none`
 * @param dataDate the date of the oldest network response the checks used (`YYYY-MM-DD`, cached responses keep
 * the date they were received), or `null` if no check used the network
 */
public class CheckReport(
    public val schemaVersion: Int,
    public val packageId: String,
    public val versionHash: String,
    public val profile: String,
    public val tool: String,
    public val results: List<CheckResult>,
    public val summary: Map<Severity, Int>,
    public val level: String,
    public val dataDate: String? = null,
) {
    public companion object {
        public const val SCHEMA_VERSION: Int = 1

        /** The version of SNARK that writes reports. */
        public val TOOL: String by lazy {
            CheckReport::class.java.getResource("version.txt")?.readText()?.trim()?.let { "snark-$it" } ?: "snark"
        }
    }
}

/** The order of results: by group, code and location, so that the same package always gives the same report. */
private val resultOrder: Comparator<CheckResult> = compareBy<CheckResult>(
    { it.group }, { it.diagnostic.code }, { it.diagnostic.location?.fragment ?: "" },
    { it.diagnostic.location?.line ?: -1 }, { it.check }, { it.diagnostic.severity }, { it.diagnostic.message },
)

/**
 * Runs [checks] on the package of [context] and collects a report.
 *
 * The journal profile sets the severity of a check (`checks.<id>.severity`); `off` does not run it. A network check
 * gives one `NOT_RUN` result offline or when the network fails, never a pass. A check that fails with an exception
 * is reported as `check.failed`.
 *
 * @param onCheck called before each check with the number of checks done, their total and the check, to show
 * the progress of a long run
 */
public suspend fun runChecks(
    context: CheckContext,
    checks: Collection<PackageCheck>,
    tool: String = CheckReport.TOOL,
    onCheck: suspend (done: Int, total: Int, check: PackageCheck) -> Unit = { _, _, _ -> },
): CheckReport {
    // the dates of network responses give the date of the data in the report
    val http = RecordingCheckHttp(context.http)
    val checkContext = context.copy(http = http)
    // checks that ran: not switched off and not skipped offline
    val ran = mutableSetOf<String>()
    val sorted = checks.sortedBy { it.id }
    val results = sorted.withIndex().flatMap { (index, check) ->
        onCheck(index, sorted.size, check)
        val config = context.profile.checkConfig(check.id)
        val configured = config["severity"].string?.lowercase()
        if (configured == "off") return@flatMap emptyList()
        if (!(check.network && context.offline)) ran += check.id
        val severity = configured?.let { SEVERITIES[it] }

        val diagnostics = if (check.network && context.offline) {
            listOf(notRun(check, "it needs the network and the check is offline"))
        } else try {
            check.run(checkContext, config)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (check.network) listOf(notRun(check, "the network failed: ${e.message ?: e}"))
            else listOf(failed(check, e))
        }

        val configProblem = if (configured != null && severity == null) listOf(
            Diagnostic(
                "check.config", Severity.WARNING,
                "The journal profile gives the check '${check.id}' an unknown severity '$configured'.", null,
                hint = "Use one of error, warning, info or off in `checks.${check.id}.severity` of the profile.",
            )
        ) else emptyList()

        (diagnostics.map { diagnostic ->
            // a check that did not run stays not run, whatever severity the profile gives
            if (severity == null || diagnostic.severity == Severity.NOT_RUN) diagnostic
            else diagnostic.copy(severity = severity)
        } + configProblem).map { CheckResult(check.id, check.group, it) }
    }.sortedWith(resultOrder)

    return CheckReport(
        schemaVersion = CheckReport.SCHEMA_VERSION,
        packageId = context.pkg.descriptor.id,
        versionHash = context.pkg.versionHash,
        profile = "${context.profile.id}@${context.profile.version}",
        tool = tool,
        results = results,
        summary = Severity.entries.associateWith { severity -> results.count { it.diagnostic.severity == severity } },
        level = reproducibilityLevel(results, ran),
        dataDate = http.oldestDate,
    )
}

/**
 * The reproducibility level the results show. `U0`: `manifest.required`, `declarations.present` and
 * `artifacts.license` ran, the `manifest` and `declarations` groups have no `ERROR` and `artifacts.license` reports
 * nothing. `U1`: in addition `artifacts.immutable` ran and reports nothing. A level is never claimed for a check
 * that did not run, so switching a check off can't raise it.
 */
internal fun reproducibilityLevel(results: List<CheckResult>, ran: Set<String>): String {
    fun reports(check: String) = results.any { it.check == check && it.diagnostic.severity != Severity.NOT_RUN }
    val u0 = ran.containsAll(listOf("manifest.required", "declarations.present", "artifacts.license")) &&
            results.none { it.group in setOf("manifest", "declarations") && it.diagnostic.severity == Severity.ERROR } &&
            !reports("artifacts.license")
    return when {
        !u0 -> "none"
        "artifacts.immutable" in ran && !reports("artifacts.immutable") -> "U1"
        else -> "U0"
    }
}

private val SEVERITIES = mapOf("error" to Severity.ERROR, "warning" to Severity.WARNING, "info" to Severity.INFO)

private fun notRun(check: PackageCheck, reason: String) = Diagnostic(
    check.id, Severity.NOT_RUN, "The check '${check.id}' was not run: $reason.", null,
    hint = "Run the checks with network access to get this result.",
)

private fun failed(check: PackageCheck, e: Exception) = Diagnostic(
    "check.failed", Severity.ERROR, "The check '${check.id}' failed: ${e.message ?: e}.", null,
    hint = "Report the problem to the authors of the check; the other checks are not affected.",
)

/** @param line line in the fragment source, if known */
@Serializable
public data class CheckLocationData(val fragment: String, val line: Int? = null)

/** One result of a report in its JSON form; [severity] is `error`, `warning`, `info` or `not_run`. */
@Serializable
public data class CheckResultData(
    val check: String,
    val group: String,
    val code: String,
    val severity: String,
    val message: String,
    val location: CheckLocationData? = null,
    val hint: String? = null,
)

/**
 * The JSON form of a [CheckReport], described by `docs/report.schema.json`: the file `toJson()` writes and the
 * output of the operation `package.check`. Severities are in lower case, as in a profile.
 */
@Serializable
public data class CheckReportData(
    val schemaVersion: Int,
    val packageId: String,
    val versionHash: String,
    val profile: String,
    val tool: String,
    val results: List<CheckResultData>,
    val summary: Map<String, Int>,
    val level: String,
    val dataDate: String? = null,
)

private fun Severity.key(): String = name.lowercase()

/** The report in its JSON form. */
public fun CheckReport.toData(): CheckReportData = CheckReportData(
    schemaVersion = schemaVersion,
    packageId = packageId,
    versionHash = versionHash,
    profile = profile,
    tool = tool,
    results = results.map { result ->
        val diagnostic = result.diagnostic
        CheckResultData(
            result.check, result.group, diagnostic.code, diagnostic.severity.key(), diagnostic.message,
            diagnostic.location?.let { CheckLocationData(it.fragment, it.line) }, diagnostic.hint,
        )
    },
    summary = summary.entries.associate { (severity, count) -> severity.key() to count },
    level = level,
    dataDate = dataDate,
)

// absent values are left out, so the file has only the fields that have a value
private val json = Json { prettyPrint = true; explicitNulls = false }

/** The report as JSON (see [CheckReportData]). The same report gives the same text. */
public fun CheckReport.toJson(): String = json.encodeToString(CheckReportData.serializer(), toData()) + "\n"

/**
 * The report of its JSON form, the inverse of [toData]: a caller that gets the report as data (from the operation
 * `package.check`) writes it in every format.
 */
public fun CheckReportData.toReport(): CheckReport {
    fun severity(key: String) = Severity.entries.firstOrNull { it.key() == key }
        ?: throw IllegalArgumentException("Unknown severity '$key' in a check report.")
    return CheckReport(
        schemaVersion = schemaVersion,
        packageId = packageId,
        versionHash = versionHash,
        profile = profile,
        tool = tool,
        results = results.map { result ->
            CheckResult(
                result.check, result.group,
                Diagnostic(
                    result.code, severity(result.severity), result.message,
                    result.location?.let { Location(it.fragment, it.line) }, result.hint,
                ),
            )
        },
        summary = Severity.entries.associateWith { summary[it.key()] ?: 0 },
        level = level,
        dataDate = dataDate,
    )
}
