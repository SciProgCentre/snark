package space.kscience.snark

import space.kscience.dataforge.actions.AbstractAction
import space.kscience.dataforge.data.*
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.MutableMeta
import space.kscience.dataforge.meta.copy
import space.kscience.dataforge.names.Name
import kotlin.reflect.KType
import kotlin.reflect.typeOf

/**
 * An action to change the header (name and meta) without changing the data itself or its computation state.
 *
 * If several items get the same new name, the first of them by source name is kept and [onCollision] receives the
 * new name and all the items, sorted by source name; the others are dropped. Collisions are found when the action is
 * executed, not in later updates.
 */
public class ReWrapAction<R : Any>(
    type: KType,
    private val newMeta: MutableMeta.(name: Name) -> Unit = {},
    private val onCollision: (target: Name, sources: List<NamedData<R>>) -> Unit = { _, _ -> },
    private val newName: (name: Name, meta: Meta?, type: KType) -> Name,
) : AbstractAction<R, R>(type) {

    override fun DataBuilderScope<R>.generate(
        source: DataTree<R>,
        meta: Meta
    ): Map<Name, Data<R>> = source.asSequence()
        .groupBy { newName(it.name, it.meta, it.type) }
        .mapValues { (target, items) ->
            val sorted = items.sortedBy { it.name.toString() }
            if (sorted.size > 1) onCollision(target, sorted)
            val kept = sorted.first()
            kept.withMeta(kept.meta.copy { newMeta(kept.name) })
        }

    override suspend fun DataSink<R>.update(
        source: DataTree<R>,
        actionMeta: Meta,
        updateName: Name
    ) {
        val namedData = source[updateName] ?: return
        write(
            newName(updateName, namedData.meta, namedData.type),
            namedData.withMeta(namedData.meta.copy { newMeta(updateName) })
        )
    }

    public companion object
}

public inline fun <reified R : Any> ReWrapAction(
    noinline newMeta: MutableMeta.(name: Name) -> Unit = {},
    noinline onCollision: (target: Name, sources: List<NamedData<R>>) -> Unit = { _, _ -> },
    noinline newName: (Name, Meta?, type: KType) -> Name,
): ReWrapAction<R> = ReWrapAction(typeOf<R>(), newMeta, onCollision, newName)
