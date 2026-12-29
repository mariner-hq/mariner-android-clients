package blue.mariner.mariner.navigation

import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIconGlyph

/**
 * Custom Mariner navigation glyph with an optically balanced, slightly heavier
 * selected weight. The selected glyph keeps the same 24dp grid and swaps only
 * stroke weight, so selection never shifts layout or reads as a filled icon.
 */
@Composable
internal fun NavigationGlyph(
    destination: PrimaryDestination,
    selected: Boolean,
    tint: Color,
    modifier: Modifier = Modifier
) {
    if (selected) {
        Icon(
            painter = painterResource(destination.selectedGlyphResource()),
            contentDescription = null,
            modifier = modifier,
            tint = tint
        )
    } else {
        MarinerIconGlyph(
            icon = destination.icon(),
            modifier = modifier,
            contentDescription = null,
            tint = tint
        )
    }
}

internal fun PrimaryDestination.selectedGlyphResource(): Int = when (this) {
    PrimaryDestination.Home -> R.drawable.ic_navigation_home_selected
    PrimaryDestination.Search -> R.drawable.ic_navigation_search_selected
    PrimaryDestination.Library -> R.drawable.ic_navigation_library_selected
    PrimaryDestination.Downloads -> R.drawable.ic_navigation_downloads_selected
    PrimaryDestination.Account -> R.drawable.ic_navigation_account_selected
}
