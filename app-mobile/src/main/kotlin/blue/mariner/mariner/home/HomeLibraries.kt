package blue.mariner.mariner.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerRemoteImage
import blue.mariner.mariner.core.design.MarinerSpacing

/** Horizontal library shelf with cover artwork and bounded labels. */
@Composable
internal fun HomeLibrariesRail(
    libraries: List<HomeLibraryUi>,
    coverWidth: Dp,
    onOpenLibrary: (HomeLibraryUi) -> Unit
) {
    val libraryKeys = homeItemKeys("library", libraries.map { it.id })
    Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)) {
        SectionTitle(text = stringResource(R.string.home_libraries))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)) {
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
    val shape = RoundedCornerShape(MarinerRadius.large)
    Column(
        modifier = Modifier
            .width(width)
            .testTag("home-library-cover")
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {}
            .background(MarinerPalette.SurfaceContainer)
            .heightIn(min = MarinerSpacing.minTouchTarget)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(MarinerPalette.MaritimeInner),
            contentAlignment = Alignment.Center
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
            modifier = Modifier.padding(
                horizontal = MarinerSpacing.md,
                vertical = MarinerSpacing.sm
            ),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
        ) {
            Text(
                text = library.name,
                style = MaterialTheme.typography.titleMedium,
                color = MarinerPalette.OnSurface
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
