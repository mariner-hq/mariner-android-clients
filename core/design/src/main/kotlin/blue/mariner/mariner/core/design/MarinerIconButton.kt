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
    Search(R.drawable.ic_home_search),
    Account(R.drawable.ic_home_account),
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
    Next(R.drawable.ic_playback_next)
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
