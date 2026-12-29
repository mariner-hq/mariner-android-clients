package blue.mariner.mariner.tv.playback

import android.content.Context
import blue.mariner.mariner.core.playback.Media3PlayerEngine

/** TV uses the shared streaming player and status-only HTTP failure mapping. */
class Media3TvPlaybackEngine(context: Context) :
    Media3PlayerEngine(context),
    TvPlaybackEngine {
    override fun seekableEndMs(): Long? = seekableWindowEndMs()
}
