package komikku.desktop.prefs

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Small JSON-file backed preference store with reactive values. */
@OptIn(FlowPreview::class)
class PreferenceStore(
    private val file: File,
) {
    private val json =
        Json {
            prettyPrint = true
            ignoreUnknownKeys = true
        }
    private val values = ConcurrentHashMap<String, JsonElement>()
    private val dirty = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = ConcurrentHashMap<String, Preference<*>>()

    init {
        if (file.exists()) {
            runCatching { json.parseToJsonElement(file.readText()) as JsonObject }
                .getOrNull()
                ?.let { values.putAll(it) }
        }
        dirty.debounce(300).onEach { flush() }.launchIn(scope)
        Runtime.getRuntime().addShutdownHook(Thread { flush() })
    }

    @Synchronized
    fun flush() {
        file.parentFile.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json.encodeToString(JsonObject.serializer(), JsonObject(values.toSortedMap())))
        tmp.renameTo(file)
    }

    @Suppress("UNCHECKED_CAST")
    fun <T> get(
        key: String,
        default: T,
        serializer: KSerializer<T>,
    ): Preference<T> =
        prefs.getOrPut(key) {
            val initial = values[key]?.let { runCatching { json.decodeFromJsonElement(serializer, it) }.getOrNull() } ?: default
            Preference(key, default, initial) { v ->
                values[key] = json.encodeToJsonElement(serializer, v)
                dirty.tryEmit(Unit)
            }
        } as Preference<T>

    fun boolean(
        key: String,
        default: Boolean,
    ) = get(key, default, Boolean.serializer())

    fun int(
        key: String,
        default: Int,
    ) = get(key, default, Int.serializer())

    fun long(
        key: String,
        default: Long,
    ) = get(key, default, Long.serializer())

    fun float(
        key: String,
        default: Float,
    ) = get(key, default, Float.serializer())

    fun string(
        key: String,
        default: String,
    ) = get(key, default, String.serializer())

    fun stringSet(
        key: String,
        default: Set<String>,
    ) = get(key, default, SetSerializer(String.serializer()))

    fun stringList(
        key: String,
        default: List<String>,
    ) = get(key, default, ListSerializer(String.serializer()))

    @PublishedApi
    internal val enumCache = ConcurrentHashMap<String, Preference<*>>()

    @Suppress("UNCHECKED_CAST")
    inline fun <reified E : Enum<E>> enum(
        key: String,
        default: E,
    ): Preference<E> =
        enumCache.getOrPut(key) {
            val raw = string(key, default.name)
            val initial = enumValues<E>().firstOrNull { it.name == raw.get() } ?: default
            Preference(key, default, initial) { raw.set(it.name) }
        } as Preference<E>

    /** Export every value (for backups). */
    fun snapshot(): Map<String, JsonElement> = values.toMap()
}

class Preference<T>(
    val key: String,
    val default: T,
    initial: T,
    private val persist: (T) -> Unit,
) {
    private val state = MutableStateFlow(initial)
    val flow: StateFlow<T> = state.asStateFlow()

    fun get(): T = state.value

    fun set(value: T) {
        state.value = value
        persist(value)
    }

    fun delete() = set(default)
}

fun Preference<Boolean>.toggle() = set(!get())
