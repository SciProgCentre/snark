package space.kscience.snark.agents

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import java.nio.file.ClosedWatchServiceException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardWatchEventKinds.ENTRY_CREATE
import java.nio.file.StandardWatchEventKinds.ENTRY_DELETE
import java.nio.file.StandardWatchEventKinds.ENTRY_MODIFY
import java.nio.file.WatchKey
import java.nio.file.WatchService
import kotlin.io.path.isDirectory
import kotlin.io.path.name

// LLM generated code: watching a package directory for the preview (R0-10 T6; owner decision 2026-11-17: an own
// watcher instead of the DataForge 0.12 monitor, which sees only the top directory)

/**
 * Watches the package directory [root] and its subdirectories, except the top-level `build`, `.snark` and `.git`:
 * outputs, caches and history do not change the package.
 */
public class PackageWatcher(private val root: Path) {

    private val skipped = setOf("build", ".snark", ".git")

    private fun watched(directory: Path): Boolean {
        val relative = root.relativize(directory)
        return relative.nameCount == 0 || relative.getName(0).name !in skipped
    }

    private fun register(service: WatchService, keys: MutableMap<WatchKey, Path>, directory: Path) {
        Files.walk(directory).use { paths ->
            paths.filter { it.isDirectory() && watched(it) }.forEach { dir ->
                keys[dir.register(service, ENTRY_CREATE, ENTRY_DELETE, ENTRY_MODIFY)] = dir
            }
        }
    }

    /**
     * One signal for each burst of changes: an editor that saves a file in several steps gives one signal after
     * [debounceMillis] of quiet. New subdirectories are watched as they appear.
     */
    @OptIn(FlowPreview::class)
    public fun changes(debounceMillis: Long = 150): Flow<Unit> = callbackFlow {
        val root = root.toAbsolutePath().normalize()
        val service = root.fileSystem.newWatchService()
        val keys = mutableMapOf<WatchKey, Path>()
        register(service, keys, root)
        val thread = Thread {
            try {
                while (true) {
                    val key = service.take()
                    val directory = keys[key]
                    var changed = false
                    key.pollEvents().forEach { event ->
                        val path = directory?.resolve(event.context() as Path) ?: return@forEach
                        if (!watched(path.parent ?: path) || (path.parent == root && path.name in skipped)) return@forEach
                        if (event.kind() == ENTRY_CREATE && path.isDirectory()) register(service, keys, path)
                        changed = true
                    }
                    if (!key.reset()) keys.remove(key)
                    if (changed) trySend(Unit)
                }
            } catch (_: ClosedWatchServiceException) {
                // the flow is closed
            } catch (_: InterruptedException) {
            }
        }.apply { isDaemon = true; name = "snark-watch"; start() }
        awaitClose {
            service.close()
            thread.interrupt()
        }
    }.debounce(debounceMillis).flowOn(Dispatchers.IO)
}
