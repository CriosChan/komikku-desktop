package komikku.desktop.core.extension

import kotlinx.serialization.Serializable

@Serializable
data class ExtensionStore(
    val indexUrl: String,
    val name: String,
    val badgeLabel: String,
    val signingKey: String,
    val website: String,
    val isLegacy: Boolean,
    val extensionListUrl: String?,
)

@Serializable
data class ExtensionSourceInfo(
    val id: Long,
    val name: String,
    val lang: String,
    val baseUrl: String,
)

/** An extension published by a store. */
@Serializable
data class AvailableExtension(
    val name: String,
    val pkgName: String,
    val apkUrl: String,
    val jarUrl: String? = null,
    val iconUrl: String,
    val libVersion: Double,
    val versionCode: Long,
    val versionName: String,
    val lang: String,
    val isNsfw: Boolean,
    val signatureHash: String,
    val storeIndexUrl: String,
    val storeName: String,
    val sources: List<ExtensionSourceInfo>,
)

/** An extension installed on disk (persisted in installed.json). */
@Serializable
data class InstalledExtensionInfo(
    val pkgName: String,
    val name: String,
    val versionName: String,
    val versionCode: Long,
    val libVersion: String,
    val lang: String,
    val isNsfw: Boolean,
    val jarName: String,
    val classNames: List<String>,
    val signatureHash: String?,
    val storeIndexUrl: String? = null,
    val iconUrl: String? = null,
    val sources: List<ExtensionSourceInfo> = emptyList(),
)

/** Runtime view of an installed extension. */
data class InstalledExtension(
    val info: InstalledExtensionInfo,
    val sources: List<eu.kanade.tachiyomi.source.Source>,
    val loadError: String? = null,
    val hasUpdate: Boolean = false,
    val isObsolete: Boolean = false,
    val isTrusted: Boolean = true,
)

enum class InstallStep { Pending, Downloading, Converting, Loading, Installed, Error }
