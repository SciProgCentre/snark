package space.kscience.snark.check

import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.boolean
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.string
import space.kscience.dataforge.meta.stringList
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.Severity

// LLM generated code: the artifact and declaration checks of R0-07 T4

/** The name of an artifact in messages: its description or its number. */
private fun artifactName(index: Int, description: String?): String =
    "artifact ${index + 1}" + (description?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "")

/**
 * `artifacts.immutable`: the `ref` of every artifact names one version that can't change: a DOI, a Software
 * Heritage identifier (SWHID) or a URL with a full commit hash. A branch, a tag or a plain URL can move.
 */
public object ArtifactsImmutableCheck : PackageCheck {
    override val id: String = "artifacts.immutable"
    override val group: String = "artifacts"
    override val network: Boolean = false

    private val DOI = Regex("""(?i)(doi:|https?://(dx\.)?doi\.org/)?10\.\d{4,9}/\S+""")
    private val SWHID = Regex("""swh:1:(cnt|dir|rev|rel|snp):[0-9a-f]{40}(;.*)?""")

    /** A path segment or query value of 40 (SHA-1) or 64 (SHA-256) hexadecimal digits: a commit, not a branch. */
    private val COMMIT = Regex("""[/=@][0-9a-f]{40}([0-9a-f]{24})?(?![0-9a-f])""")

    internal fun isImmutable(ref: String): Boolean =
        DOI.matches(ref) || SWHID.matches(ref) || (ref.startsWith("https://") && COMMIT.containsMatchIn(ref))

    override suspend fun run(context: CheckContext, config: Meta): List<Diagnostic> =
        context.pkg.descriptor.artifacts.mapIndexedNotNull { index, artifact ->
            val ref = artifact.ref?.trim().orEmpty()
            if (isImmutable(ref)) return@mapIndexedNotNull null
            val name = artifactName(index, artifact.description)
            manifestProblem(
                id, Severity.ERROR,
                if (ref.isEmpty()) "The $name has no reference." else "The reference '$ref' of the $name can change.",
                "Refer to one version: a DOI, a SWHID or a URL with the full commit hash, not a branch or a tag.",
            )
        }
}

/** `artifacts.license`: every artifact names its license. */
public object ArtifactsLicenseCheck : PackageCheck {
    override val id: String = "artifacts.license"
    override val group: String = "artifacts"
    override val network: Boolean = false

    override suspend fun run(context: CheckContext, config: Meta): List<Diagnostic> =
        context.pkg.descriptor.artifacts.mapIndexedNotNull { index, artifact ->
            if (!artifact.license.isNullOrBlank()) null else manifestProblem(
                id, Severity.WARNING, "The ${artifactName(index, artifact.description)} has no license.",
                "Give the artifact an SPDX `license`, for example `MIT` for code or `CC-BY-4.0` for data.",
            )
        }
}

/**
 * `declarations.present`: the manifest has the declarations the journal requires. They are listed in `required`
 * of the check settings (`ai`, `conflicts`, `funding`, `dataAvailability`, `codeAvailability`); without it, the
 * `declarations.*` paths of `required` in the profile are used.
 */
public object DeclarationsPresentCheck : PackageCheck {
    override val id: String = "declarations.present"
    override val group: String = "declarations"
    override val network: Boolean = false

    override suspend fun run(context: CheckContext, config: Meta): List<Diagnostic> {
        val required = config["required"].stringList ?: context.profile.requiredPaths
            .map { it.toString() }.filter { it.startsWith("declarations.") }.map { it.removePrefix("declarations.") }
        val declarations = context.pkg.descriptor.declarations ?: Meta.EMPTY
        return required.filter { declarations[it]?.hasContent() != true }.map { name ->
            manifestProblem(
                id, Severity.ERROR, "The manifest has no '$name' declaration, which the journal requires.",
                "Add `declarations.$name` to document.yaml.",
            )
        }
    }
}

/**
 * `declarations.ai`: if the authors used AI tools (`declarations.ai.used: true`), the declaration has a statement
 * and names the tools (`declarations.ai.tools`).
 */
public object DeclarationsAiCheck : PackageCheck {
    override val id: String = "declarations.ai"
    override val group: String = "declarations"
    override val network: Boolean = false

    override suspend fun run(context: CheckContext, config: Meta): List<Diagnostic> {
        val ai = context.pkg.descriptor.declarations?.get("ai") ?: return emptyList()
        if (ai["used"].boolean != true) return emptyList()
        return buildList {
            if (ai["statement"].string.isNullOrBlank()) add(
                manifestProblem(
                    id, Severity.ERROR, "The AI declaration says AI tools were used but has no statement.",
                    "Describe in `declarations.ai.statement` what the tools did.",
                )
            )
            if (ai["tools"].stringList.orEmpty().none { it.isNotBlank() }) add(
                manifestProblem(
                    id, Severity.ERROR, "The AI declaration says AI tools were used but names none.",
                    "List the tools with their versions in `declarations.ai.tools`.",
                )
            )
        }
    }
}

/** The checks of the `artifacts` group that work without the network and of the `declarations` group. */
public val artifactChecks: List<PackageCheck> =
    listOf(ArtifactsImmutableCheck, ArtifactsLicenseCheck, DeclarationsPresentCheck, DeclarationsAiCheck)
