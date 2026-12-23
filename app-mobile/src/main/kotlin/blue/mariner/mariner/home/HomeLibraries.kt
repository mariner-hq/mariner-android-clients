package blue.mariner.mariner.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing

@Composable
internal fun HomeLibrariesRail(
    libraries: List<HomeLibraryUi>,
    onOpenLibrary: (HomeLibraryUi) -> Unit
) {
    val libraryKeys = homeItemKeys("library", libraries.map { it.id })
    Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)) {
        SectionTitle(text = stringResource(R.string.home_libraries))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)) {
            itemsIndexed(
                items = libraries,
                key = { index, _ -> libraryKeys[index] }
            ) { _, library ->
                LibraryChip(
                    library = library,
                    onClick = { onOpenLibrary(library) }
                )
            }
        }
    }
}

@Composable
private fun LibraryChip(library: HomeLibraryUi, onClick: () -> Unit) {
    val shape = RoundedCornerShape(MarinerRadius.medium)
    Surface(
        modifier = Modifier
            .widthIn(max = MarinerSpacing.minTouchTarget * 5f)
            .heightIn(min = MarinerSpacing.minTouchTarget)
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {},
        shape = shape,
        color = MarinerPalette.SurfaceContainer
    ) {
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
