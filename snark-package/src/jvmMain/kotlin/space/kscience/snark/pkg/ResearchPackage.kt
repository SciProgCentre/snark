package space.kscience.snark.pkg

import kotlinx.coroutines.runBlocking
import space.kscience.dataforge.data.DataTree
import space.kscience.dataforge.data.await
import space.kscience.dataforge.data.get
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.get
import space.kscience.snark.html.NameCollision
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.html.document.DocumentDescriptor
import space.kscience.snark.html.parseDirectory
import java.nio.file.Path
import kotlin.reflect.typeOf

/**
 * An article package read from a directory: the manifest, the parsed content and the hash of the version.
 */
public interface ResearchPackage {
    /** The package directory. */
    public val root: Path

    /** The publication view of the manifest. */
    public val descriptor: PackageDescriptor

    /** The document view of the same manifest. */
    public val document: DocumentDescriptor

    /** The parsed data tree of the package directory; names are relative to [root]. */
    public val content: DataTree<Any>

    /** Hash of the package version, `sha256:<hex>`, see [versionHash]. */
    public val versionHash: String

    /** Files that make up the version, sorted by path. */
    public val files: List<PackageFile>

    /** Files of the package that got the same data name when it was read; only the first file of each is in [content]. */
    public val nameCollisions: List<NameCollision> get() = emptyList()
}

/**
 * A directory is not a readable package. The message tells what is missing and where.
 */
public class PackageReadException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

private class DirectoryResearchPackage(
    override val root: Path,
    override val descriptor: PackageDescriptor,
    override val document: DocumentDescriptor,
    override val content: DataTree<Any>,
    override val files: List<PackageFile>,
    override val nameCollisions: List<NameCollision>,
) : ResearchPackage {
    override val versionHash: String = versionHash(files)
}

/** Name of the manifest data item: `document.yaml`, `document.json` or another metadata format. */
internal const val MANIFEST_NAME = "document"

// top-level directories of the package directory that are never read as content, as in [listPackageFiles]
private val NON_CONTENT_DIRECTORIES = setOf(".git", ".snark", "build")

/**
 * Reads the package in the directory [root].
 *
 * @throws PackageReadException if the directory has no manifest (`document.yaml` or another `document.*` metadata
 * file) or the manifest has no `id`
 */
public fun SnarkHtml.readPackage(root: Path): ResearchPackage {
    // the directories that are not a part of the version (build output, caches) are not a part of the content
    // either; they are not read at all: a formula cache has hundreds of files, and a filtered view of them made
    // every walk of the content many times slower
    val collisions = mutableListOf<NameCollision>()
    val content: DataTree<Any> = parseDirectory(root, skip = NON_CONTENT_DIRECTORIES) { collisions += it }
    val manifest = content[MANIFEST_NAME]?.takeIf { it.type == typeOf<Meta>() } ?: throw PackageReadException(
        "No package manifest in '$root': a metadata file named `document` (for example `document.yaml`) is expected."
    )
    val meta = runBlocking { manifest.await() } as Meta
    // `id` is checked here, so that a manifest without it fails at once and not at the first use
    if (meta["id"] == null) throw PackageReadException(
        "The package manifest in '$root' has no `id`: add a line like `id: my-article-2026` to it."
    )
    return DirectoryResearchPackage(
        root, PackageDescriptor.read(meta), DocumentDescriptor.read(meta), content, listPackageFiles(root),
        collisions.sortedBy { it.name.toString() },
    )
}
