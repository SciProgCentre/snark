package space.kscience.snark.agents

import kotlinx.io.Buffer
import kotlinx.io.writeString
import space.kscience.dataforge.io.yaml.YamlMetaFormat
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.getIndexed
import space.kscience.dataforge.meta.string
import space.kscience.dataforge.meta.stringList
import space.kscience.dataforge.names.asName
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.Location
import space.kscience.snark.html.document.Severity
import java.nio.file.Path
import kotlin.io.path.name
import kotlin.io.path.readText

// LLM generated code: the agent manifest v0 and its validation (R0-11 T7, concept 10.2)

/**
 * An agent or a team of agents described by `agent.yaml` (format `snark.agent/v0`, `docs/schemas/agent.schema.json`).
 * The manifest is only described and validated in R0: agents are not run by the platform yet.
 *
 * @param meta the manifest as read
 * @param diagnostics the problems of the manifest; it is valid if none is an error
 */
public class AgentManifest(public val meta: Meta, public val diagnostics: List<Diagnostic>) {

    public val id: String? get() = meta["id"].string
    public val kind: String? get() = meta["kind"].string
    public val scopes: List<String> get() = meta["scopes"].stringList.orEmpty()

    /** The manifest has no error; warnings and reserved rights are allowed. */
    public val valid: Boolean get() = diagnostics.none { it.severity == Severity.ERROR }

    public companion object {
        /** The value of `schema` of a v0 manifest. */
        public const val SCHEMA: String = "snark.agent/v0"

        public val KINDS: List<String> = listOf("agent", "team")
        public val ROLES: List<String> = listOf(
            "author-assistant", "screener", "reviewer", "reference-checker", "reproducer", "meta-reviewer",
            "reader-assistant", "copyeditor",
        )

        /** The rights of v0. */
        public val SCOPES: List<String> = listOf(
            "package.read", "package.check", "package.build", "review.read", "review.comment.write",
            "review.report.write", "thread.write", "submission.read", "sandbox.exec",
        )

        /** The rights the platform grants today; the others are accepted and reported as reserved. */
        public val AVAILABLE_SCOPES: Set<String> = setOf("package.read", "package.check", "package.build")

        public val NETWORKS: List<String> = listOf("none", "crossref", "allowlist")
        public val CONNECTIONS: List<String> = listOf("builtin", "mcp-client", "container", "a2a")
        public val MODEL_VIA: List<String> = listOf("gateway", "own")
        public val OUTPUTS: List<String> =
            listOf("review-report", "diagnostics", "summary", "reviewer-suggestions", "answer")
        public val WORKFLOW_STEPS: List<String> = listOf("sequential", "parallel", "debate", "vote")

        /** The top-level fields of a manifest. */
        public val FIELDS: List<String> = listOf(
            "schema", "id", "version", "kind", "title", "description", "vendor", "roles", "scopes", "network",
            "connection", "model", "output", "limits", "price", "dataPolicy", "evaluation",
            "members", "workflow", "aggregator", "humanGates",
        )

        public const val SCHEMA_CODE: String = "agent.schema"
        public const val MISSING_CODE: String = "agent.field.missing"
        public const val INVALID_CODE: String = "agent.field.invalid"
        public const val SCOPE_UNKNOWN_CODE: String = "agent.scope.unknown"
        public const val SCOPE_RESERVED_CODE: String = "agent.scope.reserved"
        public const val UNKNOWN_FIELD_CODE: String = "agent.field.unknown"

        private val idFormat = Regex("[a-z0-9][a-z0-9._-]*")

        /** Reads and validates the manifest in [file]; a file that is not YAML gives one error. */
        public fun read(file: Path): AgentManifest {
            val meta = try {
                YamlMetaFormat.readMeta(Buffer().apply { writeString(file.readText()) })
            } catch (e: Exception) {
                return AgentManifest(
                    Meta.EMPTY,
                    listOf(Diagnostic(SCHEMA_CODE, Severity.ERROR, "The manifest is not valid YAML: ${e.message}.", Location(file.name))),
                )
            }
            return AgentManifest(meta, validate(meta, file.name))
        }

        /** The problems of the manifest [meta]; [source] names it in the locations. */
        public fun validate(meta: Meta, source: String = "agent.yaml"): List<Diagnostic> {
            val problems = mutableListOf<Diagnostic>()
            fun report(code: String, severity: Severity, message: String, hint: String) {
                problems += Diagnostic(code, severity, message, Location(source), hint)
            }

            fun missing(field: String, what: String) =
                report(MISSING_CODE, Severity.ERROR, "The manifest has no `$field`: $what.", "Add `$field` to the manifest.")

            fun oneOf(field: String, value: String?, allowed: List<String>, required: Boolean = false) {
                when {
                    value == null -> if (required) missing(field, "one of ${allowed.joinToString()}")
                    value !in allowed -> report(
                        INVALID_CODE, Severity.ERROR, "`$field` is '$value', not one of ${allowed.joinToString()}.",
                        "Use one of ${allowed.joinToString()}.",
                    )
                }
            }

            fun listOf(field: String, allowed: List<String>, required: Boolean = false) {
                val values = meta[field].stringList.orEmpty()
                if (values.isEmpty() && required) missing(field, "a list of ${allowed.joinToString()}")
                values.forEach { oneOf(field, it, allowed) }
            }

            when (val schema = meta["schema"].string) {
                null -> missing("schema", "`$SCHEMA`")
                SCHEMA -> Unit
                else -> report(SCHEMA_CODE, Severity.ERROR, "The manifest format is '$schema', not '$SCHEMA'.", "Write `schema: $SCHEMA`.")
            }
            when (val id = meta["id"].string) {
                null -> missing("id", "the identifier of the agent")
                else -> if (!idFormat.matches(id)) report(
                    INVALID_CODE, Severity.ERROR, "`id` is '$id', not an identifier.",
                    "Use lower-case letters, digits, `.`, `_` and `-`.",
                )
            }
            if (meta["version"].string.isNullOrBlank()) missing("version", "the version of the agent, such as 0.1.0")
            oneOf("kind", meta["kind"].string, KINDS, required = true)
            if (meta["title"] == null) missing("title", "a name, once or per language")
            // a person answers for every agent: decisions and authorship stay with people
            if (meta["vendor.responsible"].string.isNullOrBlank()) {
                missing("vendor.responsible", "the person accountable for the agent")
            }
            listOf("roles", ROLES, required = true)
            meta["scopes"].stringList.orEmpty().forEach { scope ->
                when (scope) {
                    !in SCOPES -> report(
                        SCOPE_UNKNOWN_CODE, Severity.ERROR, "The right '$scope' does not exist.",
                        "Use the rights of v0: ${SCOPES.joinToString()}.",
                    )

                    !in AVAILABLE_SCOPES -> report(
                        SCOPE_RESERVED_CODE, Severity.INFO, "The right '$scope' is reserved: the platform does not grant it yet.",
                        "The manifest is valid; the right is granted when the platform has it.",
                    )
                }
            }
            oneOf("network", meta["network"].string, NETWORKS)
            oneOf("connection.type", meta["connection.type"].string, CONNECTIONS, required = true)
            oneOf("model.via", meta["model.via"].string, MODEL_VIA)
            listOf("output.types", OUTPUTS)

            if (meta["kind"].string == "team") {
                val members = meta.getIndexed("members".asName()).values.toList()
                if (members.isEmpty()) missing("members", "the agents of the team")
                members.forEachIndexed { index, member ->
                    if (member["agent"].string.isNullOrBlank()) missing("members[$index].agent", "the id of the member agent")
                    if (member["role"].string.isNullOrBlank()) missing("members[$index].role", "the role of the member")
                    else oneOf("members[$index].role", member["role"].string, ROLES)
                }
                meta.getIndexed("workflow".asName()).values.forEachIndexed { index, step ->
                    oneOf("workflow[$index].type", step["type"].string, WORKFLOW_STEPS, required = true)
                }
            }

            meta.items.keys.map { it.body }.distinct().filter { it !in FIELDS }.sorted().forEach { field ->
                report(UNKNOWN_FIELD_CODE, Severity.WARNING, "The field `$field` is not a part of $SCHEMA.", "Remove it or check its name.")
            }
            return problems
        }
    }
}
