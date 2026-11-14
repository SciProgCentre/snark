package space.kscience.snark.pkg

import kotlinx.io.Buffer
import kotlinx.io.writeString
import space.kscience.dataforge.io.yaml.YamlMetaFormat
import space.kscience.dataforge.data.branch
import space.kscience.dataforge.data.get
import space.kscience.dataforge.data.meta
import space.kscience.dataforge.meta.Laminate
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.int
import space.kscience.dataforge.meta.string
import space.kscience.dataforge.meta.stringList
import space.kscience.dataforge.names.Name
import space.kscience.dataforge.names.NameToken
import space.kscience.dataforge.names.asName
import space.kscience.dataforge.names.parseAsName
import space.kscience.dataforge.names.cutLast
import space.kscience.dataforge.names.isEmpty
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.readText

/**
 * How a counter is shown.
 *
 * @param prefix word before the number in a caption (`Figure`), by language; null if the number stands alone
 * @param format pattern of the number, `{n}` is replaced by the number: `({n})` gives `(3)`
 */
public class CounterRule(public val prefix: LocalizedText?, public val format: String) {
    /** The number [n] in the [format] of the counter. */
    public fun format(n: Int): String = format.replace("{n}", n.toString())
}

/**
 * A journal profile: everything that makes one journal differ from another, read from a profile directory.
 * A profile is always passed as a parameter; there is no current profile.
 *
 * @param root the profile directory; null for the built-in [DEFAULT] profile
 * @param meta the profile manifest laminated over the SNARK defaults
 */
public class JournalProfile(
    public val root: Path?,
    public val meta: Meta,
) {
    /** Profile identifier; it is also the identifier of the journal. */
    public val id: String get() = meta["id"].string ?: error("Profile id is required")

    public val version: Int get() = meta["version"].int ?: 1

    /** Manifest paths that a package of this journal must fill in, for example `title.en`. */
    public val requiredPaths: List<Name> get() = meta["required"].stringList?.map { it.parseAsName() } ?: emptyList()

    /** Settings of the check [checkId] (`severity` and parameters); empty if the profile does not mention it. */
    public fun checkConfig(checkId: String): Meta {
        val checks = meta["checks"] ?: return Meta.EMPTY
        // a check id contains dots; a manifest may keep it as one key or as a path
        return checks[NameToken(checkId).asName()] ?: checks[checkId.parseAsName()] ?: Meta.EMPTY
    }

    /** The rule of [counter] (`figure`, `equation`): the profile rule over the default rule. */
    public fun counter(counter: String): CounterRule {
        val numbering = meta["numbering"]
        val rule = Laminate(numbering?.get("counters")?.get(NameToken(counter).asName()), numbering?.get("default"))
        return CounterRule(
            prefix = rule["prefix"].localizedText(),
            format = rule["format"].string ?: "{n}",
        )
    }

    /** A file of the profile (a citation style, a stylesheet, a font) or null if it does not exist. */
    public fun resource(relative: String): Path? = root?.resolve(relative)?.takeIf { it.exists() }

    public companion object {
        private const val DEFAULTS_RESOURCE = "defaults.yaml"

        internal fun readYaml(text: String): Meta = YamlMetaFormat.readMeta(Buffer().apply { writeString(text) })

        /** SNARK defaults: the metadata layer under every profile. */
        internal val defaults: Meta by lazy {
            val resource = JournalProfile::class.java.getResource(DEFAULTS_RESOURCE)
                ?: error("Resource $DEFAULTS_RESOURCE is not found")
            readYaml(resource.readText())
        }

        /** The built-in profile used when a package names no profile: the behaviour of the engine without a journal. */
        public val DEFAULT: JournalProfile by lazy { JournalProfile(null, defaults) }

        /** Name of the profile manifest in a profile directory. */
        public const val MANIFEST_FILE: String = "profile.yaml"

        /**
         * Reads the profile in the directory [root]. Its manifest is laminated over the SNARK defaults.
         *
         * @throws ProfileReadException if the directory has no `profile.yaml`, the file is not valid YAML, or the
         * required fields `id` and `version` are absent or have a wrong type; the message names the field
         */
        public fun read(root: Path): JournalProfile {
            val file = root.resolve(MANIFEST_FILE)
            if (!file.exists()) throw ProfileReadException("No profile manifest '$file'.")
            val manifest = try {
                readYaml(file.readText())
            } catch (e: Exception) {
                throw ProfileReadException("Profile manifest '$file' can't be parsed: ${e.message}", e)
            }
            fun broken(field: String, expected: String): Nothing =
                throw ProfileReadException("Profile manifest '$file': field `$field` must be $expected.")
            if (manifest["id"].string.isNullOrBlank()) broken("id", "a non-empty string")
            if (manifest["version"].string?.toIntOrNull() == null) broken("version", "an integer")
            return JournalProfile(root, Laminate(manifest, defaults))
        }
    }
}

/**
 * A directory is not a readable journal profile. The message names the file and the field.
 */
public class ProfileReadException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/**
 * Metadata of the package laminated over the profile: package manifest, then [profile], then SNARK defaults.
 * The first value found for a full path wins.
 */
public fun ResearchPackage.effectiveMeta(profile: JournalProfile): Laminate =
    Laminate(descriptor.meta, profile.meta)

/**
 * Metadata of the data item [name] of the package: the item itself (front matter), then the branches that
 * contain it from the nearest one (`@meta.yaml`), then the package manifest, the [profile] and SNARK defaults.
 */
public fun ResearchPackage.effectiveMeta(profile: JournalProfile, name: Name): Laminate {
    val branches = generateSequence(name.cutLast()) { if (it.isEmpty()) null else it.cutLast() }
        .filterNot { it.isEmpty() }
        .mapNotNull { content.branch(it)?.meta }
    return Laminate(listOfNotNull(content[name]?.meta) + branches + descriptor.meta + profile.meta)
}
