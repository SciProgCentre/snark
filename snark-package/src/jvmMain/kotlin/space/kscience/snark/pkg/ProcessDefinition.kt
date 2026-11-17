package space.kscience.snark.pkg

import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.getIndexed
import space.kscience.dataforge.meta.int
import space.kscience.dataforge.meta.string
import space.kscience.dataforge.meta.stringList
import space.kscience.dataforge.names.asName
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.Location
import space.kscience.snark.html.document.Severity
import java.time.Duration
import java.time.Period

// LLM generated code: the process section of a journal profile and its validation (R0-11 T8, concept 5.4)

/**
 * The editorial processes of a journal, `process` of its profile (`docs/schemas/process.schema.json`): each
 * process by its name has states, transitions, roles and deadlines. In R0 processes are only described and
 * validated; they are run from R2.
 *
 * ```yaml
 * process:
 *   review:
 *     states: [submitted, screening, in-review, decision]
 *     transitions:
 *       - { from: submitted, to: screening, by: system }
 *       - { from: screening, to: in-review, by: editor, effect: DECIDE }
 *     roles:
 *       editor: { may: [decision.make], fill: [human] }
 *     deadlines: { review: P21D }
 * ```
 */
public object ProcessDefinition {
    /** The section of the profile. */
    public const val KEY: String = "process"

    /** Who may fill a role. */
    public val FILL: List<String> = listOf("human", "agent", "team")

    /** Effects of operations, as in the operation catalog. */
    public val EFFECTS: List<String> = listOf("READ", "DERIVE", "PROPOSE", "DECIDE")

    /** The actor of a transition that no role makes. */
    public const val SYSTEM: String = "system"

    public const val CODE: String = "process.invalid"

    /** The problems of the processes of [profile]; none if the profile has no `process`. */
    public fun validate(profile: JournalProfile): List<Diagnostic> =
        validate(profile.meta[KEY], profile.root?.resolve(JournalProfile.MANIFEST_FILE)?.toString() ?: "profile")

    /** The problems of the `process` section [section]; [source] names the profile file in the locations. */
    public fun validate(section: Meta?, source: String = "profile.yaml"): List<Diagnostic> {
        if (section == null) return emptyList()
        val problems = mutableListOf<Diagnostic>()
        section.items.entries.sortedBy { it.key.toString() }.forEach { (token, process) ->
            val name = token.toString()
            fun report(message: String, hint: String) {
                problems += Diagnostic(CODE, Severity.ERROR, "Process '$name': $message", Location(source), hint)
            }

            val states = process["states"].stringList.orEmpty()
            if (states.isEmpty()) report("it has no `states`.", "List the states of the process: `states: [submitted, …]`.")
            states.groupBy { it }.filterValues { it.size > 1 }.keys.forEach {
                report("the state '$it' is listed twice.", "List each state once.")
            }
            val roles = process["roles"]?.items.orEmpty()
            roles.forEach { (roleToken, role) ->
                val roleName = roleToken.toString()
                val fill = role["fill"].stringList.orEmpty()
                if (fill.isEmpty()) report("the role '$roleName' has no `fill`.", "Say who may fill it: ${FILL.joinToString()}.")
                fill.filterNot { it in FILL }.forEach {
                    report("the role '$roleName' is filled by '$it'.", "Use ${FILL.joinToString()}.")
                }
                role["min"]?.items.orEmpty().forEach { (kind, count) ->
                    if (kind.toString() !in fill) report(
                        "the role '$roleName' requires a minimum of '$kind', which may not fill it.",
                        "Add '$kind' to `fill` or remove it from `min`.",
                    )
                    if ((count.int ?: 0) < 1) report("the minimum of '$kind' in the role '$roleName' is not a positive number.", "Write a number from 1.")
                }
            }
            process.getIndexed("transitions".asName()).values.forEachIndexed { index, transition ->
                listOf("from", "to").forEach { end ->
                    val state = transition[end].string
                    if (state == null) report("transition ${index + 1} has no `$end`.", "Name a state of the process.")
                    else if (state !in states) report("transition ${index + 1} has the unknown state '$state'.", "Use one of ${states.joinToString()}.")
                }
                transition["by"].string?.let { by ->
                    if (by != SYSTEM && by !in roles.keys.map { it.toString() }) report(
                        "transition ${index + 1} is made by '$by', which is not a role of the process.",
                        "Use `$SYSTEM` or a role of `roles`.",
                    )
                }
                transition["effect"].string?.let { effect ->
                    if (effect !in EFFECTS) report("transition ${index + 1} has the effect '$effect'.", "Use ${EFFECTS.joinToString()}.")
                }
            }
            process["deadlines"]?.items.orEmpty().forEach { (key, value) ->
                val text = value.string.orEmpty()
                val valid = runCatching { Period.parse(text) }.isSuccess || runCatching { Duration.parse(text) }.isSuccess
                if (!valid) report("the deadline '$key' is '$text', not an ISO-8601 duration.", "Write a duration such as P21D or PT48H.")
            }
        }
        return problems
    }
}
