package blue.mariner.mariner.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSpacing

/** Horizontal library shelf with cover artwork and captions on the canvas. */
@Composable
internal fun HomeLibrariesRail(
    libraries: List<HomeLibraryUi>,
    coverWidth: Dp,
    horizontalPadding: Dp,
    onOpenLibrary: (HomeLibraryUi) -> Unit
) {
    val libraryKeys = homeItemKeys("library", libraries.map { it.id })
    Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)) {
        Box(Modifier.padding(horizontal = horizontalPadding)) {
            SectionTitle(text = stringResource(R.string.home_libraries))
        }
        LazyRow(
            modifier = Modifier.fillMaxWidth().testTag("home-library-rail"),
            contentPadding = PaddingValues(horizontal = horizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
        ) {
            itemsIndexed(
                items = libraries,
                key = { index, _ -> libraryKeys[index] }
            ) { _, library ->
                LibraryCover(
                    library = library,
                    width = coverWidth,
                    onClick = { onOpenLibrary(library) }
                )
            }
        }
    }
}

@Composable
private fun LibraryCover(library: HomeLibraryUi, width: Dp, onClick: () -> Unit) {
    val shape = RoundedCornerShape(MarinerRadius.medium)
    Column(
        modifier = Modifier
            .width(width)
            .testTag("home-library-cover")
            .heightIn(min = MarinerSpacing.minTouchTarget)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(shape)
                .background(MarinerPalette.MaritimeInner)
        ) {
            MarinerRemoteImage(
                path = library.coverPath,
                contentDescription = null,
                rendition = if (library.coverPath != null) {
                    MarinerImageRendition.Backdrop
                } else {
                    MarinerImageRendition.Card
                },
                modifier = Modifier.fillMaxSize()
            )
        }
        Column(
            modifier = Modifier.padding(top = MarinerSpacing.xs / 2f),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs / 2f)
        ) {
            Text(
                text = library.name,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MarinerPalette.TextFoam
            )
            Text(
                text = library.typeLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MarinerPalette.OnSurfaceVariant
            )
            Text(
                text = library.itemCountLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MarinerPalette.TextMuted
            )
        }
    }
}
