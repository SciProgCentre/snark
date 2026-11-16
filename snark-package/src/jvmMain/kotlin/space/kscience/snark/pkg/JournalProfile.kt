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
import space.kscience.dataforge.meta.put
import space.kscience.dataforge.meta.string
import space.kscience.dataforge.meta.stringList
import space.kscience.dataforge.names.Name
import space.kscience.dataforge.names.NameToken
import space.kscience.dataforge.names.asName
import space.kscience.dataforge.names.parseAsName
import space.kscience.dataforge.names.cutLast
import space.kscience.dataforge.names.isEmpty
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.DocumentPass
import space.kscience.snark.html.document.Location
import space.kscience.snark.html.document.RenderOptions
import space.kscience.snark.html.document.Severity
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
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

        /** Key of the profile directory in the metadata a package is rendered with. */
        public const val ROOT_KEY: String = "profileRoot"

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

        /** Name of the directory that holds profiles, each in a subdirectory named by the profile id. */
        public const val PROFILES_DIRECTORY: String = "profiles"

        /** Code of the warning given when a profile is not found and the default one is used. */
        public const val NOT_FOUND_CODE: String = "profile.notFound"

        /** Profiles of the current user: `~/.snark/profiles`. */
        public fun userProfiles(): Path = Path(System.getProperty("user.home"), ".snark", PROFILES_DIRECTORY)

        private val idFormat = Regex("[A-Za-z0-9][A-Za-z0-9._-]*")

        /**
         * Finds the profile with the identifier [id], in this order:
         * 1. the directory [explicit], if given: it is read whatever [id] is;
         * 2. `profiles/<id>` in [packageRoot] or in the nearest directory above it;
         * 3. `<userProfiles>/<id>`, by default `~/.snark/profiles/<id>`;
         * 4. the built-in [DEFAULT] profile with the warning [NOT_FOUND_CODE].
         *
         * A null [id] (the package names no profile) gives [DEFAULT] without a warning.
         *
         * @throws ProfileReadException if the directory found is not a readable profile
         */
        public fun find(
            id: String?,
            packageRoot: Path,
            explicit: Path? = null,
            userProfiles: Path? = userProfiles(),
        ): ProfileLookup {
            if (explicit != null) return ProfileLookup(read(explicit))
            if (id == null) return ProfileLookup(DEFAULT)
            val start = packageRoot.toAbsolutePath().normalize()
            // an identifier is a directory name: anything else can't be found and must not leave the directories
            val found = if (!idFormat.matches(id)) null else {
                (generateSequence(start) { it.parent }.map { it.resolve(PROFILES_DIRECTORY) } + listOfNotNull(userProfiles))
                    .map { it.resolve(id) }
                    .firstOrNull { it.isDirectory() }
            }
            if (found != null) return ProfileLookup(read(found))
            return ProfileLookup(
                DEFAULT,
                Diagnostic(
                    code = NOT_FOUND_CODE,
                    severity = Severity.WARNING,
                    message = "Journal profile '$id' is not found; the default profile is used.",
                    location = Location(MANIFEST_NAME),
                    hint = "Put the profile into `$PROFILES_DIRECTORY/$id` next to the package or above it" +
                            (userProfiles?.let { ", or into `${it.resolve(id)}`" } ?: "") +
                            ", or pass its directory explicitly.",
                )
            )
        }
    }
}

/**
 * Result of [JournalProfile.find].
 *
 * @param warning the reason why the default profile stands in for the one asked for; null if the profile is found
 */
public class ProfileLookup(public val profile: JournalProfile, public val warning: Diagnostic? = null)

/** The profile named in the package manifest (`profile: <id>`), see [JournalProfile.find]. */
public fun ResearchPackage.findProfile(
    explicit: Path? = null,
    userProfiles: Path? = JournalProfile.userProfiles(),
): ProfileLookup = JournalProfile.find(descriptor.profile, root, explicit, userProfiles)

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

/** The metadata key with the absolute path of the package directory, where passes keep generated files. */
public const val PACKAGE_ROOT_KEY: String = "packageRoot"

/**
 * Options to render the package for the journal of [profile]: the effective metadata of the package goes under
 * the document metadata, so captions follow the counter rules of the profile and the language of the package.
 * The package directory is given in `packageRoot`.
 */
public fun ResearchPackage.renderOptions(
    profile: JournalProfile,
    strict: Boolean = false,
    passes: List<DocumentPass> = emptyList(),
): RenderOptions = RenderOptions(strict, passes, profile.renderMeta(descriptor.meta, root))

/**
 * Metadata for rendering a package with the [manifest]: the manifest over the profile, with the directory of the
 * profile in `profileRoot`, so that passes can find files of the profile such as the citation style, and the
 * [packageRoot] directory in `packageRoot`, where passes keep generated files.
 */
public fun JournalProfile.renderMeta(manifest: Meta, packageRoot: Path? = null): Laminate = Laminate(
    manifest, meta,
    Meta {
        root?.let { JournalProfile.ROOT_KEY put it.toAbsolutePath().normalize().toString() }
        packageRoot?.let { PACKAGE_ROOT_KEY put it.toAbsolutePath().normalize().toString() }
    },
)
