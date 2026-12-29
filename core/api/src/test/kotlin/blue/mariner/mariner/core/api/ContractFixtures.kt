package blue.mariner.mariner.core.api

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** Keep the pinned schema and payloads independent of the client serializers. */
internal object ContractFixtures {
    val manifest by lazy { load("openapi-used.json") }
    val payloads by lazy { load("openapi-dto-fixtures.json") }

    private fun load(name: String): JsonObject {
        val stream = checkNotNull(javaClass.classLoader?.getResourceAsStream("contracts/$name")) {
            "missing contract resource $name"
        }
        return Json.parseToJsonElement(stream.bufferedReader().use { it.readText() }).jsonObject
    }
}

internal fun fixture(name: String): String = ContractFixtures.payloads.getValue(name).toString()

/** Each explicit manifest key has one serializer and a typed check of the decoded values. */
internal class DtoFixture<T>(
    val name: String,
    val serializer: KSerializer<T>,
    private val verify: (T) -> Unit
) {
    fun decodeAndVerify(payload: JsonObject) {
        verify(MarinerJson.decodeFromString(serializer, payload.toString()))
    }
}

internal val dtoFixtures: Map<String, DtoFixture<*>> by lazy {
    val all = accountDtoFixtures + libraryDtoFixtures + playbackDtoFixtures + partyDtoFixtures
    all.associateBy { it.name }.also { check(it.size == all.size) { "Duplicate DTO check" } }
}
