package xyz.nulldev.androidcompat.res

import org.w3c.dom.Element
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Android resources on the desktop (translation layer).
 *
 * The build generates, for each Android module, its `R` class and `komikku-res/<package>/index.txt`
 * (`0x7f010002 drawable ic_foo`), and copies its `res/` folder to `komikku-res/<package>/res/`.
 * This table turns an `R.x.y` id back into its type/name and reads the value from those files.
 *
 * Strings of Komikku come from moko-resources (merged into R on Android): [stringResolver] is set by the app
 * to look them up by name.
 */
object ResourceTable {
    data class Entry(val pkg: String, val type: String, val name: String)

    /** name → localized string (moko-resources lookup), set by the desktop app at startup. */
    @Volatile
    @JvmStatic
    var stringResolver: (name: String) -> String? = { null }

    /** name, quantity → localized plural, set by the desktop app at startup. */
    @Volatile
    @JvmStatic
    var pluralResolver: (name: String, quantity: Int) -> String? = { _, _ -> null }

    private val loader: ClassLoader get() = ResourceTable::class.java.classLoader

    private val entries: Map<Int, Entry> by lazy {
        val map = HashMap<Int, Entry>()
        loader.getResources("komikku-res/packages.txt").toList().forEach { url ->
            url.openStream().bufferedReader().readLines().filter { it.isNotBlank() }.forEach { pkg ->
                loader.getResourceAsStream("komikku-res/$pkg/index.txt")?.bufferedReader()?.useLines { lines ->
                    lines.forEach { line ->
                        val (id, type, name) = line.split(' ')
                        map[id.removePrefix("0x").toLong(16).toInt()] = Entry(pkg, type, name)
                    }
                }
            }
        }
        map
    }

    private val byName: Map<String, Int> by lazy { entries.entries.associate { (id, e) -> "${e.type}/${e.name}" to id } }

    @JvmStatic
    fun entry(id: Int): Entry? = entries[id]

    @JvmStatic
    fun identifier(type: String, name: String): Int = byName["$type/$name"] ?: 0

    private fun require(id: Int): Entry = entries[id] ?: throw NotFound("Resource ID #0x${Integer.toHexString(id)}")

    class NotFound(message: String) : RuntimeException(message)

    // --- files (drawable, mipmap, raw, xml, font…) ---

    /** Qualified folders to try, most specific first (night mode and densities are desktop choices). */
    private fun folders(type: String) = listOf(
        type, "$type-nodpi", "$type-anydpi", "$type-anydpi-v24", "$type-anydpi-v26", "$type-v24", "$type-v26",
        "$type-xxxhdpi", "$type-xxhdpi", "$type-xhdpi", "$type-hdpi", "$type-mdpi",
    )

    /** Path (in the classpath) of the file of a file-based resource, e.g. `komikku-res/pkg/res/drawable/x.xml`. */
    @JvmStatic
    fun filePath(id: Int): String? {
        val e = require(id)
        // The owning package first, then the other modules (Android merges their resources)
        for (pkg in listOf(e.pkg) + packages.filter { it != e.pkg }) {
            for (folder in folders(e.type)) {
                for (ext in listOf("xml", "png", "webp", "jpg", "jpeg", "9.png", "ttf", "otf", "json", "txt", "gif")) {
                    val path = "komikku-res/$pkg/res/$folder/${e.name}.$ext"
                    if (loader.getResource(path) != null) return path
                }
            }
        }
        return null
    }

    @JvmStatic
    fun open(id: Int): InputStream {
        val path = filePath(id) ?: throw NotFound("No file for resource ${entries[id]}")
        return loader.getResourceAsStream(path)!!
    }

    /** An Android XmlResourceParser over a res/xml file (kxml2 does the parsing, AttributeSet maps onto it). */
    @JvmStatic
    fun xml(id: Int): android.content.res.XmlResourceParser {
        val parser = org.kxml2.io.KXmlParser().apply {
            setFeature(org.xmlpull.v1.XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(open(id), "UTF-8")
        }
        val handler = java.lang.reflect.InvocationHandler { _, method, args ->
            val arguments = args ?: emptyArray()
            when (method.name) {
                "close" -> null
                "getAttributeValue" if arguments.size == 2 && arguments[0] is String? && arguments[1] is String ->
                    parser.getAttributeValue(arguments[0] as String?, arguments[1] as String)
                "getPositionDescription" -> parser.positionDescription
                else -> {
                    val target = org.kxml2.io.KXmlParser::class.java.methods
                        .firstOrNull { it.name == method.name && it.parameterTypes.contentEquals(method.parameterTypes) }
                        ?: throw UnsupportedOperationException("XmlResourceParser.${method.name} on desktop")
                    try {
                        target.invoke(parser, *arguments)
                    } catch (e: java.lang.reflect.InvocationTargetException) {
                        throw e.targetException
                    }
                }
            }
        }
        return java.lang.reflect.Proxy.newProxyInstance(
            loader,
            arrayOf(android.content.res.XmlResourceParser::class.java),
            handler,
        ) as android.content.res.XmlResourceParser
    }

    // --- values ---

    private val values = ConcurrentHashMap<String, Map<String, Element>>()

    /** `<type>/<name>` → XML element, from `res/values*` (default + night/version folders are ignored). */
    private fun valuesOf(pkg: String): Map<String, Element> = values.getOrPut(pkg) {
        val map = HashMap<String, Element>()
        val list = loader.getResourceAsStream("komikku-res/$pkg/values.txt")?.bufferedReader()?.readLines().orEmpty()
        val factory = DocumentBuilderFactory.newInstance()
        list.filter { it.isNotBlank() }.forEach { file ->
            val root = loader.getResourceAsStream("komikku-res/$pkg/res/$file")
                ?.use { runCatching { factory.newDocumentBuilder().parse(it).documentElement }.getOrNull() }
                ?: return@forEach
            root.children().forEach { el ->
                val name = el.getAttribute("name").replace('.', '_')
                val type = when (el.tagName) {
                    "string-array", "integer-array", "array" -> "array"
                    "item" -> el.getAttribute("type")
                    else -> el.tagName
                }
                // First definition wins: the app's files (x.xml) come before the libraries' (x__n.xml)
                if (name.isNotEmpty()) map.putIfAbsent("$type/$name", el)
            }
        }
        map
    }

    /** Android framework resources (package 0x01): there is no framework theme on desktop, their defaults apply. */
    private fun isFramework(id: Int) = id ushr 24 == 0x01 && id !in entries

    private fun value(id: Int): Element? {
        if (isFramework(id)) return null
        val e = require(id)
        val key = "${e.type}/${e.name}"
        // Android merges the values of every module: a library's value can sit behind the app's id
        return valuesOf(e.pkg)[key] ?: packages.firstNotNullOfOrNull { valuesOf(it)[key] }
    }

    private val packages by lazy { entries.values.map { it.pkg }.distinct() }

    private fun resolveReference(text: String): String {
        val ref = Regex("@(?:[a-z.]+:)?([a-z]+)/([A-Za-z0-9_.]+)").matchEntire(text.trim()) ?: return text
        val (type, name) = ref.destructured
        val id = identifier(type, name.replace('.', '_'))
        return when {
            id == 0 -> text
            type == "string" -> getString(id)
            else -> value(id)?.textContent?.let(::resolveReference) ?: text
        }
    }

    @JvmStatic
    fun getString(id: Int): String {
        val e = require(id)
        return stringResolver(e.name)
            ?: value(id)?.textContent?.let { unescape(resolveReference(it)) }
            ?: throw NotFound("String resource ${e.name}")
    }

    @JvmStatic
    fun getString(id: Int, vararg args: Any?): String = String.format(Locale.getDefault(), getString(id), *args)

    @JvmStatic
    fun getQuantityString(id: Int, quantity: Int, vararg args: Any?): String {
        val e = require(id)
        val text = pluralResolver(e.name, quantity)
            ?: value(id)?.children()?.let { items ->
                val wanted = if (quantity == 1) "one" else "other"
                (items.firstOrNull { it.getAttribute("quantity") == wanted } ?: items.lastOrNull())?.textContent
            }?.let(::unescape)
            ?: throw NotFound("Plurals resource ${e.name}")
        return if (args.isEmpty()) text else String.format(Locale.getDefault(), text, *args)
    }

    @JvmStatic
    fun getStringArray(id: Int): Array<String> =
        value(id)?.children()?.map { unescape(resolveReference(it.textContent)) }?.toTypedArray()
            ?: throw NotFound("Array resource ${require(id).name}")

    @JvmStatic
    fun getIntArray(id: Int): IntArray = getStringArray(id).map { it.trim().toInt() }.toIntArray()

    @JvmStatic
    fun getColor(id: Int): Int {
        if (isFramework(id)) return 0
        val text = resolveReference(value(id)?.textContent?.trim() ?: throw NotFound("Color ${require(id).name}"))
        return parseColor(text)
    }

    @JvmStatic
    fun getBoolean(id: Int): Boolean = resolveReference(value(id)?.textContent ?: "false").trim().toBoolean()

    @JvmStatic
    fun getInteger(id: Int): Int = resolveReference(value(id)?.textContent ?: "0").trim().toInt()

    /** Dimension in pixels (density 1: dp = sp = px). */
    @JvmStatic
    fun getDimension(id: Int): Float {
        if (isFramework(id)) return 0f
        val text = resolveReference(value(id)?.textContent ?: throw NotFound("Dimen ${require(id).name}")).trim()
        return text.takeWhile { it.isDigit() || it == '.' || it == '-' }.toFloatOrNull() ?: 0f
    }

    @JvmStatic
    fun parseColor(text: String): Int {
        val hex = text.removePrefix("#")
        val argb = when (hex.length) {
            3 -> "FF" + hex.map { "$it$it" }.joinToString("")
            4 -> hex.map { "$it$it" }.joinToString("")
            6 -> "FF$hex"
            else -> hex
        }
        return argb.toLong(16).toInt()
    }

    private fun unescape(text: String) = text.trim().removeSurrounding("\"")
        .replace("\\'", "'").replace("\\\"", "\"").replace("\\n", "\n").replace("\\@", "@").replace("\\?", "?")

    private fun Element.children(): List<Element> =
        (0 until childNodes.length).map { childNodes.item(it) }.filterIsInstance<Element>()
}
