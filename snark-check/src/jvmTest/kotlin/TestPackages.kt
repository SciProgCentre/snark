package space.kscience.snark.check

import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.dataforge.meta.Meta
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.html.document.BibliographyEntry
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.DocumentDescriptor
import space.kscience.snark.html.document.Label
import space.kscience.snark.html.document.LabelIndex
import space.kscience.snark.html.document.ReferenceUse
import space.kscience.snark.html.document.ResolvedDocument
import space.kscience.snark.pkg.JournalProfile
import space.kscience.snark.pkg.readPackage
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

// LLM generated code: packages and profiles for check tests

/**
 * A check context for a package with the [manifest] (YAML without `fragments`; one fragment `body` is added) and a
 * profile with the [profile] text, both written into [root]. [files] adds files to the package before it is
 * read. The [document] stands for the rendered package: by default it is empty.
 */
internal fun checkContext(
    root: Path,
    manifest: String,
    profile: String = "id: demo-journal\nversion: 1\n",
    files: (packageRoot: Path) -> Unit = {},
    document: ResolvedDocument = document(""),
): CheckContext {
    val packageRoot = root.resolve("package").createDirectories()
    packageRoot.resolve("document.yaml").writeText(manifest.trimEnd() + "\nfragments:\n  - { type: data, name: body }\n")
    packageRoot.resolve("body.md").writeText("Text.\n")
    files(packageRoot)
    val profileRoot = root.resolve("profile").createDirectories()
    profileRoot.resolve("profile.yaml").writeText(profile)
    val pkg = Context { plugin(SnarkHtml) }.request(SnarkHtml).readPackage(packageRoot)
    return CheckContext(pkg, JournalProfile.read(profileRoot), document, offline = true)
}

/** A rendered document with the [body], [labels], [references], rendering [diagnostics] and [bibliography]. */
internal fun document(
    body: String,
    labels: List<Label> = emptyList(),
    references: List<ReferenceUse> = emptyList(),
    diagnostics: List<Diagnostic> = emptyList(),
    bibliography: List<BibliographyEntry> = emptyList(),
): ResolvedDocument = ResolvedDocument(
    DocumentDescriptor.empty(), Meta.EMPTY, body, LabelIndex(labels.associateBy { it.key }), references, emptyMap(),
    diagnostics, bibliography,
)
