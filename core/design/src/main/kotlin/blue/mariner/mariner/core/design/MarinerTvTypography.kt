package blue.mariner.mariner.core.design

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** One responsive 10-foot TV type tier. */
data class MarinerTvTypeTier(
    val heroTitle: TextStyle,
    val heroMetadata: TextStyle,
    val heroEyebrow: TextStyle,
    val heroProgress: TextStyle,
    val shelfTitle: TextStyle,
    val cardTitle: TextStyle,
    val sectionTitle: TextStyle,
    val rowTitle: TextStyle,
    val rowBody: TextStyle,
    val actionLabel: TextStyle,
    val chromeLabel: TextStyle
)

/**
 * 10-foot TV semantic type tier. TV screens read these tokens instead of raw
 * sizes: [Compact] applies on short viewports, [LargeText] keeps 150% system
 * text readable without pushing the first shelf below the safe frame, and
 * [Standard] gives full-size rooms the larger cinematic scale.
 */
object MarinerTvTypography {
    val Compact = MarinerTvTypeTier(
        heroTitle = TextStyle(
            fontSize = 32.sp,
            lineHeight = 40.sp,
            fontWeight = FontWeight.Bold
        ),
        heroMetadata = TextStyle(
            fontSize = 16.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.Medium
        ),
        heroEyebrow = TextStyle(
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.8.sp
        ),
        heroProgress = TextStyle(
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Medium
        ),
        shelfTitle = TextStyle(
            fontSize = 20.sp,
            lineHeight = 28.sp,
            fontWeight = FontWeight.SemiBold
        ),
        cardTitle = TextStyle(
            fontSize = 16.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold
        ),
        sectionTitle = TextStyle(
            fontSize = 22.sp,
            lineHeight = 30.sp,
            fontWeight = FontWeight.Bold
        ),
        rowTitle = TextStyle(
            fontSize = 20.sp,
            lineHeight = 28.sp,
            fontWeight = FontWeight.Bold
        ),
        rowBody = TextStyle(
            fontSize = 16.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.Normal
        ),
        actionLabel = TextStyle(
            fontSize = 16.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.SemiBold
        ),
        chromeLabel = TextStyle(
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Medium
        )
    )

    val LargeText = MarinerTvTypeTier(
        heroTitle = TextStyle(
            fontSize = 28.sp,
            lineHeight = 34.sp,
            fontWeight = FontWeight.Bold
        ),
        heroMetadata = TextStyle(
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Medium
        ),
        heroEyebrow = TextStyle(
            fontSize = 11.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.8.sp
        ),
        heroProgress = TextStyle(
            fontSize = 11.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Medium
        ),
        shelfTitle = TextStyle(
            fontSize = 14.sp,
            lineHeight = 17.sp,
            fontWeight = FontWeight.SemiBold
        ),
        cardTitle = TextStyle(
            fontSize = 13.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.SemiBold
        ),
        sectionTitle = TextStyle(
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Bold
        ),
        rowTitle = TextStyle(
            fontSize = 14.sp,
            lineHeight = 19.sp,
            fontWeight = FontWeight.Bold
        ),
        rowBody = TextStyle(
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Normal
        ),
        actionLabel = TextStyle(
            fontSize = 13.sp,
            lineHeight = 17.sp,
            fontWeight = FontWeight.SemiBold
        ),
        chromeLabel = TextStyle(
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Medium
        )
    )

    val Standard = MarinerTvTypeTier(
        heroTitle = TextStyle(
            fontSize = 44.sp,
            lineHeight = 52.sp,
            fontWeight = FontWeight.Bold
        ),
        heroMetadata = TextStyle(
            fontSize = 20.sp,
            lineHeight = 28.sp,
            fontWeight = FontWeight.Medium
        ),
        heroEyebrow = TextStyle(
            fontSize = 16.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.2.sp
        ),
        heroProgress = TextStyle(
            fontSize = 16.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.Medium
        ),
        shelfTitle = TextStyle(
            fontSize = 24.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.SemiBold
        ),
        cardTitle = TextStyle(
            fontSize = 18.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.SemiBold
        ),
        sectionTitle = TextStyle(
            fontSize = 26.sp,
            lineHeight = 34.sp,
            fontWeight = FontWeight.Bold
        ),
        rowTitle = TextStyle(
            fontSize = 24.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.Bold
        ),
        rowBody = TextStyle(
            fontSize = 18.sp,
            lineHeight = 26.sp,
            fontWeight = FontWeight.Normal
        ),
        actionLabel = TextStyle(
            fontSize = 18.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.SemiBold
        ),
        chromeLabel = TextStyle(
            fontSize = 16.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.Medium
        )
    )
}
