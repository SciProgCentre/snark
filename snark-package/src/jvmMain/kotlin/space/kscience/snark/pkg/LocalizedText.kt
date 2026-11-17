package space.kscience.snark.pkg

import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.string
import space.kscience.dataforge.meta.stringList

/**
 * A value given once or per language: `title: "Text"` or `title: { ru: "Текст", en: "Text" }`.
 *
 * @param values values by language code, sorted by the code; a value without a language has the key [NO_LANGUAGE]
 */
public class Localized<T>(public val values: Map<String, T>) {

    /** The value for [language], or the value given without a language. */
    public operator fun get(language: String): T? = values[language] ?: values[NO_LANGUAGE]

    /** The value for [language] or, if it is absent, the first value in the order of language codes. */
    public fun resolve(language: String? = null): T? = language?.let { get(it) } ?: values.values.firstOrNull()

    override fun equals(other: Any?): Boolean = other is Localized<*> && other.values == values

    override fun hashCode(): Int = values.hashCode()

    override fun toString(): String = values.toString()

    public companion object {
        public const val NO_LANGUAGE: String = ""

        internal fun <T> read(meta: Meta?, reader: (Meta) -> T?): Localized<T>? {
            if (meta == null) return null
            val values = if (meta.items.isEmpty()) {
                reader(meta)?.let { mapOf(NO_LANGUAGE to it) }
            } else {
                // sorted, so that the result does not depend on the order of keys in the manifest
                meta.items.entries.sortedBy { it.key.toString() }
                    .mapNotNull { (language, item) -> reader(item)?.let { language.toString() to it } }.toMap()
            }
            return values?.takeIf { it.isNotEmpty() }?.let { Localized(it) }
        }
    }
}

/** A text in one or several languages. */
public typealias LocalizedText = Localized<String>

/** The text of this metadata item, given once or per language; null if it is absent. */
public fun Meta?.localizedText(): LocalizedText? = Localized.read(this) { it.string }

internal fun Meta?.localizedStrings(): Localized<List<String>>? =
    Localized.read(this) { item -> item.stringList?.takeIf { it.isNotEmpty() } }
