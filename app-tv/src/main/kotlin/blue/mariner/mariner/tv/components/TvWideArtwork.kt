package blue.mariner.mariner.tv.components

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.ScaleFactor

/** Some poster URLs serve landscape stills. Decide from the decoded image, without a second fetch. */
internal object TvWideArtwork : ContentScale {
    override fun computeScaleFactor(srcSize: Size, dstSize: Size): ScaleFactor {
        val scale = if (srcSize.height > srcSize.width) ContentScale.Fit else ContentScale.Crop
        return scale.computeScaleFactor(srcSize, dstSize)
    }
}
