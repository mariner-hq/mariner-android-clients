package blue.mariner.mariner.core.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import retrofit2.Response

internal sealed interface PersonalPage<T> {
    val items: List<T>
    val offset: Long
    val limit: Long
    val hasMore: Boolean
}

@Serializable
internal data class DownloadPage(
    override val items: List<DownloadResponse>,
    override val offset: Long,
    override val limit: Long,
    @SerialName("has_more") override val hasMore: Boolean
) : PersonalPage<DownloadResponse>

@Serializable
internal data class SessionPage(
    override val items: List<SessionResponse>,
    override val offset: Long,
    override val limit: Long,
    @SerialName("has_more") override val hasMore: Boolean
) : PersonalPage<SessionResponse>

// Bound a broken server that keeps asserting has_more even with fresh IDs.
private const val MAX_PAGES = 1_000

/**
 * Download reconciliation treats absence as deletion. Only publish a complete list.
 * The first GET stays query-free for legacy array servers; v0.6 PageWindow returns
 * a full window and promises a visible successor whenever has_more is true.
 */
internal suspend fun <T> personalList(
    pageSerializer: DeserializationStrategy<PersonalPage<T>>,
    itemSerializer: KSerializer<T>,
    id: (T) -> String,
    userId: (T) -> String,
    valid: (T) -> Boolean = { true },
    fetch: suspend (Long?, Long?) -> Response<JsonElement>
): List<T> = withContext(Dispatchers.Default) {
    val rows = mutableListOf<T>()
    val seen = hashSetOf<String>()
    var owner: String? = null
    var limit: Long? = null
    try {
        repeat(MAX_PAGES) {
            val offset = rows.size.toLong()
            val response = fetch(if (limit == null) null else offset, limit)
            if (response.code() != 200) invalidList()
            val body = response.body() ?: invalidList()
            val page = when {
                body is JsonArray && limit == null -> null
                body is JsonObject -> MarinerJson.decodeFromJsonElement(pageSerializer, body).also {
                    it.validateWindow(body, offset, limit)
                }
                else -> invalidList()
            }
            val items = page?.items
                ?: MarinerJson.decodeFromJsonElement(ListSerializer(itemSerializer), body)
            for (row in items) {
                val key = id(row)
                val account = userId(row)
                if (owner == null) owner = account
                if (key.isBlank() || !seen.add(key) || !valid(row)) invalidList()
                if (account.isBlank() || account != owner) invalidList()
                rows.add(row)
            }
            if (page == null || !page.hasMore) return@withContext rows
            limit = page.limit
        }
        invalidList()
    } catch (error: SerializationException) {
        throw MarinerError.Decoding(error)
    }
}

private fun PersonalPage<*>.validateWindow(
    body: JsonObject,
    expectedOffset: Long,
    expectedLimit: Long?
) {
    // Kotlin's JSON decoder also accepts quoted numbers and booleans.
    if (body["offset"] != JsonPrimitive(offset) ||
        body["limit"] != JsonPrimitive(limit) ||
        body["has_more"] != JsonPrimitive(hasMore)
    ) {
        invalidList()
    }
    if (offset != expectedOffset ||
        limit !in 1L..100L ||
        (expectedLimit != null && limit != expectedLimit)
    ) {
        invalidList()
    }
    val count = items.size.toLong()
    if (count > limit || (hasMore && count != limit) || (offset > 0 && count == 0L)) {
        invalidList()
    }
}

private fun invalidList(): Nothing = throw SerializationException("Invalid personal list response")
