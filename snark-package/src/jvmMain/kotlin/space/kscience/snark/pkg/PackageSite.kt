package space.kscience.snark.pkg

import kotlinx.html.MetaDataContent
import java.nio.file.Path
import space.kscience.dataforge.context.request
import space.kscience.dataforge.data.get
import space.kscience.dataforge.io.IOPlugin
import space.kscience.dataforge.workspace.readDirectory
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.string
import space.kscience.dataforge.meta.stringList
import space.kscience.dataforge.names.Name
import space.kscience.dataforge.names.NameToken
import space.kscience.dataforge.names.parseAsName
import space.kscience.dataforge.names.plus
import space.kscience.snark.html.SiteContextWithData
import space.kscience.snark.html.document.DocumentDescriptor
import space.kscience.snark.html.document.RenderOptions
import space.kscience.snark.html.document.document
import space.kscience.snark.html.document.documentManifests

/** Stylesheets of the journal, relative to the profile directory (`theme.stylesheets`). */
public val JournalProfile.stylesheets: List<String> get() = meta["theme.stylesheets"].stringList ?: emptyList()

/**
 * Registers the page of a package as the journal of [profile] shows it. It is `document()` with two additions:
 * the stylesheets of the profile are served next to the files of the package (`<route>/theme/article.css`) and
 * linked before the stylesheets of the package, and the text is rendered with the effective metadata, so captions
 * follow the counter rules of the profile.
 *
 * @param dataName name of the package directory in the site data
 * @param manifest the package manifest (`document.yaml`)
 * @param root the package directory, given to passes as `packageRoot`: they keep generated files there
 * @throws ProfileReadException if the profile names a stylesheet that it does not have
 */
context(site: SiteContextWithData)
public fun packageDocument(
    dataName: Name,
    manifest: Meta,
    profile: JournalProfile,
    headers: MetaDataContent.() -> Unit = {},
    root: Path? = null,
) {
    val descriptor = DocumentDescriptor.read(manifest)
    val route = descriptor.route?.parseAsName(false) ?: dataName

    val stylesheets = profile.stylesheets
    val profileRoot = profile.root
    if (profileRoot != null && stylesheets.isNotEmpty()) {
        // files are read as data, so every kind of site serves them like the files of the package
        val files = site.context.request(IOPlugin).readDirectory(profileRoot, monitor = false, includeExtensions = true)
        stylesheets.forEach { path ->
            val name = Name(path.split("/").map { NameToken(it) })
            val file = files[name]
                ?: throw ProfileReadException("Profile '${profile.id}' has no stylesheet '$path' in '$profileRoot'.")
            site.static(route + name, file)
        }
        descriptor.stylesheets = stylesheets + descriptor.stylesheets.orEmpty()
    }

    document(dataName, descriptor, route, headers, RenderOptions(meta = profile.renderMeta(manifest, root)))
}

/**
 * Registers every document directory of the site data with [packageDocument]. The [profile] function gives the
 * profile for the identifier in a manifest (`profile: <id>`, null if there is none): a site decides where its
 * profiles are, for example with [JournalProfile.find].
 *
 * @param dataDirectory the directory the site data is read from; a package then gets its directory, see
 * [packageDocument]
 */
context(site: SiteContextWithData)
public fun allPackageDocuments(
    headers: MetaDataContent.() -> Unit = {},
    dataDirectory: Path? = null,
    profile: (id: String?) -> JournalProfile,
) {
    // documents are registered one by one in the order of their names, as `allDocuments()` does
    documentManifests().forEach { (directory, manifest) ->
        val root = dataDirectory?.let { directory.tokens.fold(it) { path, token -> path.resolve(token.toString()) } }
        packageDocument(directory, manifest, profile(manifest["profile"].string), headers, root)
    }
}
