package blue.mariner.mariner.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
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
import blue.mariner.mariner.core.design.playbackMediaColors

/** Horizontal library shelf with titles anchored to the foot of the artwork. */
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
    val fadeHeight = with(LocalDensity.current) { MarinerSpacing.xxl.toPx() }
    val media = playbackMediaColors()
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
                .heightIn(min = width * 9f / 16f)
                .clip(shape)
                .background(MarinerPalette.MaritimeInner),
            contentAlignment = Alignment.BottomStart
        ) {
            MarinerRemoteImage(
                path = library.coverPath,
                contentDescription = null,
                rendition = if (library.coverPath != null) {
                    MarinerImageRendition.Backdrop
                } else {
                    MarinerImageRendition.Card
                },
                modifier = Modifier.matchParentSize()
            )
            Text(
                text = library.name,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = media.content,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            1f to media.scrim.copy(alpha = 0.82f),
                            endY = fadeHeight
                        )
                    )
                    .padding(horizontal = MarinerSpacing.md)
                    .padding(top = MarinerSpacing.xxl, bottom = MarinerSpacing.sm)
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)) {
            if (!library.name.trim().equals(library.typeLabel, ignoreCase = true)) {
                Text(
                    text = library.typeLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
            Text(
                text = library.itemCountLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
    }
}
