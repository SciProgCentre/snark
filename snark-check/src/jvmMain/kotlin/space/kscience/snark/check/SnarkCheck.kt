package space.kscience.snark.check

import space.kscience.dataforge.context.AbstractPlugin
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.PluginFactory
import space.kscience.dataforge.context.PluginTag
import space.kscience.dataforge.context.gather
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.names.Name
import space.kscience.dataforge.names.NameToken
import space.kscience.dataforge.names.asName

// LLM generated code: the SnarkCheck plugin of R0-07 T8

/** Every check of the R0 catalog. */
public val builtInChecks: List<PackageCheck> =
    manifestChecks + structureChecks + artifactChecks + referenceChecks + networkChecks

/**
 * The check catalog: provides [builtInChecks] as content of type [PackageCheck.DF_TYPE]. Other plugins add their
 * own checks the same way; [packageChecks] gathers all of them.
 */
public class SnarkCheck : AbstractPlugin() {
    override val tag: PluginTag get() = Companion.tag

    override fun content(target: String): Map<Name, Any> = when (target) {
        // a check id has dots: it is one name token, not a path
        PackageCheck.DF_TYPE -> builtInChecks.associateBy { NameToken(it.id).asName() }
        else -> super.content(target)
    }

    public companion object : PluginFactory<SnarkCheck> {
        override val tag: PluginTag = PluginTag("snark.check")
        override fun build(context: Context, meta: Meta): SnarkCheck = SnarkCheck()
    }
}

/** The checks provided by the plugins of this context and its parents, by id. */
public fun Context.packageChecks(): List<PackageCheck> =
    gather<PackageCheck>(PackageCheck.DF_TYPE, inherit = true).values.distinctBy { it.id }.sortedBy { it.id }
