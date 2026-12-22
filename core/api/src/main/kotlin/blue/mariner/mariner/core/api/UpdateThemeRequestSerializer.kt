package blue.mariner.mariner.core.api

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.descriptors.element
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Serializes [UpdateThemeRequest] with an explicit `theme_id: null` so the
 * server receives the contract's clear-override value even though the shared
 * [MarinerJson] configuration omits nulls for other requests.
 */
internal object UpdateThemeRequestSerializer : KSerializer<UpdateThemeRequest> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("UpdateThemeRequest") {
        element<String?>("theme_id", isOptional = true)
    }

    override fun serialize(encoder: Encoder, value: UpdateThemeRequest) {
        val jsonEncoder = encoder as? JsonEncoder
            ?: throw SerializationException("UpdateThemeRequest requires a JSON encoder")
        val body = buildJsonObject {
            val themeId = value.themeId
            if (themeId == null) {
                put("theme_id", JsonNull)
            } else {
                put("theme_id", JsonPrimitive(themeId))
            }
        }
        jsonEncoder.encodeJsonElement(body)
    }

    override fun deserialize(decoder: Decoder): UpdateThemeRequest {
        val jsonDecoder = decoder as? JsonDecoder
            ?: throw SerializationException("UpdateThemeRequest requires a JSON decoder")
        val body = jsonDecoder.decodeJsonElement() as? JsonObject
            ?: throw SerializationException("UpdateThemeRequest body must be an object")
        val element = body["theme_id"]
        val themeId = when {
            element == null || element is JsonNull -> null
            else -> element.jsonPrimitive.content
        }
        return UpdateThemeRequest(themeId = themeId)
    }
}
