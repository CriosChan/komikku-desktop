package dev.icerock.moko.resources

import android.content.Context
import dev.icerock.moko.resources.desc.Plural
import dev.icerock.moko.resources.desc.PluralFormatted
import dev.icerock.moko.resources.desc.Resource
import dev.icerock.moko.resources.desc.ResourceFormatted
import dev.icerock.moko.resources.desc.StringDesc

// moko-resources' Android-only members (StringResource.getString(context)…) as extensions for the desktop.
// Komikku files calling them get the import through a patch (translation/<module>/patches).

@Suppress("UnusedReceiverParameter")
fun StringResource.getString(context: Context): String = StringDesc.Resource(this).localized()

@Suppress("UnusedReceiverParameter")
fun StringResource.getString(context: Context, vararg args: Any): String =
    StringDesc.ResourceFormatted(this, *args).localized()

@Suppress("UnusedReceiverParameter")
fun PluralsResource.getQuantityString(context: Context, quantity: Int): String =
    StringDesc.Plural(this, quantity).localized()

@Suppress("UnusedReceiverParameter")
fun PluralsResource.getQuantityString(context: Context, quantity: Int, vararg args: Any): String =
    StringDesc.PluralFormatted(this, quantity, *args).localized()

// On Android, moko resources are Android resources with an id (R.string.x). Here, ids come from the R table the
// build generates for the app (android-compat's ResourceTable), and resources are found back by name.

/** The R.string id of this string (0 if the app's R doesn't have it). */
val StringResource.resourceId: Int
    get() = xyz.nulldev.androidcompat.res.ResourceTable.identifier("string", key)

/** The R.plurals id of this plural. */
val PluralsResource.resourceId: Int
    get() = xyz.nulldev.androidcompat.res.ResourceTable.identifier("plurals", key)

/** Android's `StringResource(R.string.x)`. Ids that aren't strings (e.g. 0) give an empty string. */
fun StringResource(resourceId: Int): StringResource {
    val name = xyz.nulldev.androidcompat.res.ResourceTable.entry(resourceId)?.name
    return name?.let { MokoResources.string(it) } ?: MokoResources.EMPTY
}

/** moko resources looked up by name in Komikku's MR/SYMR/KMR. */
object MokoResources {
    private val owners = listOf("tachiyomi.i18n.kmk.KMR", "tachiyomi.i18n.sy.SYMR", "tachiyomi.i18n.MR")

    val EMPTY = StringResource(MokoResources::class.java.classLoader, "empty", "")

    private fun lookup(kind: String, name: String): Any? {
        val getter = "get" + name.replaceFirstChar(Char::uppercaseChar)
        for (owner in owners) {
            val holder = runCatching { Class.forName("$owner\$$kind") }.getOrNull() ?: continue
            val instance = holder.getField("INSTANCE").get(null)
            val method = holder.methods.firstOrNull { it.name == getter && it.parameterCount == 0 } ?: continue
            return method.invoke(instance)
        }
        return null
    }

    private val strings = java.util.concurrent.ConcurrentHashMap<String, java.util.Optional<StringResource>>()
    private val plurals = java.util.concurrent.ConcurrentHashMap<String, java.util.Optional<PluralsResource>>()

    fun string(name: String): StringResource? =
        strings.getOrPut(name) { java.util.Optional.ofNullable(lookup("strings", name) as? StringResource) }.orElse(null)

    fun plural(name: String): PluralsResource? =
        plurals.getOrPut(name) { java.util.Optional.ofNullable(lookup("plurals", name) as? PluralsResource) }.orElse(null)

    /** Makes `context.getString(R.string.x)` (android-compat Resources) return the moko translation. */
    fun installInResourceTable() {
        xyz.nulldev.androidcompat.res.ResourceTable.stringResolver = { name -> string(name)?.let { StringDesc.Resource(it).localized() } }
        xyz.nulldev.androidcompat.res.ResourceTable.pluralResolver = { name, quantity ->
            plural(name)?.let { StringDesc.Plural(it, quantity).localized() }
        }
    }
}
