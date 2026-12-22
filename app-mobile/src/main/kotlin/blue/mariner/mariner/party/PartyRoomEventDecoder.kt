package blue.mariner.mariner.party

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MarinerJson
import blue.mariner.mariner.core.api.PartyChatEvent
import blue.mariner.mariner.core.api.PartyEndedEvent
import blue.mariner.mariner.core.api.PartyLiveEvent
import blue.mariner.mariner.core.api.PartyTransportEvent
import blue.mariner.mariner.core.api.PartyUpdatedEvent
import blue.mariner.mariner.core.api.SseFrame
import blue.mariner.mariner.core.playback.events.PartyEventName
import blue.mariner.mariner.core.playback.party.PartyEndEvent
import blue.mariner.mariner.core.playback.party.PartyRoomEvent
import blue.mariner.mariner.core.playback.party.PartyState
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Decodes one raw room SSE frame into a core party event.
 *
 * The SSE event name and the JSON payload `event` field must agree when both
 * are present. Unknown, malformed or mismatched payloads return null so the
 * caller drops them without closing the live stream.
 */
object PartyRoomEventDecoder {
    fun decode(frame: SseFrame): PartyRoomEvent? = try {
        decodeFrame(frame)
    } catch (_: MarinerError.Decoding) {
        null
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun decodeFrame(frame: SseFrame): PartyRoomEvent? {
        val objectBody = parseObject(frame.data) ?: return null
        val payloadName = objectBody.eventName() ?: return null
        val frameName = frame.event?.trim()?.takeIf { it.isNotEmpty() }
        if (frameName != null && payloadName != frameName) return null
        return when (PartyEventName.fromWire(payloadName)) {
            null -> null
            PartyEventName.Updated -> decodeUpdated(frame.data)
            PartyEventName.Transport -> decodeTransport(frame.data)
            PartyEventName.Live -> decodeLive(frame.data)
            PartyEventName.Chat -> decodeChat(frame.data)
            PartyEventName.Ended -> decodeEnded(frame.data)
        }
    }

    private fun decodeUpdated(raw: String): PartyRoomEvent? {
        val payload = decodeOrNull<PartyUpdatedEvent>(raw) ?: return null
        val state = PartyState.fromWire(payload.state) ?: return null
        if (payload.event.trim().isNotEmpty() &&
            PartyEventName.fromWire(payload.event.trim()) != PartyEventName.Updated
        ) {
            return null
        }
        return PartyRoomEvent.Updated(
            state = state,
            seats = payload.seats.mapNotNull(PartyMappers::seat),
            transport = payload.transport?.let(PartyMappers::transport)
        )
    }

    private fun decodeTransport(raw: String): PartyRoomEvent? {
        val payload = decodeOrNull<PartyTransportEvent>(raw) ?: return null
        if (payload.event.trim().isNotEmpty() &&
            PartyEventName.fromWire(payload.event.trim()) != PartyEventName.Transport
        ) {
            return null
        }
        val transport = payload.transport?.let(PartyMappers::transport) ?: return null
        return PartyRoomEvent.Transport(transport)
    }

    private fun decodeLive(raw: String): PartyRoomEvent? {
        val payload = decodeOrNull<PartyLiveEvent>(raw) ?: return null
        if (payload.event.trim().isNotEmpty() &&
            PartyEventName.fromWire(payload.event.trim()) != PartyEventName.Live
        ) {
            return null
        }
        val transport = payload.transport?.let(PartyMappers::transport) ?: return null
        return PartyRoomEvent.Live(transport)
    }

    private fun decodeChat(raw: String): PartyRoomEvent? {
        val payload = decodeOrNull<PartyChatEvent>(raw) ?: return null
        if (payload.event.trim().isNotEmpty() &&
            PartyEventName.fromWire(payload.event.trim()) != PartyEventName.Chat
        ) {
            return null
        }
        val message = PartyMappers.chatMessage(payload.message) ?: return null
        return PartyRoomEvent.Chat(message)
    }

    private fun decodeEnded(raw: String): PartyRoomEvent? {
        val payload = decodeOrNull<PartyEndedEvent>(raw) ?: return null
        if (payload.event.trim().isNotEmpty() &&
            PartyEventName.fromWire(payload.event.trim()) != PartyEventName.Ended
        ) {
            return null
        }
        return PartyRoomEvent.Ended(PartyEndEvent.fromWire(payload.reason))
    }

    private fun parseObject(raw: String): JsonObject? = try {
        MarinerJson.parseToJsonElement(raw) as? JsonObject
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun JsonObject.eventName(): String? {
        val element = this["event"] ?: return null
        if (element is JsonNull) return null
        val primitive = element as? JsonPrimitive ?: return null
        if (!primitive.isString) return null
        return primitive.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
    }

    private inline fun <reified T> decodeOrNull(raw: String): T? = try {
        MarinerJson.decodeFromString<T>(raw)
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}
