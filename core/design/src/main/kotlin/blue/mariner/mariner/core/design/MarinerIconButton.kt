package blue.mariner.mariner.core.design

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource

/** Original vector icons shipped by the shared design layer. */
enum class MarinerIcon(val resourceId: Int) {
    Home(R.drawable.ic_nav_home),
    Search(R.drawable.ic_home_search),
    Library(R.drawable.ic_nav_library),
    Movies(R.drawable.ic_library_movies),
    Television(R.drawable.ic_library_television),
    Music(R.drawable.ic_library_music),
    Downloads(R.drawable.ic_nav_downloads),
    Account(R.drawable.ic_home_account),
    Favorites(R.drawable.ic_library_favorites),
    Collections(R.drawable.ic_library_collections),
    SmartPlaylists(R.drawable.ic_library_smart_playlists),
    Genres(R.drawable.ic_library_genres),
    People(R.drawable.ic_library_people),
    Parties(R.drawable.ic_library_parties),
    More(R.drawable.ic_home_more),
    Close(R.drawable.ic_home_close),
    Server(R.drawable.ic_login_server),
    Lock(R.drawable.ic_login_lock),
    Warning(R.drawable.ic_login_warning),
    Notice(R.drawable.ic_login_notice),
    Play(R.drawable.ic_playback_play),
    Pause(R.drawable.ic_playback_pause),
    Settings(R.drawable.ic_playback_settings),
    Previous(R.drawable.ic_playback_previous),
    Next(R.drawable.ic_playback_next),
    Subtitles(R.drawable.ic_playback_subtitles),
    FavoriteFilled(R.drawable.ic_detail_favorite_filled),
    Together(R.drawable.ic_library_people),
    Check(R.drawable.ic_status_check),
    Clock(R.drawable.ic_status_clock),
    Retry(R.drawable.ic_status_retry),
    Delete(R.drawable.ic_status_delete),
    Filter(R.drawable.ic_browse_filter),
    Sort(R.drawable.ic_browse_sort),
    Grid(R.drawable.ic_browse_grid),
    List(R.drawable.ic_browse_list),
    Refresh(R.drawable.ic_browse_refresh)
}

/** Decorative or labelled icon glyph from the shared vector icon set. */
@Composable
fun MarinerIconGlyph(
    icon: MarinerIcon,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    tint: Color = MarinerPalette.OnSurface
) {
    Icon(
        painter = painterResource(icon.resourceId),
        contentDescription = contentDescription,
        modifier = modifier,
        tint = tint
    )
}

/**
 * Borderless accessible icon action for shared chrome. The touch target is
 * always at least [MarinerSpacing.minTouchTarget] and the icon carries a
 * localized description supplied by the caller.
 */
@Composable
fun MarinerIconButton(
    icon: MarinerIcon,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = MarinerPalette.OnSurface,
    disabledTint: Color = MarinerPalette.TextMuted
) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(MarinerSpacing.minTouchTarget),
        enabled = enabled,
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = tint,
            disabledContentColor = disabledTint
        )
    ) {
        Icon(
            painter = painterResource(icon.resourceId),
            contentDescription = contentDescription,
            modifier = Modifier.size(MarinerSpacing.xxl)
        )
    }
}
