package eu.kanade.domain.base

import android.content.Context
import eu.kanade.domain.base.BasePreferences.ExtensionInstaller
import kotlinx.coroutines.CoroutineScope
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.preference.getEnum

/**
 * Desktop: one way to install extensions, into the app's private directory (no system package installer,
 * no Shizuku). Whatever was stored, PRIVATE is used.
 */
class ExtensionInstallerPreference(
    @Suppress("UNUSED_PARAMETER") context: Context,
    preferenceStore: PreferenceStore,
) : Preference<ExtensionInstaller> {

    private val basePref = preferenceStore.getEnum(key(), defaultValue())

    override fun key() = "extension_installer"

    val entries get() = listOf(ExtensionInstaller.PRIVATE)

    override fun defaultValue() = ExtensionInstaller.PRIVATE

    override fun get(): ExtensionInstaller = ExtensionInstaller.PRIVATE

    override fun set(value: ExtensionInstaller) {
        basePref.set(ExtensionInstaller.PRIVATE)
    }

    override fun isSet() = basePref.isSet()

    override fun delete() = basePref.delete()

    override fun changes() = basePref.changes()

    override fun stateIn(scope: CoroutineScope) = basePref.stateIn(scope)
}
