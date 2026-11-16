package space.kscience.snark.check

import kotlinx.html.*
import kotlinx.html.stream.appendHTML
import space.kscience.snark.html.document.Severity

// LLM generated code: the HTML check report of R0-07 T7

private val STYLE = """
    :root { --text: #1f2933; --muted: #616e7c; --line: #d9dee3; --page: #ffffff; --head: #f5f7fa;
            --error: #b42318; --warning: #9a6700; --info: #175cd3; --notrun: #616e7c; --ok: #067647; }
    @media (prefers-color-scheme: dark) {
        :root { --text: #e4e7eb; --muted: #9aa5b1; --line: #3e4c59; --page: #1f2933; --head: #323f4b;
                --error: #f97066; --warning: #fdb022; --info: #84adff; --notrun: #9aa5b1; --ok: #47cd89; }
    }
    body { margin: 0; background: var(--page); color: var(--text); font: 15px/1.5 system-ui, sans-serif; }
    main { max-width: 1100px; margin: 0 auto; padding: 24px 16px; }
    h1 { font-size: 1.5rem; margin: 0 0 12px; }
    h2 { font-size: 1.15rem; margin: 28px 0 8px; text-transform: capitalize; }
    dl.meta { display: grid; grid-template-columns: max-content 1fr; gap: 2px 16px; margin: 0 0 16px; color: var(--muted); }
    dl.meta dt { font-weight: 600; } dl.meta dd { margin: 0; overflow-wrap: anywhere; }
    .summary { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; }
    .badge { border: 1px solid var(--line); border-radius: 999px; padding: 2px 12px; }
    .level { font-weight: 700; color: var(--ok); } .level.none { color: var(--error); }
    table { width: 100%; border-collapse: collapse; }
    th, td { text-align: left; vertical-align: top; padding: 6px 8px; border-bottom: 1px solid var(--line); }
    th { background: var(--head); font-weight: 600; }
    td.severity { font-weight: 700; white-space: nowrap; }
    .error .severity { color: var(--error); } .warning .severity { color: var(--warning); }
    .info .severity { color: var(--info); } .not_run .severity { color: var(--notrun); }
    code { font-size: 0.9em; } .hint { color: var(--muted); margin-top: 2px; }
    .table-scroll { overflow-x: auto; }
""".trimIndent()

private fun Severity.key(): String = name.lowercase()

/**
 * The report as one HTML page with its styles inside and no other resources, so it can be sent as one file: the
 * summary, the reproducibility level and the results by group, each with its place, message and hint.
 */
public fun CheckReport.toHtml(): String = buildString {
    append("<!DOCTYPE html>\n")
    appendHTML(prettyPrint = true).html {
        lang = "en"
        head {
            meta(charset = "utf-8")
            meta(name = "viewport", content = "width=device-width, initial-scale=1")
            title("Check report: $packageId")
            style { unsafe { +STYLE } }
        }
        body {
            main {
                h1 { +"Check report: $packageId" }
                dl("meta") {
                    fun row(name: String, value: String) { dt { +name }; dd { +value } }
                    row("Version", versionHash)
                    row("Journal profile", profile)
                    row("Tool", tool)
                    row("Network data", dataDate ?: "not used")
                }
                div("summary") {
                    span("badge level" + if (level == "none") " none" else "") { +"Reproducibility level: $level" }
                    summary.forEach { (severity, count) -> span("badge ${severity.key()}") { +"${severity.key()}: $count" } }
                }
                if (results.isEmpty()) p { +"No problems found." }
                results.groupBy { it.group }.forEach { (group, groupResults) ->
                    section {
                        h2 { +group }
                        div("table-scroll") {
                            table {
                                thead {
                                    tr { listOf("Severity", "Check", "Code", "Place", "Message").forEach { th { +it } } }
                                }
                                tbody {
                                    groupResults.forEach { result ->
                                        val diagnostic = result.diagnostic
                                        tr("result ${diagnostic.severity.key()}") {
                                            td("severity") { +diagnostic.severity.key().replace('_', ' ') }
                                            td { code { +result.check } }
                                            td { code { +diagnostic.code } }
                                            td {
                                                +(diagnostic.location?.let { location ->
                                                    location.fragment + (location.line?.let { ", line $it" } ?: "")
                                                } ?: "—")
                                            }
                                            td {
                                                div { +diagnostic.message }
                                                diagnostic.hint?.let { div("hint") { +it } }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
