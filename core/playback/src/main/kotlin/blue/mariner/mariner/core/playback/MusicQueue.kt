package blue.mariner.mariner.core.playback

import java.util.Collections

data class MusicTrack(val id: String, val title: String)

/** A position in one frozen listing. Two occurrences of the same item are distinct. */
class MusicQueue private constructor(val tracks: List<MusicTrack>, val index: Int) {
    val current: MusicTrack get() = tracks[index]
    val hasPrevious: Boolean get() = index > 0
    val hasNext: Boolean get() = index < tracks.lastIndex

    fun select(position: Int): MusicQueue? =
        if (position in tracks.indices && position != index) MusicQueue(tracks, position) else null

    fun previous(): MusicQueue? = select(index - 1)

    fun next(): MusicQueue? = select(index + 1)

    companion object {
        fun start(tracks: List<MusicTrack>, index: Int): MusicQueue? {
            if (index !in tracks.indices || tracks.any { it.id.isBlank() }) return null
            return MusicQueue(Collections.unmodifiableList(tracks.toList()), index)
        }
    }
}
