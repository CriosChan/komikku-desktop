package komikku.desktop.core.extension.store

/*
 * Network models of extension stores (repositories). Ported from Mihon/Komikku
 * (Apache License 2.0).
 */

import komikku.desktop.core.extension.AvailableExtension
import komikku.desktop.core.extension.ExtensionSourceInfo
import komikku.desktop.core.extension.ExtensionStore
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames
import kotlinx.serialization.protobuf.ProtoNumber

sealed interface BaseNetworkExtensionStore {
    fun toExtensionStore(indexUrl: String): ExtensionStore
}

@Serializable
data class NetworkLegacyExtensionRepo(
    @SerialName("index_v2")
    val indexV2: String? = null,
    val meta: Meta,
) : BaseNetworkExtensionStore {
    @Serializable
    data class Meta(
        val name: String,
        val shortName: String? = null,
        val website: String,
        val signingKeyFingerprint: String,
    )

    override fun toExtensionStore(indexUrl: String) =
        ExtensionStore(
            indexUrl = indexUrl,
            name = meta.name,
            badgeLabel = meta.shortName ?: meta.name,
            signingKey = meta.signingKeyFingerprint,
            website = meta.website,
            isLegacy = true,
            extensionListUrl = null,
        )
}

@Serializable
data class NetworkLegacyExtension(
    val name: String,
    val pkg: String,
    val apk: String,
    val lang: String,
    val code: Long,
    val version: String,
    val nsfw: Int,
    val sources: List<Source>? = null,
) {
    @Serializable
    data class Source(
        val id: Long,
        val lang: String,
        val name: String,
        val baseUrl: String,
    )

    fun toAvailableExtension(
        store: ExtensionStore,
        storeBaseUrl: String,
    ) = AvailableExtension(
        name = name.substringAfter("Tachiyomi: "),
        pkgName = pkg,
        apkUrl = "$storeBaseUrl/apk/$apk",
        iconUrl = "$storeBaseUrl/icon/$pkg.png",
        libVersion = version.substringBeforeLast('.').toDoubleOrNull() ?: 0.0,
        versionCode = code,
        versionName = version,
        lang = lang,
        isNsfw = nsfw == 1,
        signatureHash = store.signingKey,
        storeIndexUrl = store.indexUrl,
        storeName = store.name,
        sources =
            sources.orEmpty().map { ExtensionSourceInfo(it.id, it.name, it.lang, it.baseUrl) },
    )
}

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class NetworkExtensionStore(
    @ProtoNumber(1) val name: String,
    @ProtoNumber(2) val badgeLabel: String,
    @ProtoNumber(3) val signingKey: String,
    @ProtoNumber(4) val contact: Contact,
    @ProtoNumber(101) val extensionList: ExtensionList? = null,
    @ProtoNumber(102) val extensionListUrl: String? = null,
) : BaseNetworkExtensionStore {
    @Serializable
    data class Contact(
        @ProtoNumber(1) val website: String,
        @ProtoNumber(2) val discord: String? = null,
    )

    @Serializable
    data class ExtensionList(
        @ProtoNumber(1) val extensions: List<Extension>,
    )

    @Serializable
    data class Extension(
        @ProtoNumber(1) val name: String,
        @ProtoNumber(2) val packageName: String,
        @ProtoNumber(3) val resources: Resources,
        @ProtoNumber(4) val extensionLib: String,
        @ProtoNumber(5) val versionCode: Long,
        @ProtoNumber(6) val versionName: String,
        @ProtoNumber(7) val contentWarning: ContentWarning = ContentWarning.UNSPECIFIED,
        @ProtoNumber(8) val sources: List<Source> = emptyList(),
    )

    @Serializable
    data class Resources(
        @ProtoNumber(1) val apkUrl: String,
        @ProtoNumber(2) val iconUrl: String,
        @ProtoNumber(501) val jarUrl: String? = null,
    )

    @Serializable
    data class Source(
        @ProtoNumber(1) val id: Long,
        @ProtoNumber(2) val name: String,
        @ProtoNumber(3) val language: String,
        @ProtoNumber(4) val homeUrl: String = "",
        @ProtoNumber(5) val mirrorUrls: List<String> = emptyList(),
        @ProtoNumber(7) val message: String? = null,
    )

    @Serializable
    enum class ContentWarning {
        @ProtoNumber(0)
        @JsonNames("CONTENT_WARNING_UNSPECIFIED")
        UNSPECIFIED,

        @ProtoNumber(1)
        @JsonNames("CONTENT_WARNING_SAFE")
        SAFE,

        @ProtoNumber(2)
        @JsonNames("CONTENT_WARNING_MIXED")
        MIXED,

        @ProtoNumber(3)
        @JsonNames("CONTENT_WARNING_NSFW")
        NSFW,
    }

    override fun toExtensionStore(indexUrl: String) =
        ExtensionStore(
            indexUrl = indexUrl,
            name = name,
            badgeLabel = badgeLabel,
            signingKey = signingKey,
            website = contact.website,
            isLegacy = false,
            extensionListUrl = extensionListUrl,
        )
}

fun NetworkExtensionStore.ExtensionList.toAvailableExtensions(store: ExtensionStore): List<AvailableExtension> =
    extensions.map { extension ->
        val lang = extension.sources.map { it.language }.toSet()
        AvailableExtension(
            name = extension.name,
            pkgName = extension.packageName,
            apkUrl = extension.resources.apkUrl,
            jarUrl = extension.resources.jarUrl,
            iconUrl = extension.resources.iconUrl,
            libVersion = extension.extensionLib.toDoubleOrNull() ?: 0.0,
            versionCode = extension.versionCode,
            versionName = extension.versionName,
            lang = if (lang.size == 1) lang.first() else "all",
            isNsfw = extension.contentWarning >= NetworkExtensionStore.ContentWarning.MIXED,
            signatureHash = store.signingKey,
            storeIndexUrl = store.indexUrl,
            storeName = store.name,
            sources = extension.sources.map { ExtensionSourceInfo(it.id, it.name, it.language, it.homeUrl) },
        )
    }
