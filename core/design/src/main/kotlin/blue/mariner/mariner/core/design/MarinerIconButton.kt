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
    Close(R.drawable.ic_home_close)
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
    tint: Color = MarinerPalette.OnSurface
) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(MarinerSpacing.minTouchTarget),
        enabled = enabled,
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = tint,
            disabledContentColor = MarinerPalette.TextMuted
        )
    ) {
        Icon(
            painter = painterResource(icon.resourceId),
            contentDescription = contentDescription,
            modifier = Modifier.size(MarinerSpacing.xxl)
        )
    }
}
