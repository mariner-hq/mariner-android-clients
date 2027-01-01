package blue.mariner.mariner.tv.components

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import org.junit.Assert.assertEquals
import org.junit.Test

class TvWideArtworkTest {
    @Test
    fun `wide cards fit tall posters and crop landscape stills`() {
        val card = Size(320f, 180f)
        val poster = Size(400f, 600f)
        val still = Size(800f, 600f)
        assertEquals(
            ContentScale.Fit.computeScaleFactor(poster, card),
            TvWideArtwork.computeScaleFactor(poster, card)
        )
        assertEquals(
            ContentScale.Crop.computeScaleFactor(still, card),
            TvWideArtwork.computeScaleFactor(still, card)
        )
    }
}
