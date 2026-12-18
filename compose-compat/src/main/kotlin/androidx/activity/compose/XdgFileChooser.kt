package androidx.activity.compose

import org.freedesktop.dbus.DBusPath
import org.freedesktop.dbus.Struct
import org.freedesktop.dbus.annotations.DBusInterfaceName
import org.freedesktop.dbus.annotations.Position
import org.freedesktop.dbus.connections.impl.DBusConnection
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder
import org.freedesktop.dbus.interfaces.DBusInterface
import org.freedesktop.dbus.interfaces.DBusSigHandler
import org.freedesktop.dbus.messages.DBusSignal
import org.freedesktop.dbus.types.UInt32
import org.freedesktop.dbus.types.Variant
import org.slf4j.LoggerFactory
import java.awt.EventQueue
import java.awt.Toolkit
import java.io.File
import java.net.URI
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicReference

/**
 * The desktop's own file dialogs (GNOME, KDE…) through the XDG desktop portal, which also works inside a flatpak.
 * Every call returns [Unavailable] when there is no portal (no session bus, no FileChooser), so the caller falls
 * back to the AWT/Swing dialogs.
 */
internal object XdgFileChooser {
    sealed interface Result
    data class Picked(val files: List<File>) : Result
    data object Cancelled : Result
    data object Unavailable : Result

    private val logger = LoggerFactory.getLogger(XdgFileChooser::class.java)

    @DBusInterfaceName("org.freedesktop.portal.FileChooser")
    interface FileChooser : DBusInterface {
        @Suppress("FunctionName")
        fun OpenFile(parentWindow: String, title: String, options: Map<String, Variant<*>>): DBusPath

        @Suppress("FunctionName")
        fun SaveFile(parentWindow: String, title: String, options: Map<String, Variant<*>>): DBusPath
    }

    @DBusInterfaceName("org.freedesktop.portal.Request")
    interface Request : DBusInterface {
        class Response(path: String, val response: UInt32, val results: Map<String, Variant<*>>) :
            DBusSignal(path, response, results)
    }

    /** A filter of the dialog: a name and its glob patterns, `(sa(us))`. */
    class Filter(
        @field:Position(0) val name: String,
        @field:Position(1) val patterns: List<Pattern>,
    ) : Struct()

    class Pattern(
        @field:Position(0) val kind: UInt32,
        @field:Position(1) val pattern: String,
    ) : Struct()

    /** -Dkomikku.desktop.noPortal: always the AWT/Swing dialogs. */
    private val disabled = System.getProperty("komikku.desktop.noPortal") != null

    fun openFile(title: String, extensions: List<String>): Result {
        val options = mutableMapOf<String, Variant<*>>()
        if (extensions.isNotEmpty()) {
            runCatching {
                val patterns = extensions.map { Pattern(UInt32(0), "*.$it") }
                options["filters"] = Variant(listOf(Filter(extensions.joinToString(", ") { "*.$it" }, patterns)), "a(sa(us))")
            }.onFailure { logger.warn("File portal filter not built, picking without it", it) }
        }
        return request(title, options) { chooser, opts -> chooser.OpenFile("", title, opts) }
    }

    fun pickFolder(title: String): Result =
        request(title, mutableMapOf("directory" to Variant(true))) { chooser, opts -> chooser.OpenFile("", title, opts) }

    fun saveFile(title: String, suggestedName: String?): Result {
        val options = mutableMapOf<String, Variant<*>>()
        if (!suggestedName.isNullOrBlank()) options["current_name"] = Variant(suggestedName)
        return request(title, options) { chooser, opts -> chooser.SaveFile("", title, opts) }
    }

    private fun request(
        title: String,
        options: MutableMap<String, Variant<*>>,
        call: (FileChooser, Map<String, Variant<*>>) -> DBusPath,
    ): Result {
        if (disabled) return Unavailable
        val connection = try {
            DBusConnectionBuilder.forSessionBus().withShared(false).build()
        } catch (e: Exception) {
            logger.debug("No session bus for the file portal: {}", e.toString())
            return Unavailable
        }
        connection.use { bus ->
            // The request object is known before the call (handle_token), so its answer can't be missed
            val token = "komikku_" + UUID.randomUUID().toString().replace("-", "")
            val sender = bus.uniqueName.removePrefix(":").replace('.', '_')
            val requestPath = "/org/freedesktop/portal/desktop/request/$sender/$token"
            options["handle_token"] = Variant(token)

            val response = AtomicReference<Request.Response?>()
            // Old portals ignore handle_token and answer on the path they return
            val actualPath = AtomicReference<String?>()
            val done = Waiter()
            val handler = DBusSigHandler<Request.Response> { signal ->
                if (signal.path == requestPath || signal.path == actualPath.get()) {
                    if (response.compareAndSet(null, signal)) done.release()
                }
            }
            bus.addSigHandler(Request.Response::class.java, handler)
            try {
                val chooser = bus.getRemoteObject(
                    "org.freedesktop.portal.Desktop",
                    "/org/freedesktop/portal/desktop",
                    FileChooser::class.java,
                )
                val handle = try {
                    call(chooser, options)
                } catch (e: Exception) {
                    logger.info("File portal unavailable ({}), using the built-in dialog", e.toString())
                    return Unavailable
                }
                actualPath.set(handle.path)
                done.await()
            } finally {
                runCatching { bus.removeSigHandler(Request.Response::class.java, handler) }
            }
            val answer = response.get() ?: return Cancelled
            if (answer.response.toInt() != 0) return Cancelled
            @Suppress("UNCHECKED_CAST")
            val uris = (answer.results["uris"]?.value as? List<String>).orEmpty()
            val files = uris.mapNotNull { uri -> runCatching { File(URI(uri)) }.getOrNull() }
            logger.debug("{} → {}", title, files)
            return if (files.isEmpty()) Cancelled else Picked(files)
        }
    }

    /**
     * Waits for the portal's answer. On the EDT the window keeps painting meanwhile (like a modal dialog), through
     * a secondary event loop.
     */
    private class Waiter {
        private val latch = CountDownLatch(1)
        private val loop = if (EventQueue.isDispatchThread()) Toolkit.getDefaultToolkit().systemEventQueue.createSecondaryLoop() else null

        fun release() {
            latch.countDown()
            // Run by the EDT, hence inside the loop: an exit() before enter() would be lost
            if (loop != null) EventQueue.invokeLater { loop.exit() }
        }

        fun await() {
            if (loop != null) {
                if (latch.count > 0) loop.enter()
            } else {
                latch.await()
            }
        }
    }

    private inline fun <T> DBusConnection.use(block: (DBusConnection) -> T): T =
        try {
            block(this)
        } finally {
            runCatching { close() }
        }
}
