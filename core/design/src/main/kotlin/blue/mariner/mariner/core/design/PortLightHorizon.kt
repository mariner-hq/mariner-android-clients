package blue.mariner.mariner.core.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Geometry shared by the horizon drawing and the Port Light mark overlay.
 * The beacon is anchored to the real mark's window at (31, 42) in its 100-unit
 * view box, so the drawn beam always leaves from the lighthouse lantern.
 */
internal object PortLightHorizonGeometry {
    const val WINDOW_X_FRACTION = 0.31f
    const val WINDOW_Y_FRACTION = 0.42f
    const val MARK_OFFSET_Y_FRACTION = 0.08f
    const val FRAME_HEIGHT_FACTOR = 2.65f
    const val HORIZON_CENTER_Y_FRACTION = 0.53f

    fun beaconOffset(size: Size, markSizePx: Float): Offset {
        val markCenter = Offset(
            x = size.width / 2f,
            y = size.height / 2f + markSizePx * MARK_OFFSET_Y_FRACTION
        )
        val markTopLeft = Offset(
            x = markCenter.x - markSizePx / 2f,
            y = markCenter.y - markSizePx / 2f
        )
        return Offset(
            x = markTopLeft.x + markSizePx * WINDOW_X_FRACTION,
            y = markTopLeft.y + markSizePx * WINDOW_Y_FRACTION
        )
    }
}

private data class HorizonPalette(
    val skyOuter: Color,
    val skyInner: Color,
    val sea: Color,
    val background: Color,
    val lightGlow: Color,
    val star: Color,
    val beam: Color,
    val solid: Boolean
)

/**
 * A layered night sea drawn in the active theme around the real Port Light
 * mark. The artwork is decorative by default, fills the width offered to it
 * and scales its depth with [markSize]; a caller may bound its height (the
 * composition stays aligned) and pass [contentDescription] when the host
 * needs the horizon exposed to accessibility services.
 */
@Composable
fun PortLightHorizon(
    modifier: Modifier = Modifier,
    markSize: Dp = 88.dp,
    reduceTransparency: Boolean = false,
    contentDescription: String? = null
) {
    val snapshot = LocalMarinerThemeSnapshot.current
    val palette = HorizonPalette(
        skyOuter = MarinerPalette.MaritimeOuter,
        skyInner = MarinerPalette.MaritimeInner,
        sea = MarinerPalette.Accent,
        background = MarinerPalette.Background,
        lightGlow = MarinerPalette.PortLightGlow,
        star = if (snapshot.isLight) MarinerPalette.OnSurfaceVariant else MarinerPalette.OnMedia,
        beam = if (snapshot.isLight) MarinerPalette.Accent else MarinerPalette.OnMedia,
        solid = reduceTransparency
    )
    val description = contentDescription
    val accessibilityModifier = if (description == null) {
        Modifier.clearAndSetSemantics {}
    } else {
        Modifier.semantics {
            this.contentDescription = description
            role = Role.Image
        }
    }
    Box(
        modifier = modifier
            .then(
                Modifier
                    .fillMaxWidth()
                    .height(markSize * PortLightHorizonGeometry.FRAME_HEIGHT_FACTOR)
            )
            .then(accessibilityModifier)
    ) {
        Canvas(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        ) {
            drawPortLightHorizon(
                markSizePx = markSize.toPx(),
                palette = palette
            )
        }
        PortLightMark(
            modifier = Modifier
                .align(Alignment.Center)
                .size(markSize)
                .offset(y = markSize * PortLightHorizonGeometry.MARK_OFFSET_Y_FRACTION),
            contentDescription = null
        )
    }
}

private fun DrawScope.drawPortLightHorizon(markSizePx: Float, palette: HorizonPalette) {
    if (size.width <= 0f || size.height <= 0f || markSizePx <= 0f) return
    val width = size.width
    val height = size.height
    val beamLeft = PortLightHorizonGeometry.beaconOffset(size, markSizePx)
    val horizonY = height * PortLightHorizonGeometry.HORIZON_CENTER_Y_FRACTION
    val waveUnit = minOf(
        markSizePx,
        maxOf(
            markSizePx * 0.4f,
            (height - horizonY) / 1.245f
        )
    )
    val hairline = maxOf(0.75.dp.toPx(), markSizePx * 0.006f)

    // Atmospheric sky wash that deepens away from the viewer.
    drawRect(
        brush = Brush.verticalGradient(
            colorStops = arrayOf(
                0f to palette.skyOuter.copy(alpha = 0.72f),
                0.45f to palette.skyInner.copy(alpha = 0.34f),
                0.78f to Color.Transparent
            ),
            startY = 0f,
            endY = height
        )
    )

    // Wide asymmetry: the lantern throws a soft halo toward the right horizon.
    drawRect(
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0f to palette.sea.copy(alpha = 0.16f),
                0.46f to palette.sea.copy(alpha = 0.06f),
                1f to Color.Transparent
            ),
            center = Offset(
                x = beamLeft.x + width * 0.14f,
                y = beamLeft.y + height * 0.02f
            ),
            radius = markSizePx * 3.6f
        )
    )

    // Main beacon glow, anchored to the lantern window.
    drawRect(
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0f to palette.sea.copy(alpha = 0.54f),
                0.42f to palette.sea.copy(alpha = 0.16f),
                1f to palette.skyInner.copy(alpha = 0f)
            ),
            center = beamLeft,
            radius = markSizePx * 2.8f
        )
    )

    if (!palette.solid) {
        drawStarField(
            palette = palette,
            markSizePx = markSizePx,
            horizonY = horizonY
        )
        drawBeaconBeam(
            palette = palette,
            markSizePx = markSizePx,
            beamLeft = beamLeft
        )
    }

    // Warm halo right around the mark so it sits in the scene, not on top.
    drawCircle(
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0f to palette.lightGlow.copy(alpha = 0.22f),
                0.55f to palette.sea.copy(alpha = 0.09f),
                1f to Color.Transparent
            ),
            center = Offset(
                x = width / 2f,
                y = height / 2f + markSizePx * PortLightHorizonGeometry.MARK_OFFSET_Y_FRACTION
            ),
            radius = markSizePx * 0.82f
        ),
        radius = markSizePx * 0.82f,
        center = Offset(
            x = width / 2f,
            y = height / 2f + markSizePx * PortLightHorizonGeometry.MARK_OFFSET_Y_FRACTION
        )
    )

    // Distant horizon haze.
    drawRect(
        brush = Brush.verticalGradient(
            colorStops = arrayOf(
                0f to Color.Transparent,
                0.5f to palette.sea.copy(alpha = 0.13f),
                1f to Color.Transparent
            ),
            startY = horizonY - waveUnit * 0.28f,
            endY = horizonY + waveUnit * 0.28f
        ),
        topLeft = Offset(0f, horizonY - waveUnit * 0.28f),
        size = Size(width, waveUnit * 0.56f)
    )

    drawSeaWaves(
        palette = palette,
        waveUnit = waveUnit,
        horizonY = horizonY,
        hairline = hairline
    )
    drawWaterGlints(
        palette = palette,
        waveUnit = waveUnit,
        beamLeft = beamLeft,
        horizonY = horizonY,
        hairline = hairline
    )

    // Fade the scene into the host surface instead of ending on a hard edge.
    drawRect(
        brush = Brush.verticalGradient(
            colorStops = arrayOf(
                0f to Color.Transparent,
                0.22f to Color.White,
                0.78f to Color.White,
                1f to Color.Transparent
            ),
            startY = 0f,
            endY = height
        ),
        blendMode = BlendMode.DstIn
    )
}

private fun DrawScope.drawStarField(palette: HorizonPalette, markSizePx: Float, horizonY: Float) {
    for (index in 1..86) {
        val x = ((index * 83) % 157) / 157f * size.width
        val y = ((index * index * 13) % 179) / 179f * size.height * 0.66f
        if (y >= horizonY * 0.96f) continue
        val bright = index % 7 == 0
        val diameter = markSizePx * if (bright) 0.015f else 0.0085f
        val shimmer = 0.45f + ((index * 29) % 100) / 100f * 0.55f
        val alpha = (if (bright) 0.46f else 0.34f) * shimmer
        drawCircle(
            color = palette.star.copy(alpha = alpha),
            radius = diameter / 2f,
            center = Offset(x, y)
        )
    }
}

private fun DrawScope.drawBeaconBeam(palette: HorizonPalette, markSizePx: Float, beamLeft: Offset) {
    val width = size.width
    val outerBeam = Path().apply {
        moveTo(beamLeft.x, beamLeft.y)
        lineTo(width, beamLeft.y - width * 0.17f)
        lineTo(width, beamLeft.y + width * 0.08f)
        close()
    }
    drawPath(
        path = outerBeam,
        brush = Brush.linearGradient(
            colorStops = arrayOf(
                0f to palette.beam.copy(alpha = 0.25f),
                0.42f to palette.sea.copy(alpha = 0.09f),
                1f to palette.sea.copy(alpha = 0f)
            ),
            start = beamLeft,
            end = Offset(width, beamLeft.y)
        )
    )
    val innerBeam = Path().apply {
        moveTo(beamLeft.x, beamLeft.y)
        lineTo(width * 0.78f, beamLeft.y - width * 0.075f)
        lineTo(width * 0.78f, beamLeft.y + width * 0.034f)
        close()
    }
    drawPath(
        path = innerBeam,
        brush = Brush.linearGradient(
            colorStops = arrayOf(
                0f to palette.lightGlow.copy(alpha = 0.18f),
                1f to palette.sea.copy(alpha = 0f)
            ),
            start = beamLeft,
            end = Offset(width * 0.78f, beamLeft.y)
        )
    )
    drawCircle(
        color = palette.lightGlow.copy(alpha = 0.28f),
        radius = markSizePx * 0.15f,
        center = beamLeft
    )
}

private fun DrawScope.drawSeaWaves(
    palette: HorizonPalette,
    waveUnit: Float,
    horizonY: Float,
    hairline: Float
) {
    val width = size.width
    val height = size.height
    val amplitudes = floatArrayOf(0.50f, -0.44f, 0.48f, -0.42f, 0.32f)
    amplitudes.forEachIndexed { layer, rawAmplitude ->
        val y = horizonY + waveUnit * (0.32f + layer * 0.12f)
        val amplitude = waveUnit * rawAmplitude
        val start = Offset(0f, y - amplitude * 0.65f)
        val control1 = Offset(width * 0.33f, y + amplitude * 1.55f)
        val control2 = Offset(width * 0.68f, y - amplitude * 1.3f)
        val end = Offset(width, y + amplitude * 0.4f)
        val fill = Path().apply {
            moveTo(start.x, start.y)
            cubicTo(
                control1.x,
                control1.y,
                control2.x,
                control2.y,
                end.x,
                end.y
            )
            lineTo(width, height)
            lineTo(0f, height)
            close()
        }
        drawPath(
            path = fill,
            brush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0f to palette.sea.copy(alpha = 0.22f - layer * 0.015f),
                    0.55f to palette.skyInner.copy(alpha = 0.78f),
                    1f to palette.background.copy(alpha = 0.98f)
                ),
                startY = y - waveUnit * 0.25f,
                endY = height
            )
        )
        val crest = Path().apply {
            moveTo(start.x, start.y)
            cubicTo(
                control1.x,
                control1.y,
                control2.x,
                control2.y,
                end.x,
                end.y
            )
        }
        drawPath(
            path = crest,
            color = palette.sea.copy(alpha = 0.34f - layer * 0.03f),
            style = Stroke(width = hairline, cap = StrokeCap.Round)
        )
    }
}

private fun DrawScope.drawWaterGlints(
    palette: HorizonPalette,
    waveUnit: Float,
    beamLeft: Offset,
    horizonY: Float,
    hairline: Float
) {
    val glints = floatArrayOf(0.18f, 0.34f, 0.52f, 0.72f, 0.94f)
    glints.forEachIndexed { index, progress ->
        val y = horizonY + waveUnit * (0.12f + progress * 1.1f)
        val halfWidth = waveUnit * (0.20f - index * 0.028f)
        val drift = waveUnit * (0.08f + index * 0.035f)
        val alpha = (0.20f - index * 0.028f).coerceAtLeast(0.045f)
        drawLine(
            color = palette.lightGlow.copy(alpha = alpha),
            start = Offset(beamLeft.x + drift - halfWidth, y),
            end = Offset(beamLeft.x + drift + halfWidth, y),
            strokeWidth = maxOf(hairline, waveUnit * 0.009f),
            cap = StrokeCap.Round
        )
    }
}
