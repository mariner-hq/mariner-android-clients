package blue.mariner.mariner.playback

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import blue.mariner.mariner.core.playback.PlaybackTrickplayTile

/** Decodes and crops one trickplay tile from bounded sprite bytes. */
interface TrickplayImageLoader {
    fun decodeTile(spriteBytes: ByteArray, tile: PlaybackTrickplayTile): ImageBitmap?

    /** Releases any cached bitmap state when playback closes or is reconfigured. */
    fun release()
}

/** Production Android bitmap decoder; adds no third-party image dependency. */
class AndroidTrickplayImageLoader : TrickplayImageLoader {
    override fun decodeTile(spriteBytes: ByteArray, tile: PlaybackTrickplayTile): ImageBitmap? {
        if (spriteBytes.isEmpty()) return null
        if (tile.width <= 0 || tile.height <= 0 || tile.sourceX < 0 || tile.sourceY < 0) {
            return null
        }
        val decoded = try {
            BitmapFactory.decodeByteArray(spriteBytes, 0, spriteBytes.size)
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: OutOfMemoryError) {
            null
        } ?: return null
        if (tile.sourceX.toLong() + tile.width > decoded.width ||
            tile.sourceY.toLong() + tile.height > decoded.height
        ) {
            decoded.recycle()
            return null
        }
        val cropped = try {
            Bitmap.createBitmap(
                decoded,
                tile.sourceX,
                tile.sourceY,
                tile.width,
                tile.height
            )
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
        if (cropped == null) {
            decoded.recycle()
            return null
        }
        if (cropped !== decoded) decoded.recycle()
        return cropped.asImageBitmap()
    }

    override fun release() = Unit
}
