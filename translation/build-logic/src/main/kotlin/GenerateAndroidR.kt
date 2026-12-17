import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * aapt for the JVM: generates `<package>.R` from Android `res/` folders, with the same field names as on Android,
 * plus `komikku-res/<package>/index.txt` (`id type name`) so the desktop runtime can find a resource from its id.
 */
@CacheableTask
abstract class GenerateAndroidR : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val resDirs: ConfigurableFileCollection

    /** Folders whose XML files are all `values` (moko-resources `base/` folders merged into the app's R). */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val valuesDirs: ConfigurableFileCollection

    /** Android libraries (AAR files): their symbols (R.txt) are merged in, and each gets its own `<package>.R`. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val aars: ConfigurableFileCollection

    @get:Input
    abstract val packageName: Property<String>

    /** Other packages getting the same R (Android libraries' R include their dependencies' resources). */
    @get:Input
    abstract val aliasPackages: org.gradle.api.provider.ListProperty<String>

    /** Base of the ids (0x7f for apps); keeps ids of different modules apart. */
    @get:Input
    abstract val packageId: Property<Int>

    @get:OutputDirectory
    abstract val sourceDir: DirectoryProperty

    @get:OutputDirectory
    abstract val resourceDir: DirectoryProperty

    private class Symbols {
        val types = sortedMapOf<String, MutableSet<String>>()
        val styleables = sortedMapOf<String, MutableList<String>>()

        fun add(type: String, name: String) {
            types.getOrPut(type) { sortedSetOf() } += name.replace('.', '_').replace('-', '_')
        }
    }

    @TaskAction
    fun generate() {
        val all = Symbols()
        val factory = DocumentBuilderFactory.newInstance()
        resDirs.files.filter { it.isDirectory }.forEach { res ->
            res.listFiles().orEmpty().filter { it.isDirectory }.forEach { dir ->
                val type = dir.name.substringBefore('-')
                dir.listFiles().orEmpty().filter { it.isFile }.forEach { file ->
                    if (type == "values") {
                        val root = runCatching { factory.newDocumentBuilder().parse(file).documentElement }.getOrNull()
                        root?.childElements()?.forEach { readValue(it, all::add, all.styleables) }
                    } else {
                        all.add(type, file.name.substringBefore('.'))
                        if (file.extension == "xml") {
                            Regex("@\\+id/([A-Za-z0-9_.]+)").findAll(file.readText()).forEach { all.add("id", it.groupValues[1]) }
                        }
                    }
                }
            }
        }
        valuesDirs.files.filter { it.isDirectory }.forEach { dir ->
            dir.listFiles().orEmpty().filter { it.extension == "xml" }.forEach { file ->
                val root = runCatching { factory.newDocumentBuilder().parse(file).documentElement }.getOrNull()
                root?.childElements()?.forEach { readValue(it, all::add, all.styleables) }
            }
        }
        val libraries = aars.files.filter { it.isFile }.mapNotNull { readAar(it) }
        libraries.forEach { (_, lib) ->
            lib.types.forEach { (type, names) -> names.forEach { all.add(type, it) } }
            lib.styleables.forEach { (name, attrs) -> all.styleables.putIfAbsent(name, attrs) }
        }
        all.styleables.values.flatten().filterNot { it.startsWith("android:") }.forEach { all.add("attr", it) }

        // Ids: one table for everything (Android's final R has a single id per resource).
        val ids = mutableMapOf<String, Int>()
        val index = StringBuilder()
        all.types.keys.forEachIndexed { t, type ->
            all.types.getValue(type).forEachIndexed { i, name ->
                val id = (packageId.get() shl 24) or ((t + 1) shl 16) or i
                ids["$type/$name"] = id
                index.append("0x${id.toString(16)} $type $name\n")
            }
        }

        val pkg = packageName.get()
        val out = sourceDir.get().asFile
        out.deleteRecursively()
        (listOf(pkg) + aliasPackages.get()).forEach { writeR(out, it, all, ids) }
        libraries.groupBy({ it.first }, { it.second }).forEach { (libPkg, libs) ->
            if (libPkg == pkg || libPkg in aliasPackages.get()) return@forEach
            val merged = Symbols()
            libs.forEach { lib ->
                lib.types.forEach { (type, names) -> names.forEach { merged.add(type, it) } }
                lib.styleables.forEach { (name, attrs) -> merged.styleables.putIfAbsent(name, attrs) }
            }
            writeR(out, libPkg, merged, ids)
        }

        val base = resourceDir.get().asFile.resolve("komikku-res")
        base.deleteRecursively()
        base.resolve(pkg).mkdirs()
        base.resolve("packages.txt").writeText("$pkg\n")
        base.resolve("$pkg/index.txt").writeText(index.toString())
        // The files themselves, merged like Android does (later dirs don't override earlier ones).
        val res = base.resolve("$pkg/res")
        resDirs.files.filter { it.isDirectory }.forEachIndexed { index, dir ->
            dir.walkTopDown().filter { it.isFile }.forEach { file ->
                val target = res.resolve(file.relativeTo(dir).path)
                when {
                    !target.exists() -> file.copyTo(target)
                    // values are merged entry by entry, not file by file: keep the library's file next to the app's
                    target.parentFile.name.startsWith("values") ->
                        file.copyTo(target.resolveSibling("${target.nameWithoutExtension}__$index.${target.extension}"))
                }
            }
        }
        val ownValues = res.resolve("values").listFiles().orEmpty().filter { it.extension == "xml" }.sorted()
        // The Android libraries' default values (androidx dimens, colors…) come last: the app's win, as on Android.
        val libraryValues = aars.files.filter { it.isFile }.mapNotNull { aar ->
            java.util.zip.ZipFile(aar).use { zip ->
                val entry = zip.getEntry("res/values/values.xml") ?: return@use null
                val target = res.resolve("values/aar__${aar.nameWithoutExtension}.xml")
                zip.getInputStream(entry).use { input -> target.outputStream().use { input.copyTo(it) } }
                target
            }
        }.sorted()
        base.resolve("$pkg/values.txt").writeText((ownValues + libraryValues).joinToString("") { "values/${it.name}\n" })
    }

    private fun writeR(out: File, pkg: String, symbols: Symbols, ids: Map<String, Int>) {
        val java = StringBuilder()
        java.append("package $pkg;\n\n// Generated by GenerateAndroidR (translation layer). Do not edit.\n")
        java.append("@SuppressWarnings({\"unused\", \"SpellCheckingInspection\"})\npublic final class R {\n")
        symbols.types.forEach { (type, names) ->
            if (type == "styleable") return@forEach
            java.append("    public static final class $type {\n")
            names.forEach { name ->
                java.append("        public static final int $name = 0x${ids.getValue("$type/$name").toString(16)};\n")
            }
            java.append("    }\n")
        }
        if (symbols.styleables.isNotEmpty()) {
            java.append("    public static final class styleable {\n")
            symbols.styleables.forEach { (name, attrs) ->
                val fieldName = name.replace('.', '_')
                val values = attrs.map { attr ->
                    if (attr.startsWith("android:")) 0x01010000 else ids["attr/${attr.replace('.', '_')}"] ?: 0
                }
                java.append("        public static final int[] $fieldName = { ${values.joinToString { "0x" + it.toString(16) }} };\n")
                attrs.forEachIndexed { i, attr ->
                    java.append("        public static final int ${fieldName}_${attr.replace(':', '_').replace('.', '_')} = $i;\n")
                }
            }
            java.append("    }\n")
        }
        java.append("}\n")
        val file = out.resolve(pkg.replace('.', '/') + "/R.java")
        file.parentFile.mkdirs()
        file.writeText(java.toString())
    }

    /** (package, symbols) of an AAR, from its AndroidManifest.xml and R.txt. */
    private fun readAar(aar: File): Pair<String, Symbols>? = java.util.zip.ZipFile(aar).use { zip ->
        val manifest = zip.getEntry("AndroidManifest.xml")?.let { zip.getInputStream(it).readBytes().decodeToString() }
            ?: return null
        val pkg = Regex("package=\"([^\"]+)\"").find(manifest)?.groupValues?.get(1) ?: return null
        val rTxt = zip.getEntry("R.txt")?.let { zip.getInputStream(it).readBytes().decodeToString() } ?: return pkg to Symbols()
        val symbols = Symbols()
        val styleableNames = mutableSetOf<String>()
        val styleableAttrs = mutableMapOf<String, MutableMap<Int, String>>()
        rTxt.lineSequence().forEach { line ->
            val parts = line.split(' ')
            if (parts.size < 4) return@forEach
            when {
                parts[0] == "int[]" && parts[1] == "styleable" -> styleableNames += parts[2]
                parts[0] == "int" && parts[1] == "styleable" -> Unit
                parts[0] == "int" -> symbols.add(parts[1], parts[2])
            }
        }
        rTxt.lineSequence().forEach { line ->
            val parts = line.split(' ')
            if (parts.size == 4 && parts[0] == "int" && parts[1] == "styleable") {
                val owner = styleableNames.filter { parts[2].startsWith(it + "_") }.maxByOrNull { it.length } ?: return@forEach
                var attr = parts[2].removePrefix(owner + "_")
                if (attr.startsWith("android_")) attr = "android:" + attr.removePrefix("android_")
                styleableAttrs.getOrPut(owner) { sortedMapOf() }[parts[3].toInt()] = attr
            }
        }
        styleableNames.forEach { name ->
            symbols.styleables[name] = styleableAttrs[name]?.values?.toMutableList() ?: mutableListOf()
        }
        pkg to symbols
    }

    private fun readValue(
        element: Element,
        add: (String, String) -> Unit,
        styleables: MutableMap<String, MutableList<String>>,
    ) {
        val name = element.getAttribute("name").takeIf { it.isNotEmpty() } ?: return
        when (element.tagName) {
            "string", "plurals", "color", "dimen", "bool", "integer", "fraction", "drawable" -> add(element.tagName, name)
            "string-array", "integer-array", "array" -> add("array", name)
            "style" -> add("style", name)
            "attr" -> if (!name.startsWith("android:")) add("attr", name)
            "item" -> add(element.getAttribute("type").ifEmpty { return }, name)
            "public" -> Unit
            "declare-styleable" -> {
                val attrs = styleables.getOrPut(name) { mutableListOf() }
                element.childElements().filter { it.tagName == "attr" }.forEach { attr ->
                    val attrName = attr.getAttribute("name")
                    if (attrName !in attrs) attrs += attrName
                }
            }
        }
    }

    private fun Element.childElements(): List<Element> =
        (0 until childNodes.length).map { childNodes.item(it) }.filterIsInstance<Element>()
}

/** `BuildConfig` of an Android module, with the fields given by the build script. */
@CacheableTask
abstract class GenerateBuildConfig : DefaultTask() {
    @get:Input
    abstract val packageName: Property<String>

    @get:Input
    abstract val fields: org.gradle.api.provider.MapProperty<String, String>

    @get:OutputDirectory
    abstract val sourceDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val pkg = packageName.get()
        val body = fields.get().entries.joinToString("\n") { (name, typeAndValue) ->
            val type = typeAndValue.substringBefore(' ')
            val value = typeAndValue.substringAfter(' ')
            "    public static final $type $name = $value;"
        }
        val file: File = sourceDir.get().asFile.resolve(pkg.replace('.', '/') + "/BuildConfig.java")
        file.parentFile.mkdirs()
        file.writeText("package $pkg;\n\n// Generated (translation layer). Do not edit.\npublic final class BuildConfig {\n$body\n}\n")
    }
}

/**
 * ViewBinding classes for the module's layouts (same names and fields as Android's), so View-based code compiles.
 * Views can't be inflated on the desktop: inflate/bind throw, the screens using them are replaced by overrides.
 */
@CacheableTask
abstract class GenerateViewBindings : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val layoutDirs: ConfigurableFileCollection

    @get:Input
    abstract val packageName: Property<String>

    /** Layout names (without .xml) whose binding isn't generated: their views are replaced on the desktop. */
    @get:Input
    abstract val excludedLayouts: SetProperty<String>

    @get:OutputDirectory
    abstract val sourceDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val excluded = excludedLayouts.getOrElse(emptySet())
        val pkg = packageName.get() + ".databinding"
        val out = sourceDir.get().asFile.resolve(pkg.replace('.', '/'))
        out.deleteRecursively()
        out.mkdirs()
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        layoutDirs.files.filter { it.isDirectory }.flatMap { it.listFiles().orEmpty().toList() }
            .filter { it.extension == "xml" && it.nameWithoutExtension !in excluded }.forEach { file ->
                val root = factory.newDocumentBuilder().parse(file).documentElement
                val className = file.nameWithoutExtension.split('_').joinToString("") { it.replaceFirstChar(Char::uppercase) } + "Binding"
                val fields = mutableListOf<Pair<String, String>>()
                fun visit(element: Element) {
                    val id = element.getAttributeNS("http://schemas.android.com/apk/res/android", "id")
                    if (id.startsWith("@+id/") || id.startsWith("@id/")) {
                        val name = id.substringAfter('/').split('_').mapIndexed { i, part ->
                            if (i == 0) part else part.replaceFirstChar(Char::uppercase)
                        }.joinToString("")
                        if (fields.none { it.first == name }) fields += name to viewType(element.tagName)
                    }
                    element.childElements().forEach(::visit)
                }
                visit(root)
                val rootType = viewType(root.tagName)
                val java = buildString {
                    append("package $pkg;\n\n// Generated (translation layer): Android layout ${file.name}, not inflatable on desktop.\n")
                    append("public final class $className {\n")
                    append("    private final $rootType rootView;\n")
                    fields.forEach { (name, type) -> append("    public final $type $name;\n") }
                    append("\n    private $className() {\n        throw unsupported();\n    }\n\n")
                    append("    public $rootType getRoot() {\n        return rootView;\n    }\n\n")
                    append("    public static $className inflate(android.view.LayoutInflater inflater) {\n        throw unsupported();\n    }\n\n")
                    append("    public static $className inflate(android.view.LayoutInflater inflater, android.view.ViewGroup parent, boolean attachToParent) {\n        throw unsupported();\n    }\n\n")
                    append("    public static $className bind(android.view.View rootView) {\n        throw unsupported();\n    }\n\n")
                    append("    private static UnsupportedOperationException unsupported() {\n")
                    append("        return new UnsupportedOperationException(\"Android layout ${file.name} has no desktop version yet\");\n    }\n}\n")
                }
                out.resolve("$className.java").writeText(java)
            }
    }

    private fun viewType(tag: String): String = when {
        '.' in tag -> tag
        tag == "View" || tag == "ViewStub" || tag == "SurfaceView" || tag == "TextureView" -> "android.view.$tag"
        tag == "WebView" -> "android.webkit.WebView"
        else -> "android.widget.$tag"
    }

    private fun Element.childElements(): List<Element> =
        (0 until childNodes.length).map { childNodes.item(it) }.filterIsInstance<Element>()
}
