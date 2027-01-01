package blue.mariner.mariner.tv

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import java.io.ByteArrayOutputStream
import java.util.Random
import kotlin.math.sin
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** Original deterministic TV Home artwork for populated widescreen previews. */
internal object TvHomePreviewArt {
    private data class Scene(
        val key: String,
        val skyTop: Int,
        val skyMid: Int,
        val horizon: Int,
        val glow: Int,
        val sun: Int,
        val ridgeFar: Int,
        val ridgeNear: Int,
        val water: Int,
        val foreground: Int,
        val night: Boolean = false
    )

    private val scenes = listOf(
        Scene(
            key = "harbor",
            skyTop = Color.rgb(8, 25, 43),
            skyMid = Color.rgb(32, 84, 108),
            horizon = Color.rgb(244, 150, 86),
            glow = Color.rgb(255, 205, 140),
            sun = Color.rgb(255, 243, 214),
            ridgeFar = Color.rgb(37, 64, 82),
            ridgeNear = Color.rgb(15, 31, 45),
            water = Color.rgb(12, 45, 66),
            foreground = Color.rgb(5, 13, 20)
        ),
        Scene(
            key = "city",
            skyTop = Color.rgb(7, 9, 28),
            skyMid = Color.rgb(38, 25, 72),
            horizon = Color.rgb(158, 74, 118),
            glow = Color.rgb(255, 132, 166),
            sun = Color.rgb(255, 222, 206),
            ridgeFar = Color.rgb(27, 24, 56),
            ridgeNear = Color.rgb(12, 12, 30),
            water = Color.rgb(13, 15, 38),
            foreground = Color.rgb(4, 5, 13),
            night = true
        ),
        Scene(
            key = "alpine",
            skyTop = Color.rgb(18, 45, 75),
            skyMid = Color.rgb(79, 121, 148),
            horizon = Color.rgb(228, 184, 148),
            glow = Color.rgb(255, 226, 184),
            sun = Color.rgb(255, 248, 232),
            ridgeFar = Color.rgb(76, 98, 120),
            ridgeNear = Color.rgb(28, 45, 62),
            water = Color.rgb(29, 72, 88),
            foreground = Color.rgb(12, 24, 32)
        ),
        Scene(
            key = "forest",
            skyTop = Color.rgb(14, 35, 32),
            skyMid = Color.rgb(47, 84, 64),
            horizon = Color.rgb(196, 166, 104),
            glow = Color.rgb(234, 214, 148),
            sun = Color.rgb(253, 244, 202),
            ridgeFar = Color.rgb(48, 77, 60),
            ridgeNear = Color.rgb(21, 44, 32),
            water = Color.rgb(20, 56, 48),
            foreground = Color.rgb(7, 20, 15)
        ),
        Scene(
            key = "desert",
            skyTop = Color.rgb(56, 30, 62),
            skyMid = Color.rgb(170, 84, 80),
            horizon = Color.rgb(250, 176, 104),
            glow = Color.rgb(255, 216, 148),
            sun = Color.rgb(255, 245, 214),
            ridgeFar = Color.rgb(122, 72, 78),
            ridgeNear = Color.rgb(70, 36, 48),
            water = Color.rgb(88, 50, 58),
            foreground = Color.rgb(36, 20, 28)
        ),
        Scene(
            key = "ocean",
            skyTop = Color.rgb(11, 31, 50),
            skyMid = Color.rgb(32, 70, 98),
            horizon = Color.rgb(120, 154, 168),
            glow = Color.rgb(204, 228, 232),
            sun = Color.rgb(247, 252, 252),
            ridgeFar = Color.rgb(47, 74, 94),
            ridgeNear = Color.rgb(18, 40, 56),
            water = Color.rgb(10, 43, 64),
            foreground = Color.rgb(4, 18, 28)
        ),
        Scene(
            key = "bright",
            skyTop = Color.rgb(248, 251, 255),
            skyMid = Color.rgb(228, 241, 251),
            horizon = Color.rgb(255, 247, 230),
            glow = Color.rgb(255, 255, 255),
            sun = Color.rgb(255, 255, 255),
            ridgeFar = Color.rgb(198, 218, 235),
            ridgeNear = Color.rgb(156, 186, 212),
            water = Color.rgb(184, 213, 235),
            foreground = Color.rgb(214, 230, 244)
        ),
        Scene(
            key = "aurora",
            skyTop = Color.rgb(4, 15, 32),
            skyMid = Color.rgb(15, 45, 72),
            horizon = Color.rgb(68, 124, 132),
            glow = Color.rgb(104, 240, 192),
            sun = Color.rgb(208, 255, 238),
            ridgeFar = Color.rgb(20, 42, 60),
            ridgeNear = Color.rgb(8, 21, 34),
            water = Color.rgb(6, 28, 44),
            foreground = Color.rgb(2, 10, 18),
            night = true
        )
    )

    fun png(path: String): ByteArray {
        val scene = scenes.firstOrNull { path.contains(it.key, ignoreCase = true) }
            ?: scenes[(path.hashCode() and Int.MAX_VALUE) % scenes.size]
        val width = if (path.contains("portrait")) 360 else 960
        val height = 540
        val random = Random(scene.key.hashCode().toLong() * 17L + path.length)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val w = width.toFloat()
        val h = height.toFloat()
        drawSky(canvas, w, h, scene)
        drawLight(canvas, w, h, scene)
        drawStars(canvas, w, h, scene, random)
        drawAurora(canvas, w, h, scene, random)
        drawRidges(canvas, w, h, scene, random)
        drawWater(canvas, w, h, scene, random)
        drawLandmark(canvas, w, h, scene, random)
        drawGrain(canvas, w, h, random)
        drawVignette(canvas, w, h)
        val output = ByteArrayOutputStream()
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
        return output.toByteArray()
    }

    private fun drawSky(canvas: Canvas, w: Float, h: Float, scene: Scene) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(
            0f,
            0f,
            0f,
            h * 0.66f,
            intArrayOf(scene.skyTop, scene.skyMid, scene.horizon),
            floatArrayOf(0f, 0.56f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = LinearGradient(
            0f,
            h * 0.58f,
            0f,
            h,
            intArrayOf(scene.horizon, scene.water, scene.foreground),
            floatArrayOf(0f, 0.32f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, h * 0.58f, w, h, paint)
    }

    private fun drawLight(canvas: Canvas, w: Float, h: Float, scene: Scene) {
        val cx = w * 0.7f
        val cy = h * 0.42f
        val radius = w * 0.3f
        val glow = Paint(Paint.ANTI_ALIAS_FLAG)
        glow.shader = RadialGradient(
            cx,
            cy,
            radius,
            intArrayOf(
                withAlpha(scene.glow, 160),
                withAlpha(scene.glow, 48),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.44f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, radius, glow)
        val sun = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(scene.sun, 240)
        }
        canvas.drawCircle(cx, cy, w * 0.052f, sun)
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = w * 0.01f
            color = withAlpha(scene.sun, 86)
        }
        canvas.drawCircle(cx, cy, w * 0.092f, ring)
    }

    private fun drawStars(canvas: Canvas, w: Float, h: Float, scene: Scene, random: Random) {
        val count = if (scene.night) 180 else 60
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(count) {
            val x = random.nextFloat() * w
            val y = random.nextFloat() * h * 0.48f
            val alpha = 45 + random.nextInt(if (scene.night) 160 else 75)
            paint.color = withAlpha(scene.sun, alpha)
            canvas.drawCircle(x, y, 0.6f + random.nextFloat() * 1.6f, paint)
        }
    }

    private fun drawAurora(canvas: Canvas, w: Float, h: Float, scene: Scene, random: Random) {
        if (scene.key != "aurora") return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = w * 0.055f
            strokeCap = Paint.Cap.ROUND
        }
        repeat(5) { index ->
            val path = Path()
            val baseY = h * (0.13f + index * 0.052f)
            path.moveTo(-w * 0.1f, baseY)
            var x = -w * 0.1f
            while (x < w * 1.1f) {
                val next = x + w * 0.15f
                val y = baseY + sin((x / w + index) * 6.8f) * h * 0.06f
                path.quadTo(
                    x + w * 0.075f,
                    y + h * 0.025f,
                    next,
                    baseY + random.nextFloat() * h * 0.02f
                )
                x = next
            }
            paint.shader = LinearGradient(
                0f,
                0f,
                w,
                0f,
                intArrayOf(Color.TRANSPARENT, withAlpha(scene.glow, 108), Color.TRANSPARENT),
                floatArrayOf(0f, 0.54f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawPath(path, paint)
        }
    }

    private fun drawRidges(canvas: Canvas, w: Float, h: Float, scene: Scene, random: Random) {
        val horizon = h * 0.59f
        drawRidge(canvas, w, horizon, h * 0.13f, h * 0.02f, withAlpha(scene.ridgeFar, 215), random)
        drawRidge(canvas, w, horizon, h * 0.09f, h * 0.05f, withAlpha(scene.ridgeNear, 244), random)
        val haze = Paint(Paint.ANTI_ALIAS_FLAG)
        haze.shader = LinearGradient(
            0f,
            horizon - h * 0.09f,
            0f,
            horizon + h * 0.03f,
            intArrayOf(Color.TRANSPARENT, withAlpha(scene.horizon, 78), Color.TRANSPARENT),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, horizon - h * 0.09f, w, horizon + h * 0.03f, haze)
    }

    private fun drawRidge(
        canvas: Canvas,
        w: Float,
        horizon: Float,
        amplitude: Float,
        baseOffset: Float,
        color: Int,
        random: Random
    ) {
        val path = Path()
        val baseline = horizon + baseOffset
        path.moveTo(0f, baseline)
        var x = 0f
        while (x < w) {
            val step = w * (0.065f + random.nextFloat() * 0.075f)
            val peak = baseline - amplitude * (0.35f + random.nextFloat() * 0.65f)
            path.lineTo(x + step * 0.5f, peak)
            x += step
            path.lineTo(x, baseline - amplitude * random.nextFloat() * 0.3f)
        }
        path.lineTo(w, baseline)
        path.lineTo(w, horizon + amplitude)
        path.lineTo(0f, horizon + amplitude)
        path.close()
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
    }

    private fun drawWater(canvas: Canvas, w: Float, h: Float, scene: Scene, random: Random) {
        val horizon = h * 0.59f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
        repeat(40) { index ->
            val t = index / 40f
            val y = horizon + t * (h - horizon) * 0.7f
            val span = w * (0.025f + t * 0.14f)
            val x = random.nextFloat() * w
            paint.strokeWidth = 1.1f + t * 3.4f
            paint.color = withAlpha(scene.sun, (28 + (1f - t) * 76).toInt())
            canvas.drawLine(x, y, (x + span).coerceAtMost(w), y, paint)
        }
        if (scene.key == "desert" || scene.key == "alpine") {
            repeat(4) { index ->
                val y = horizon + index * h * 0.06f
                val mist = Paint(Paint.ANTI_ALIAS_FLAG)
                mist.shader = LinearGradient(
                    0f,
                    y - h * 0.022f,
                    0f,
                    y + h * 0.022f,
                    intArrayOf(Color.TRANSPARENT, withAlpha(scene.glow, 46), Color.TRANSPARENT),
                    null,
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, y - h * 0.022f, w, y + h * 0.022f, mist)
            }
        }
    }

    private fun drawLandmark(canvas: Canvas, w: Float, h: Float, scene: Scene, random: Random) {
        val horizon = h * 0.59f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = scene.foreground }
        when (scene.key) {
            "harbor", "ocean", "aurora" -> drawHarbor(canvas, w, h, horizon, scene, paint)
            "city" -> drawCity(canvas, w, h, horizon, scene, random)
            "forest", "alpine" -> drawForest(canvas, w, h, horizon, scene, paint)
            "desert" -> drawDunes(canvas, w, h, horizon, scene, paint)
        }
    }

    private fun drawHarbor(
        canvas: Canvas,
        w: Float,
        h: Float,
        horizon: Float,
        scene: Scene,
        paint: Paint
    ) {
        val cliff = Path().apply {
            moveTo(0f, h)
            lineTo(0f, horizon + h * 0.07f)
            quadTo(w * 0.15f, horizon + h * 0.005f, w * 0.31f, horizon + h * 0.055f)
            quadTo(w * 0.43f, horizon + h * 0.1f, w * 0.48f, h)
            close()
        }
        canvas.drawPath(cliff, paint)
        val lighthouseX = w * 0.21f
        val base = horizon + h * 0.03f
        val tower = Path().apply {
            moveTo(lighthouseX - w * 0.017f, base)
            lineTo(lighthouseX - w * 0.01f, base - h * 0.19f)
            lineTo(lighthouseX + w * 0.01f, base - h * 0.19f)
            lineTo(lighthouseX + w * 0.017f, base)
            close()
        }
        canvas.drawPath(tower, paint)
        canvas.drawRect(
            RectF(
                lighthouseX - w * 0.019f,
                base - h * 0.218f,
                lighthouseX + w * 0.019f,
                base - h * 0.186f
            ),
            paint
        )
        val lantern = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(scene.sun, 242)
        }
        canvas.drawCircle(lighthouseX, base - h * 0.204f, w * 0.01f, lantern)
        val beam = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(scene.glow, 86)
            strokeWidth = w * 0.016f
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawLine(
            lighthouseX,
            base - h * 0.204f,
            lighthouseX + w * 0.3f,
            base - h * 0.255f,
            beam
        )
        if (scene.key == "ocean" || scene.key == "aurora") {
            val boat = Path().apply {
                moveTo(w * 0.6f, horizon + h * 0.05f)
                lineTo(w * 0.73f, horizon + h * 0.05f)
                lineTo(w * 0.7f, horizon + h * 0.082f)
                lineTo(w * 0.64f, horizon + h * 0.082f)
                close()
            }
            canvas.drawPath(boat, paint)
            val sail = Path().apply {
                moveTo(w * 0.67f, horizon + h * 0.05f)
                lineTo(w * 0.67f, horizon - h * 0.08f)
                lineTo(w * 0.73f, horizon + h * 0.042f)
                close()
            }
            canvas.drawPath(
                sail,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(scene.sun, 198) }
            )
        }
    }

    private fun drawCity(
        canvas: Canvas,
        w: Float,
        h: Float,
        horizon: Float,
        scene: Scene,
        random: Random
    ) {
        val building = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = scene.foreground }
        val window = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(scene.sun, 165) }
        var x = -w * 0.02f
        var index = 0
        while (x < w * 1.02f) {
            val bw = w * (0.042f + (index % 4) * 0.012f)
            val bh = h * (0.15f + random.nextFloat() * 0.22f)
            canvas.drawRect(x, horizon - bh, x + bw, h, building)
            var wy = horizon - bh + h * 0.025f
            while (wy < horizon - h * 0.01f) {
                var wx = x + bw * 0.2f
                while (wx < x + bw * 0.8f) {
                    if (random.nextFloat() > 0.36f) {
                        canvas.drawRect(wx, wy, wx + bw * 0.12f, wy + h * 0.012f, window)
                    }
                    wx += bw * 0.24f
                }
                wy += h * 0.03f
            }
            x += bw + w * 0.008f
            index += 1
        }
        canvas.drawRect(0f, horizon + h * 0.03f, w, h, building)
    }

    private fun drawForest(
        canvas: Canvas,
        w: Float,
        h: Float,
        horizon: Float,
        scene: Scene,
        paint: Paint
    ) {
        val ground = Path().apply {
            moveTo(0f, h)
            lineTo(0f, horizon + h * 0.05f)
            quadTo(w * 0.3f, horizon - h * 0.03f, w * 0.6f, horizon + h * 0.06f)
            quadTo(w * 0.82f, horizon + h * 0.1f, w, horizon + h * 0.025f)
            lineTo(w, h)
            close()
        }
        canvas.drawPath(ground, paint)
        val canopy = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(scene.ridgeNear, 240) }
        floatArrayOf(0.12f, 0.27f, 0.46f, 0.7f, 0.87f).forEachIndexed { index, fraction ->
            val x = w * fraction
            val base = horizon + h * (0.06f + (index % 3) * 0.028f)
            val height = h * (0.2f + (index % 2) * 0.085f)
            canvas.drawRect(x - w * 0.005f, base - height * 0.35f, x + w * 0.005f, base, paint)
            repeat(4) { layer ->
                val layerY = base - height * (0.35f + layer * 0.17f)
                val half = w * (0.046f - layer * 0.008f)
                val tree = Path().apply {
                    moveTo(x, layerY - height * 0.2f)
                    lineTo(x - half, layerY)
                    lineTo(x + half, layerY)
                    close()
                }
                canvas.drawPath(tree, canopy)
            }
        }
    }

    private fun drawDunes(
        canvas: Canvas,
        w: Float,
        h: Float,
        horizon: Float,
        scene: Scene,
        paint: Paint
    ) {
        val dune = Path().apply {
            moveTo(0f, h)
            lineTo(0f, horizon + h * 0.12f)
            quadTo(w * 0.22f, horizon - h * 0.02f, w * 0.45f, horizon + h * 0.12f)
            quadTo(w * 0.68f, horizon + h * 0.17f, w * 0.83f, horizon + h * 0.04f)
            quadTo(w * 0.94f, horizon + h * 0.01f, w, horizon + h * 0.07f)
            lineTo(w, h)
            close()
        }
        canvas.drawPath(dune, paint)
        val near = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(scene.foreground, 224)
        }
        val second = Path().apply {
            moveTo(0f, h)
            lineTo(0f, horizon + h * 0.24f)
            quadTo(w * 0.3f, horizon + h * 0.13f, w * 0.58f, horizon + h * 0.26f)
            quadTo(w * 0.8f, horizon + h * 0.33f, w, horizon + h * 0.21f)
            lineTo(w, h)
            close()
        }
        canvas.drawPath(second, near)
    }

    private fun drawGrain(canvas: Canvas, w: Float, h: Float, random: Random) {
        val paint = Paint()
        repeat(1100) {
            val x = random.nextFloat() * w
            val y = random.nextFloat() * h
            paint.color = if (random.nextBoolean()) {
                Color.argb(12 + random.nextInt(15), 255, 255, 255)
            } else {
                Color.argb(12 + random.nextInt(15), 0, 0, 0)
            }
            canvas.drawRect(x, y, x + 1.5f, y + 1.5f, paint)
        }
    }

    private fun drawVignette(canvas: Canvas, w: Float, h: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = RadialGradient(
            w * 0.5f,
            h * 0.48f,
            maxOf(w, h) * 0.72f,
            intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(145, 0, 0, 0)),
            floatArrayOf(0f, 0.6f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, paint)
        val bottom = Paint(Paint.ANTI_ALIAS_FLAG)
        bottom.shader = LinearGradient(
            0f,
            h * 0.7f,
            0f,
            h,
            intArrayOf(Color.TRANSPARENT, Color.argb(96, 0, 0, 0)),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, h * 0.7f, w, h, bottom)
    }

    private fun withAlpha(color: Int, alpha: Int): Int = Color.argb(
        alpha.coerceIn(0, 255),
        Color.red(color),
        Color.green(color),
        Color.blue(color)
    )
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class TvHomePreviewArtTest {
    @Test
    fun `generates deterministic original widescreen artwork`() {
        val harbor = TvHomePreviewArt.png("/preview/backdrop-harbor.png")
        val ocean = TvHomePreviewArt.png("/preview/backdrop-ocean.png")
        assertTrue(harbor.isNotEmpty())
        assertTrue(ocean.isNotEmpty())
        assertTrue(harbor.contentEquals(TvHomePreviewArt.png("/preview/backdrop-harbor.png")))
        assertTrue(!harbor.contentEquals(ocean))
    }
}
