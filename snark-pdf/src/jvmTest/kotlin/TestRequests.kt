package space.kscience.snark.pdf

import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.dataforge.data.Data
import space.kscience.dataforge.io.Binary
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

// LLM generated code: requests for PDF tests

/**
 * A request for a package with the [manifest] (it must list the fragments) and a profile with the [profile] text,
 * both written into [root]; [profileFiles] adds files to the profile. The document has the [body] and [assets].
 */
internal fun pdfRequest(
    root: Path,
    body: String,
    manifest: String = "id: pdf-2026\ntitle: A test\nfragments:\n  - { type: data, name: body }\n",
    profile: String = "id: pdf-journal\nversion: 1\n",
    assets: Map<String, Data<Binary>> = emptyMap(),
    profileFiles: (Path) -> Unit = {},
): PdfRequest {
    val packageRoot = root.resolve("package").createDirectories()
    packageRoot.resolve("document.yaml").writeText(manifest)
    packageRoot.resolve("body.md").writeText("Text.\n")
    val profileRoot = root.resolve("profile").createDirectories()
    profileRoot.resolve("profile.yaml").writeText(profile)
    profileFiles(profileRoot)
    val document = ResolvedDocument(
        DocumentDescriptor.empty(), Meta.EMPTY, body, LabelIndex(emptyMap()), emptyList(), assets, emptyList(),
    )
    val pkg = Context { plugin(SnarkHtml) }.request(SnarkHtml).readPackage(packageRoot)
    return PdfRequest(document, pkg, JournalProfile.read(profileRoot))
}
