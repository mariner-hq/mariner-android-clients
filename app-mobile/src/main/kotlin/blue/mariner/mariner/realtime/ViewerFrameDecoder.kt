package blue.mariner.mariner.realtime

import blue.mariner.mariner.core.api.MarinerJson
import blue.mariner.mariner.core.api.SseFrame
import blue.mariner.mariner.core.playback.events.ViewerEventEnvelope
import blue.mariner.mariner.core.playback.events.ViewerEventName
import blue.mariner.mariner.core.playback.events.ViewerEventPolicy
import blue.mariner.mariner.core.playback.events.ViewerEventRouting
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/**
 * Routes one viewer SSE frame through the core [ViewerEventPolicy]. Only the
 * payload needed for routing (`enrichment.progress.run_complete`) is decoded;
 * malformed or mismatched frames return null and are dropped without closing
 * the stream.
 */
object ViewerFrameDecoder {
    fun routing(frame: SseFrame): ViewerEventRouting? {
        val frameName = frame.event?.trim()?.takeIf { it.isNotEmpty() }
        if (frameName == ViewerEventEnvelope.STREAM_ERROR_NAME) {
            return ViewerEventPolicy.route(ViewerEventEnvelope.STREAM_ERROR_NAME)
        }
        val payload = parseObject(frame.data) ?: return null
        val payloadName = when (val raw = payload["event"]) {
            null, is JsonNull -> null
            is JsonPrimitive -> {
                if (!raw.isString) return null
                raw.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            }
            else -> return null
        }
        if (frameName != null && payloadName != null && frameName != payloadName) return null
        val name = payloadName ?: frameName ?: return null
        if (name == ViewerEventEnvelope.STREAM_ERROR_NAME) {
            return ViewerEventPolicy.route(name)
        }
        val runComplete = if (name == ViewerEventName.EnrichmentProgress.wireValue) {
            (payload["run_complete"] as? JsonPrimitive)?.booleanOrNull
        } else {
            null
        }
        return ViewerEventPolicy.route(name, runComplete)
    }

    private fun parseObject(raw: String): JsonObject? = try {
        MarinerJson.parseToJsonElement(raw) as? JsonObject
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}
