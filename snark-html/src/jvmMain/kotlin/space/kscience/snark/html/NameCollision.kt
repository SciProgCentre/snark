package space.kscience.snark.html

import space.kscience.dataforge.data.NamedData
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.string
import space.kscience.dataforge.names.Name
import space.kscience.dataforge.workspace.FileDataTree

/**
 * Several files got the same data [name] when a data tree was parsed: `intro.md` and `intro.html` are both `intro`,
 * `x.md` and `x/index.md` are both `x`. Only the first of [files] is kept.
 *
 * @param files paths of the files (or data names of items without a file), sorted by data name
 */
public data class NameCollision(val name: Name, val files: List<String>) {
    internal companion object {
        fun of(name: Name, sources: List<NamedData<*>>): NameCollision = NameCollision(
            name,
            sources.map { it.meta[FileDataTree.FILE_PATH_KEY].string ?: it.name.toString() }
        )
    }
}
