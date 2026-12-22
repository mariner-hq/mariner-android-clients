package blue.mariner.mariner.core.api

import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Reads trickplay `frames` entries one by one so a malformed entry cannot fail
 * the whole manifest. Only JSON objects with numeric `t`, `x` and `y` values
 * become frames; anything else is ignored.
 */
internal object TolerantTrickplayFramesSerializer : KSerializer<List<TrickplayFrame>> {
    private val delegate: KSerializer<List<TrickplayFrame>> =
        ListSerializer(TrickplayFrame.serializer())

    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun deserialize(decoder: Decoder): List<TrickplayFrame> {
        val jsonDecoder = decoder as? JsonDecoder ?: return delegate.deserialize(decoder)
        val element = jsonDecoder.decodeJsonElement()
        val array = element as? JsonArray ?: return emptyList()
        return array.mapNotNull(::decodeFrame)
    }

    override fun serialize(encoder: Encoder, value: List<TrickplayFrame>) {
        delegate.serialize(encoder, value)
    }

    private fun decodeFrame(element: JsonElement): TrickplayFrame? {
        val entry = element as? JsonObject ?: return null
        val timestamp = entry.number("t")?.doubleOrNull ?: return null
        val x = entry.number("x")?.longOrNull ?: return null
        val y = entry.number("y")?.longOrNull ?: return null
        return TrickplayFrame(timestamp = timestamp, x = x, y = y)
    }

    private fun JsonObject.number(name: String): JsonPrimitive? =
        (this[name] as? JsonPrimitive)?.takeUnless { it.isString }
}
