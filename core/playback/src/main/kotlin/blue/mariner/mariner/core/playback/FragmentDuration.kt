package blue.mariner.mariner.core.playback

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer

/**
 * FFmpeg's empty_moov output has track timescales but no movie duration. Its
 * MFRA index points to the final fragment, whose sample table gives the actual
 * presentation end (including composition offsets for reordered video).
 * Accept only the prepared layout. Never read or scan media payloads.
 */
internal object FragmentDuration {
    private const val MAX_BOX_BYTES = 1_048_576
    private const val MAX_SAMPLES = 65_536
    private const val MAX_TRACKS = 16
    private const val MAX_SECONDS = 31_536_000L

    fun readUs(file: File, offset: Long): Long? = try {
        RandomAccessFile(file, "r").use { input ->
            input.skipBox("ftyp")
            val movie = input.metadata("moov")
            require(offset >= input.filePointer && offset < input.length())
            input.seek(offset)
            val fragment = input.metadata("moof")
            input.skipBox("mdat")
            input.skipBox("mfra")
            require(input.filePointer == input.length())
            val scales = movie.children("trak").associate { track ->
                require(track.children("edts").isEmpty())
                val id = track.child("tkhd").afterTimestamps()
                val scale = track.child("mdia").child("mdhd").afterTimestamps()
                require(id > 0 && scale > 0)
                id to scale
            }
            fragment.children("traf").maxOfOrNull { it.endUs(scales) }
        }
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: BufferUnderflowException) {
        null
    }

    private fun RandomAccessFile.payloadSize(type: String): Int {
        val size = readInt()
        require(size >= 8 && readInt() == type.code())
        require(size - 8 <= length() - filePointer)
        return size - 8
    }

    private fun RandomAccessFile.skipBox(type: String) {
        val bytes = payloadSize(type)
        seek(filePointer + bytes)
    }

    private fun RandomAccessFile.metadata(type: String): ByteBuffer {
        val size = payloadSize(type)
        require(size <= MAX_BOX_BYTES)
        return ByteBuffer.wrap(ByteArray(size).also { readFully(it) })
    }

    private fun String.code(): Int = fold(0) { value, char -> (value shl 8) or char.code }

    private fun ByteBuffer.children(type: String): List<ByteBuffer> = buildList {
        val source = duplicate()
        val code = type.code()
        while (source.hasRemaining()) {
            val size = source.int
            val kind = source.int
            require(size >= 8 && size - 8 <= source.remaining())
            if (kind == code) {
                require(this.size < MAX_TRACKS)
                add(source.slice().apply { limit(size - 8) })
            }
            source.position(source.position() + (size - 8))
        }
    }

    private fun ByteBuffer.child(type: String): ByteBuffer =
        requireNotNull(children(type).singleOrNull())

    private fun ByteBuffer.afterTimestamps(): Int {
        val version = int ushr 24
        require(version <= 1)
        position(if (version == 1) 20 else 12)
        return int
    }

    private fun ByteBuffer.endUs(scales: Map<Int, Int>): Long {
        val header = child("tfhd")
        val flags = header.int
        val scale = requireNotNull(scales[header.int])
        // default-base-is-moof, optional default duration, size and flags.
        require(flags and 0x020038.inv() == 0)
        val defaultDuration = if (flags and 8 != 0) header.int else 0
        val base = child("tfdt")
        var decode = when (base.int) {
            0 -> base.int.toLong() and 0xffff_ffffL
            0x01000000 -> base.long
            else -> throw IllegalArgumentException("Unsupported decode time")
        }
        require(decode in 0..MAX_SECONDS * scale)
        val run = child("trun")
        val fields = run.int
        require(fields and 0x01000f05.inv() == 0)
        val samples = run.int
        require(samples in 1..MAX_SAMPLES)
        if (fields and 1 != 0) run.int // data offset
        if (fields and 4 != 0) run.int // first sample flags
        var end = 0L
        repeat(samples) {
            val duration = if (fields and 0x100 != 0) run.int else defaultDuration
            require(duration > 0)
            if (fields and 0x200 != 0) run.int // sample size
            if (fields and 0x400 != 0) run.int // sample flags
            val offset = if (fields and 0x800 != 0) run.int else 0
            require(offset >= 0 || fields ushr 24 == 1)
            decode += duration
            end = maxOf(end, decode + offset)
        }
        require(!run.hasRemaining() && end in 1..MAX_SECONDS * scale)
        return end / scale * 1_000_000L + end % scale * 1_000_000L / scale
    }
}
