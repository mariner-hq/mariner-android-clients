package blue.mariner.mariner.core.playback

import android.net.Uri
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ForwardingExtractor
import androidx.media3.extractor.ForwardingExtractorOutput
import androidx.media3.extractor.ForwardingExtractorsFactory
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackAwareSeekMap
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import java.io.File

/** Retain Media3's MFRA index and per-track seeks for completed local downloads. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class LocalMediaExtractors(private val file: File) :
    ForwardingExtractorsFactory(DefaultExtractorsFactory()) {
    override fun createExtractors(): Array<Extractor> = wrap(super.createExtractors())

    override fun createExtractors(
        uri: Uri,
        responseHeaders: Map<String, List<String>>
    ): Array<Extractor> = wrap(super.createExtractors(uri, responseHeaders))

    private fun wrap(extractors: Array<Extractor>): Array<Extractor> = extractors.apply {
        forEachIndexed { index, extractor ->
            if (extractor.underlyingImplementation is FragmentedMp4Extractor) {
                this[index] = object : ForwardingExtractor(extractor) {
                    override fun init(output: ExtractorOutput) {
                        super.init(object : ForwardingExtractorOutput(output) {
                            override fun seekMap(seekMap: SeekMap) {
                                super.seekMap(withDuration(seekMap))
                            }
                        })
                    }
                }
            }
        }
    }

    // Called by the progressive loader, never during player construction on the UI thread.
    private fun withDuration(map: SeekMap): SeekMap {
        if (map.durationUs > 0 || !map.isSeekable || map !is TrackAwareSeekMap) return map
        val last = map.getSeekPoints(Long.MAX_VALUE).first
        val duration = FragmentDuration.readUs(file, last.position) ?: return map
        if (duration <= last.timeUs) return map
        return object : TrackAwareSeekMap by map {
            override fun getDurationUs(): Long = duration
        }
    }
}
