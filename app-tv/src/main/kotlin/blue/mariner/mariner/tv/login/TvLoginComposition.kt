package blue.mariner.mariner.tv.login

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Dp

/**
 * Single measured composition for split and stacked TV sign-in layouts. Brand
 * and form keep stable composition slots, so opening the keyboard or changing
 * insets moves them without recreating focused fields or losing input identity.
 */
@Composable
internal fun TvLoginComposition(
    layout: TvLoginLayout,
    viewportHeight: Dp,
    form: @Composable () -> Unit
) {
    Layout(
        modifier = Modifier.fillMaxWidth(),
        content = {
            if (!layout.imeVisible) {
                TvLoginBrand(layout, Modifier.width(layout.brandColumnWidth))
            }
            form()
        }
    ) { measurables, constraints ->
        val brandPlaceable = if (!layout.imeVisible) {
            measurables.first().measure(constraints.copy(minWidth = 0, minHeight = 0))
        } else {
            null
        }
        val formPlaceable = measurables.last().measure(
            constraints.copy(minWidth = 0, minHeight = 0)
        )
        val width = constraints.maxWidth
        val horizontalPadding = layout.horizontalMargin.roundToPx()
        val verticalPadding = layout.verticalMargin.roundToPx()
        if (layout.isSplit) {
            val sectionSpacing = layout.sectionSpacing.roundToPx()
            val contentHeight = maxOf(
                brandPlaceable?.height ?: 0,
                formPlaceable.height
            )
            val height = maxOf(
                viewportHeight.roundToPx(),
                contentHeight + verticalPadding * 2
            )
            layout(width, height) {
                val innerWidth = (width - horizontalPadding * 2).coerceAtLeast(0)
                val totalWidth = (brandPlaceable?.width ?: 0) +
                    (if (brandPlaceable != null) sectionSpacing else 0) +
                    formPlaceable.width
                var x = horizontalPadding +
                    ((innerWidth - totalWidth) / 2).coerceAtLeast(0)
                val y = ((height - contentHeight) / 2).coerceAtLeast(verticalPadding)
                brandPlaceable?.let { placeable ->
                    placeable.placeRelative(x, y)
                    x += placeable.width + sectionSpacing
                }
                formPlaceable.placeRelative(x, y)
            }
        } else {
            val sectionSpacing = if (brandPlaceable != null) {
                layout.sectionSpacing.roundToPx()
            } else {
                0
            }
            val contentHeight = (brandPlaceable?.height ?: 0) +
                sectionSpacing +
                formPlaceable.height
            val height = maxOf(
                viewportHeight.roundToPx(),
                contentHeight + verticalPadding * 2
            )
            layout(width, height) {
                val innerHeight = (height - verticalPadding * 2).coerceAtLeast(0)
                var y = verticalPadding + if (!layout.imeVisible) {
                    ((innerHeight - contentHeight) / 2).coerceAtLeast(0)
                } else {
                    0
                }
                brandPlaceable?.let { placeable ->
                    placeable.placeRelative(
                        ((width - placeable.width) / 2).coerceAtLeast(0),
                        y
                    )
                    y += placeable.height + sectionSpacing
                }
                formPlaceable.placeRelative(
                    ((width - formPlaceable.width) / 2).coerceAtLeast(0),
                    y
                )
            }
        }
    }
}
