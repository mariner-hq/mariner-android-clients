package blue.mariner.mariner.core.playback

import androidx.media3.common.C
import androidx.media3.common.util.Consumer
import androidx.media3.extractor.text.CuesWithTiming
import androidx.media3.extractor.text.SubtitleParser

/**
 * Wraps a Media3 subtitle parser and shifts absolute content-time WebVTT cue
 * timing to the session timeline.
 *
 * When HLS starts or reanchors at `start_seconds`, Media3 timeline position 0
 * represents that content offset while side-loaded WebVTT cues stay in
 * absolute content time. This parser subtracts `contentOffsetSeconds` from
 * each cue start, clamps cues spanning the anchor to start at 0, and drops
 * cues that ended before the anchor. Unknown-duration cues with a known start
 * keep their shifted start.
 *
 * Opts into Media3's unstable subtitle parser API only at this adapter class
 * boundary; the rest of the module consumes pure playback models.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class PlaybackOffsetSubtitleParser(
    private val delegate: SubtitleParser,
    contentOffsetSeconds: Double
) : SubtitleParser {
    private val offsetUs: Long = (contentOffsetSeconds * C.MICROS_PER_SECOND).toLong()

    override fun parse(
        input: ByteArray,
        offset: Int,
        length: Int,
        options: SubtitleParser.OutputOptions,
        output: Consumer<CuesWithTiming>
    ) {
        if (offsetUs <= 0L) {
            delegate.parse(input, offset, length, options, output)
            return
        }
        delegate.parse(input, offset, length, options) { cuesWithTiming ->
            shift(cuesWithTiming)?.let(output::accept)
        }
    }

    override fun getCueReplacementBehavior(): Int = delegate.getCueReplacementBehavior()

    override fun reset() {
        delegate.reset()
    }

    private fun shift(cuesWithTiming: CuesWithTiming): CuesWithTiming? {
        val startUs = cuesWithTiming.startTimeUs
        val durationUs = cuesWithTiming.durationUs
        if (startUs == C.TIME_UNSET) return cuesWithTiming
        if (durationUs == C.TIME_UNSET) {
            return CuesWithTiming(
                cuesWithTiming.cues,
                (startUs - offsetUs).coerceAtLeast(0L),
                C.TIME_UNSET
            )
        }
        val endUs = startUs + durationUs
        if (endUs <= offsetUs) return null
        val shiftedStartUs = (startUs - offsetUs).coerceAtLeast(0L)
        val shiftedEndUs = endUs - offsetUs
        val shiftedDurationUs = shiftedEndUs - shiftedStartUs
        if (shiftedDurationUs <= 0L) return null
        return CuesWithTiming(cuesWithTiming.cues, shiftedStartUs, shiftedDurationUs)
    }
}
