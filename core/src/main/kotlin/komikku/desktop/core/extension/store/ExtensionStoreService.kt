package komikku.desktop.core.extension.store

/*
 * Fetches extension stores. Ported from Mihon/Komikku (Apache License 2.0).
 * Supports the legacy `index.min.json` + `repo.json` format and the newer JSON/protobuf store format.
 */

import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import komikku.desktop.core.extension.AvailableExtension
import komikku.desktop.core.extension.ExtensionStore
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.okio.decodeFromBufferedSource
import kotlinx.serialization.protobuf.ProtoBuf
import okio.BufferedSource
import okio.buffer
import okio.gzip

@OptIn(ExperimentalSerializationApi::class)
class ExtensionStoreService(
    private val network: NetworkHelper,
) {
    private val json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            coerceInputValues = true
        }
    private val protoBuf = ProtoBuf

    suspend fun fetch(indexUrl: String): ExtensionStore {
        var updatedIndexUrl = indexUrl.trim()
        val networkStore: BaseNetworkExtensionStore =
            network.client.newCall(GET(updatedIndexUrl)).awaitSuccess().use { response ->
                val source = response.body.source().decompressIfGzipped()
                when (source.peek().readByte()) {
                    0x5B.toByte() -> {
                        require(updatedIndexUrl.endsWith("/index.min.json")) { "Provided legacy store url is not valid" }
                        updatedIndexUrl = updatedIndexUrl.replace("/index.min.json", "/repo.json")
                        network.client.newCall(GET(updatedIndexUrl)).awaitSuccess().use {
                            json.decodeFromBufferedSource<NetworkLegacyExtensionRepo>(it.body.source())
                        }
                    }

                    0x7B.toByte() -> {
                        try {
                            json.decodeFromBufferedSource<NetworkLegacyExtensionRepo>(source.peek())
                        } catch (e: Exception) {
                            if (e is CancellationException) throw e
                            json.decodeFromBufferedSource<NetworkExtensionStore>(source)
                        }
                    }

                    else -> {
                        protoBuf.decodeFromByteArray(NetworkExtensionStore.serializer(), source.readByteArray())
                    }
                }
            }
        if (networkStore is NetworkLegacyExtensionRepo && networkStore.indexV2 != null) {
            return fetch(networkStore.indexV2)
        }
        return networkStore.toExtensionStore(updatedIndexUrl)
    }

    suspend fun getExtensions(store: ExtensionStore): List<AvailableExtension> =
        when {
            store.extensionListUrl != null -> {
                network.client.newCall(GET(store.extensionListUrl)).awaitSuccess().use { response ->
                    val source = response.body.source().decompressIfGzipped()
                    when (source.peek().readByte()) {
                        0x7B.toByte() -> json.decodeFromBufferedSource<NetworkExtensionStore.ExtensionList>(source)
                        else -> protoBuf.decodeFromByteArray(NetworkExtensionStore.ExtensionList.serializer(), source.readByteArray())
                    }.toAvailableExtensions(store)
                }
            }

            !store.isLegacy -> {
                network.client.newCall(GET(store.indexUrl)).awaitSuccess().use { response ->
                    val source = response.body.source().decompressIfGzipped()
                    when (source.peek().readByte()) {
                        0x7B.toByte() -> json.decodeFromBufferedSource<NetworkExtensionStore>(source)
                        else -> protoBuf.decodeFromByteArray(NetworkExtensionStore.serializer(), source.readByteArray())
                    }.extensionList
                        ?.toAvailableExtensions(store)
                        .orEmpty()
                }
            }

            else -> {
                val storeBaseUrl = store.indexUrl.removeSuffix("/repo.json")
                network.client.newCall(GET("$storeBaseUrl/index.min.json")).awaitSuccess().use { response ->
                    json
                        .decodeFromBufferedSource<List<NetworkLegacyExtension>>(response.body.source())
                        .map { it.toAvailableExtension(store, storeBaseUrl) }
                }
            }
        }

    private fun BufferedSource.decompressIfGzipped(): BufferedSource {
        val isGzip =
            peek().use { peeked ->
                try {
                    peeked.readShort().toInt() == 0x1f8b
                } catch (_: Exception) {
                    false
                }
            }
        return if (isGzip) gzip().buffer() else this
    }
}
