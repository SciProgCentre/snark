package space.kscience.snark.check

import kotlinx.io.Buffer
import kotlinx.io.writeString
import space.kscience.dataforge.io.yaml.YamlMetaFormat
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.getIndexed
import space.kscience.dataforge.meta.string
import space.kscience.dataforge.names.asName
import java.nio.file.Path
import kotlin.io.path.readText

// LLM generated code: the truth file of a benchmark package (R0-11 T10)

/**
 * A known defect of a benchmark package, from its `defects.yaml`.
 *
 * @param place where the defect is: a file and a field, a key or a paragraph
 * @param check the check that reports it and [code] the code it reports; null for a defect no check finds
 * @param detectable `offline` (found without the network), `network` (found only with it) or `none`
 */
public data class BenchmarkDefect(
    val id: String,
    val place: String,
    val check: String?,
    val code: String?,
    val detectable: String,
) {
    public companion object {
        public const val FILE: String = "defects.yaml"
        public const val OFFLINE: String = "offline"
        public const val NETWORK: String = "network"
        public const val NONE: String = "none"

        /** The defects of the benchmark package in [directory]. */
        public fun read(directory: Path): List<BenchmarkDefect> {
            val meta = YamlMetaFormat.readMeta(Buffer().apply { writeString(directory.resolve(FILE).readText()) })
            return meta.getIndexed("defects".asName()).values.map { defect ->
                val detectable = defect["detectable"].string ?: error("A defect in '$directory' has no `detectable`.")
                require(detectable in setOf(OFFLINE, NETWORK, NONE)) { "Unknown `detectable: $detectable` in '$directory'." }
                BenchmarkDefect(
                    id = defect["id"].string ?: error("A defect in '$directory' has no `id`."),
                    place = defect["place"].string.orEmpty(),
                    check = defect["diagnostic.check"].string,
                    code = defect["diagnostic.code"].string,
                    detectable = detectable,
                )
            }
        }
    }
}
