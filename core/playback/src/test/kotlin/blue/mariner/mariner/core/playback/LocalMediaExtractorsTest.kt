package blue.mariner.mariner.core.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.DiscardingTrackOutput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ForwardingTrackOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class LocalMediaExtractorsTest {
    @get:Rule
    val temporary = TemporaryFolder()

    // ffmpeg -f lavfi -i color=size=32x32:rate=24:duration=6 -f lavfi
    // -i anullsrc=r=48000:cl=stereo:d=6 -c:v libx264 -g 48 -c:a aac
    // -movflags +frag_keyframe+empty_moov+default_base_moof prepared.mp4
    @Test
    fun `prepared download seeks to a later fragment and reports its measured duration`() {
        val file = temporary.newFile("prepared.mp4")
        requireNotNull(javaClass.getResourceAsStream("/prepared.mp4")).use {
            file.writeBytes(it.readBytes())
        }
        val extractor = LocalMediaExtractors(file).createExtractors(Uri.fromFile(file), emptyMap())
            .single { it.underlyingImplementation is FragmentedMp4Extractor }
        val output = RecordingOutput()
        extractor.init(output)
        RandomAccessFile(file, "r").use { reader ->
            fun inputAt(offset: Long): DefaultExtractorInput {
                reader.seek(offset)
                return DefaultExtractorInput(reader::read, offset, reader.length())
            }
            val next = PositionHolder()
            var input = inputAt(0)
            fun readUntil(done: () -> Boolean) {
                repeat(100) {
                    if (done()) return
                    when (extractor.read(input, next)) {
                        Extractor.RESULT_SEEK -> input = inputAt(next.position)
                        Extractor.RESULT_END_OF_INPUT -> error("Unexpected end of file")
                    }
                }
                error("No extraction progress")
            }
            readUntil { output.map != null }
            val map = requireNotNull(output.map)
            assertTrue(map.isSeekable)
            val target = 4_500_000L
            val point = map.getSeekPoints(target).first
            assertTrue(point.timeUs in 4_000_000L..target)
            extractor.seek(point.position, target)
            input = inputAt(point.position)
            output.videoTime = null
            readUntil { output.videoTime != null }
            assertTrue(requireNotNull(output.videoTime) in 4_000_000L..target)
            assertEquals(6_083_333L, map.durationUs)
        }
        extractor.release()
    }

    @Test
    fun `missing truncated or inconsistent fragment timing leaves duration unknown`() {
        val file = temporary.newFile()
        val bytes = requireNotNull(javaClass.getResourceAsStream("/prepared.mp4")).use {
            it.readBytes()
        }
        val boxes = bytes.toString(Charsets.ISO_8859_1)
        val offset = boxes.lastIndexOf("moof").toLong() - 4
        file.writeBytes(bytes)
        assertEquals(6_083_333L, FragmentDuration.readUs(file, offset))
        assertNull(FragmentDuration.readUs(file, boxes.indexOf("moof").toLong() - 4))
        assertNull(FragmentDuration.readUs(file, Long.MAX_VALUE))
        file.writeBytes(bytes.copyOf(bytes.size - 1))
        assertNull(FragmentDuration.readUs(file, offset))
        fun corrupt(index: Int, value: Int) {
            val data = bytes.copyOf()
            ByteBuffer.wrap(data).putInt(index, value)
            file.writeBytes(data)
            assertNull(FragmentDuration.readUs(file, offset))
        }
        corrupt(boxes.indexOf("mdhd") + 16, 0)
        corrupt(boxes.lastIndexOf("moof") - 4, Int.MAX_VALUE)
        corrupt(boxes.lastIndexOf("trun") + 8, Int.MAX_VALUE)
        corrupt(boxes.lastIndexOf("tfdt") + 4, -1)
        corrupt(boxes.lastIndexOf("tfhd") + 8, 999)
    }

    private class RecordingOutput : ExtractorOutput {
        var map: SeekMap? = null
        var videoTime: Long? = null

        override fun endTracks() = Unit

        override fun seekMap(seekMap: SeekMap) {
            map = seekMap
        }

        override fun track(id: Int, type: Int): TrackOutput =
            object : ForwardingTrackOutput(DiscardingTrackOutput()) {
                override fun sampleMetadata(
                    timeUs: Long,
                    flags: Int,
                    size: Int,
                    offset: Int,
                    cryptoData: TrackOutput.CryptoData?
                ) {
                    if (type == C.TRACK_TYPE_VIDEO) videoTime = timeUs
                }
            }
    }
}
