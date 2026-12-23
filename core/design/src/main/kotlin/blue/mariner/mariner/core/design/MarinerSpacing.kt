package blue.mariner.mariner.core.design

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Shared spacing and accessibility-size tokens. */
object MarinerSpacing {
    val xs: Dp = 4.dp
    val sm: Dp = 8.dp
    val md: Dp = 12.dp
    val lg: Dp = 16.dp
    val xl: Dp = 20.dp
    val xxl: Dp = 24.dp
    val minTouchTarget: Dp = 48.dp
    val maxContentWidth: Dp = 720.dp

    /** Shared bounded metrics for adaptive auth and first-run surfaces. */
    val authFormMaxWidth: Dp = 480.dp
    val authBrandMaxWidth: Dp = 240.dp
    val authBrandMinWidth: Dp = 140.dp
    val authContentMinWidth: Dp = 300.dp
    val authHorizontalMinWidth: Dp = 540.dp
    val authMarkMaxSize: Dp = 126.dp
    val authMarkMinSize: Dp = 56.dp
}
