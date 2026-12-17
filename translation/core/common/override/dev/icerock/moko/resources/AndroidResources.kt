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
