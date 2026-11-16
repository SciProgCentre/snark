package space.kscience.snark.check

import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.dataforge.meta.Meta
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.html.document.DocumentDescriptor
import space.kscience.snark.html.document.LabelIndex
import space.kscience.snark.html.document.ResolvedDocument
import space.kscience.snark.pkg.JournalProfile
import space.kscience.snark.pkg.readPackage
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

// LLM generated code: packages and profiles for check tests

/**
 * A check context for a package with the [manifest] (YAML without `fragments`; one fragment `body` is added) and a
 * profile with the [profile] text, both written into [root]. The document is empty: manifest checks don't need it.
 */
internal fun checkContext(root: Path, manifest: String, profile: String = "id: demo-journal\nversion: 1\n"): CheckContext {
    val packageRoot = root.resolve("package").createDirectories()
    packageRoot.resolve("document.yaml").writeText(manifest.trimEnd() + "\nfragments:\n  - { type: data, name: body }\n")
    packageRoot.resolve("body.md").writeText("Text.\n")
    val profileRoot = root.resolve("profile").createDirectories()
    profileRoot.resolve("profile.yaml").writeText(profile)
    val pkg = Context { plugin(SnarkHtml) }.request(SnarkHtml).readPackage(packageRoot)
    val document = ResolvedDocument(
        DocumentDescriptor.empty(), Meta.EMPTY, "", LabelIndex(emptyMap()), emptyList(), emptyMap(), emptyList(),
    )
    return CheckContext(pkg, JournalProfile.read(profileRoot), document, offline = true)
}
