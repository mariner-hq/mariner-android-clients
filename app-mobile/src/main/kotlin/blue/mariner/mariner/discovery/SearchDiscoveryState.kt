package blue.mariner.mariner.discovery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.library.LibraryDestination
import blue.mariner.mariner.library.LibraryDestinationTile

@Composable
internal fun SearchDiscoveryState(
    onOpenGenres: (() -> Unit)?,
    onOpenPeople: (() -> Unit)?,
    onOpenCollections: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val largeText = SearchLayoutMetrics.usesAccessibleLayout(LocalDensity.current.fontScale)
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(vertical = if (largeText) MarinerSpacing.sm else MarinerSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        Text(
            text = stringResource(R.string.search_initialTitle),
            style = MaterialTheme.typography.titleLarge,
            color = MarinerPalette.OnSurface,
            modifier = Modifier.semantics { heading() }
        )
        if (!largeText) SearchDiscoveryHint()
        onOpenGenres?.let {
            SearchShortcut(
                MarinerIcon.Genres,
                stringResource(R.string.genres_title),
                stringResource(R.string.home_openGenres),
                it
            )
        }
        onOpenPeople?.let {
            SearchShortcut(
                MarinerIcon.People,
                stringResource(R.string.people_title),
                stringResource(R.string.home_openPeople),
                it
            )
        }
        onOpenCollections?.let {
            SearchShortcut(
                MarinerIcon.Collections,
                stringResource(R.string.collections_title),
                stringResource(R.string.home_openCollections),
                it
            )
        }
        if (largeText) SearchDiscoveryHint()
    }
}

@Composable
private fun SearchDiscoveryHint() {
    Text(
        text = stringResource(R.string.search_initialMessage),
        style = MaterialTheme.typography.bodyLarge,
        color = MarinerPalette.OnSurfaceVariant,
        modifier = Modifier.padding(bottom = MarinerSpacing.sm)
    )
}

@Composable
private fun SearchShortcut(icon: MarinerIcon, label: String, action: String, onClick: () -> Unit) {
    LibraryDestinationTile(
        destination = LibraryDestination(icon, label, action, onClick),
        modifier = Modifier.fillMaxWidth()
    )
}
