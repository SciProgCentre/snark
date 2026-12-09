package space.kscience.snark.agents

import io.heapy.kotmark.node.BulletList
import io.heapy.kotmark.node.Code
import io.heapy.kotmark.node.Document
import io.heapy.kotmark.node.Heading
import io.heapy.kotmark.node.ListItem
import io.heapy.kotmark.node.Node
import io.heapy.kotmark.node.Paragraph
import io.heapy.kotmark.node.Text
import io.heapy.kotmark.renderer.markdown.markdownRenderer

// LLM generated code: the report of a comparison for the author (R1-13 T4)

/** Texts of the report in one language. */
private class ReportTexts(
    val revisionClass: String,
    val noClass: String,
    val guarantees: Map<String, String>,
    val noChange: String,
    val againstEvidence: String,
    val changed: String,
    val impact: (Int) -> String,
    val changes: Map<String, String>,
)

private val english = ReportTexts(
    revisionClass = "Revision class",
    noClass = "none",
    guarantees = mapOf(
        "surface" to "Observations, processing and claims did not change.",
        "claim" to "Observations and processing did not change.",
        "processed" to "Observations did not change.",
        "observation" to "The edit changes observations; no kind of node is guaranteed to be unchanged.",
    ),
    noChange = "No node changed.",
    againstEvidence = "The edit makes a node rest on evidence of a lower kind, so it has no class:",
    changed = "Changed nodes",
    impact = { "What the edit may change ($it nodes)" },
    changes = mapOf("changed" to "changed", "added" to "added", "removed" to "removed"),
)

private val russian = ReportTexts(
    revisionClass = "Класс правки",
    noClass = "нет",
    guarantees = mapOf(
        "surface" to "Наблюдения, обработка и утверждения не изменились.",
        "claim" to "Наблюдения и обработка не изменились.",
        "processed" to "Наблюдения не изменились.",
        "observation" to "Правка меняет наблюдения; неизменность не гарантирована ни для одного вида узлов.",
    ),
    noChange = "Ни один узел не изменился.",
    againstEvidence = "Правка заставляет узел опираться на свидетельство более низкого вида, поэтому класса у неё нет:",
    changed = "Изменённые узлы",
    impact = { "Что может задеть правка (узлов: $it)" },
    changes = mapOf("changed" to "изменён", "added" to "добавлен", "removed" to "удалён"),
)

private val markdown = markdownRenderer { }

private fun paragraph(vararg nodes: Node) = Paragraph().apply { nodes.forEach(::appendChild) }

private fun heading(level: Int, text: String) = Heading().apply { this.level = level; appendChild(Text(text)) }

private fun bullets(items: List<List<Node>>) = BulletList().apply {
    marker = "-"
    items.forEach { nodes -> appendChild(ListItem().apply { appendChildBlock(paragraph(*nodes.toTypedArray())) }) }
}

/**
 * The comparison as Markdown for the author, to quote in an answer to reviewers: the class of the edit with what it
 * guarantees (at class k no node of a higher kind changed), the changed nodes and ↑Δ with paths. [language] is
 * `ru` for Russian; any other gives English.
 */
public fun VersionComparison.toMarkdown(language: String? = null): String {
    val texts = if (language == "ru") russian else english
    val document = Document()
    document.appendChild(heading(2, "${texts.revisionClass}: ${revisionClass ?: texts.noClass}"))
    when {
        revisionClass != null -> document.appendChild(paragraph(Text(texts.guarantees.getValue(revisionClass))))
        newViolations.isNotEmpty() -> {
            document.appendChild(paragraph(Text(texts.againstEvidence)))
            document.appendChild(bullets(newViolations.map { listOf(Text(it.message)) }))
        }
        else -> document.appendChild(paragraph(Text(texts.noChange)))
    }
    if (delta.isNotEmpty()) {
        document.appendChild(heading(3, texts.changed))
        document.appendChild(bullets(delta.map { change ->
            listOf(Code(change.key), Text(" (${change.type}, ${change.kind ?: "—"}): ${texts.changes[change.change] ?: change.change}"))
        }))
    }
    if (impact.isNotEmpty()) {
        document.appendChild(heading(3, texts.impact(impact.size)))
        document.appendChild(bullets(impact.map { node ->
            listOf(Code(node.node.key), Text(" — "), Code(node.path.joinToString(" → ")))
        }))
    }
    return markdown.render(document)
}
