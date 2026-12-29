package blue.mariner.mariner.home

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

/** Deterministic cinematic scenes for populated Home visual previews. */
internal object SyntheticMediaArt {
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
            skyTop = Color.rgb(14, 34, 56),
            skyMid = Color.rgb(44, 92, 118),
            horizon = Color.rgb(240, 154, 92),
            glow = Color.rgb(255, 198, 132),
            sun = Color.rgb(255, 236, 196),
            ridgeFar = Color.rgb(46, 68, 86),
            ridgeNear = Color.rgb(20, 34, 48),
            water = Color.rgb(17, 48, 68),
            foreground = Color.rgb(9, 18, 27)
        ),
        Scene(
            key = "city",
            skyTop = Color.rgb(11, 12, 34),
            skyMid = Color.rgb(42, 30, 78),
            horizon = Color.rgb(145, 76, 114),
            glow = Color.rgb(255, 126, 160),
            sun = Color.rgb(255, 214, 198),
            ridgeFar = Color.rgb(28, 26, 58),
            ridgeNear = Color.rgb(15, 15, 34),
            water = Color.rgb(16, 18, 42),
            foreground = Color.rgb(7, 8, 18),
            night = true
        ),
        Scene(
            key = "alpine",
            skyTop = Color.rgb(28, 56, 88),
            skyMid = Color.rgb(94, 132, 154),
            horizon = Color.rgb(228, 188, 154),
            glow = Color.rgb(255, 224, 184),
            sun = Color.rgb(255, 246, 228),
            ridgeFar = Color.rgb(84, 102, 119),
            ridgeNear = Color.rgb(34, 50, 64),
            water = Color.rgb(38, 76, 88),
            foreground = Color.rgb(18, 30, 36)
        ),
        Scene(
            key = "forest",
            skyTop = Color.rgb(21, 42, 38),
            skyMid = Color.rgb(58, 92, 72),
            horizon = Color.rgb(196, 170, 112),
            glow = Color.rgb(236, 214, 152),
            sun = Color.rgb(252, 240, 200),
            ridgeFar = Color.rgb(58, 84, 68),
            ridgeNear = Color.rgb(28, 50, 38),
            water = Color.rgb(28, 62, 54),
            foreground = Color.rgb(12, 26, 20)
        ),
        Scene(
            key = "desert",
            skyTop = Color.rgb(66, 38, 66),
            skyMid = Color.rgb(176, 92, 84),
            horizon = Color.rgb(248, 176, 108),
            glow = Color.rgb(255, 214, 148),
            sun = Color.rgb(255, 242, 204),
            ridgeFar = Color.rgb(128, 76, 78),
            ridgeNear = Color.rgb(78, 42, 52),
            water = Color.rgb(96, 58, 62),
            foreground = Color.rgb(46, 26, 34)
        ),
        Scene(
            key = "ocean",
            skyTop = Color.rgb(18, 38, 56),
            skyMid = Color.rgb(42, 78, 102),
            horizon = Color.rgb(126, 154, 164),
            glow = Color.rgb(202, 222, 226),
            sun = Color.rgb(244, 250, 250),
            ridgeFar = Color.rgb(54, 78, 94),
            ridgeNear = Color.rgb(26, 46, 60),
            water = Color.rgb(14, 46, 64),
            foreground = Color.rgb(8, 22, 32)
        ),
        Scene(
            key = "aurora",
            skyTop = Color.rgb(8, 20, 38),
            skyMid = Color.rgb(22, 54, 78),
            horizon = Color.rgb(76, 124, 130),
            glow = Color.rgb(110, 236, 190),
            sun = Color.rgb(206, 255, 236),
            ridgeFar = Color.rgb(26, 48, 64),
            ridgeNear = Color.rgb(12, 26, 38),
            water = Color.rgb(10, 32, 46),
            foreground = Color.rgb(5, 14, 22),
            night = true
        )
    )

    fun png(path: String): ByteArray {
        if (path.contains(BRIGHT_WHITE_PATH_KEY, ignoreCase = true)) {
            return brightWhitePng()
        }
        val portrait = path.contains("poster") && !path.contains("cover")
        val width = if (portrait) 420 else 960
        val height = if (portrait) 630 else 540
        val scene = scenes.firstOrNull { path.contains(it.key, ignoreCase = true) }
            ?: scenes[(path.hashCode() and Int.MAX_VALUE) % scenes.size]
        val random = Random(scene.key.hashCode().toLong() * 31L + path.length)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val w = width.toFloat()
        val h = height.toFloat()
        drawSky(canvas, w, h, scene)
        drawGlow(canvas, w, h, scene)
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

    /** Worst-case bright artwork fixture for text scrim contrast coverage. */
    fun brightWhitePng(): ByteArray {
        val bitmap = Bitmap.createBitmap(960, 540, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawColor(Color.WHITE)
        val output = ByteArrayOutputStream()
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
        return output.toByteArray()
    }

    private const val BRIGHT_WHITE_PATH_KEY = "bright-white"

    private fun drawSky(canvas: Canvas, w: Float, h: Float, scene: Scene) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(
            0f,
            0f,
            0f,
            h * 0.68f,
            intArrayOf(scene.skyTop, scene.skyMid, scene.horizon),
            floatArrayOf(0f, 0.58f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = LinearGradient(
            0f,
            h * 0.6f,
            0f,
            h,
            intArrayOf(scene.horizon, scene.water, scene.foreground),
            floatArrayOf(0f, 0.34f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, h * 0.6f, w, h, paint)
    }

    private fun drawGlow(canvas: Canvas, w: Float, h: Float, scene: Scene) {
        val cx = w * 0.68f
        val cy = h * 0.43f
        val radius = w * 0.3f
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        glowPaint.shader = RadialGradient(
            cx,
            cy,
            radius,
            intArrayOf(withAlpha(scene.glow, 150), withAlpha(scene.glow, 40), Color.TRANSPARENT),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, radius, glowPaint)
        val sunPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(scene.sun, 235)
        }
        canvas.drawCircle(cx, cy, w * 0.055f, sunPaint)
        val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = w * 0.012f
            color = withAlpha(scene.sun, 80)
        }
        canvas.drawCircle(cx, cy, w * 0.09f, halo)
    }

    private fun drawStars(canvas: Canvas, w: Float, h: Float, scene: Scene, random: Random) {
        val count = if (scene.night) 140 else 45
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(count) {
            val x = random.nextFloat() * w
            val y = random.nextFloat() * h * 0.48f
            val alpha = 40 + random.nextInt(if (scene.night) 150 else 70)
            paint.color = withAlpha(scene.sun, alpha)
            canvas.drawCircle(x, y, (0.6f + random.nextFloat() * 1.7f), paint)
        }
    }

    private fun drawAurora(canvas: Canvas, w: Float, h: Float, scene: Scene, random: Random) {
        if (scene.key != "aurora") return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = w * 0.05f
            strokeCap = Paint.Cap.ROUND
        }
        repeat(4) { index ->
            val path = Path()
            val baseY = h * (0.15f + index * 0.055f)
            path.moveTo(-w * 0.08f, baseY)
            var x = -w * 0.08f
            while (x < w * 1.08f) {
                val nextX = x + w * 0.16f
                val y = baseY + sin((x / w + index) * 7.2f) * h * 0.055f
                path.quadTo(
                    x + w * 0.08f,
                    y + h * 0.02f,
                    nextX,
                    baseY + random.nextFloat() * h * 0.02f
                )
                x = nextX
            }
            paint.color = withAlpha(scene.glow, 55 - index * 9)
            paint.shader = LinearGradient(
                0f,
                0f,
                w,
                0f,
                intArrayOf(Color.TRANSPARENT, withAlpha(scene.glow, 100), Color.TRANSPARENT),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawPath(path, paint)
        }
    }

    private fun drawRidges(canvas: Canvas, w: Float, h: Float, scene: Scene, random: Random) {
        val horizon = h * 0.6f
        drawRidge(
            canvas = canvas,
            w = w,
            horizon = horizon,
            amplitude = h * 0.12f,
            baseOffset = h * 0.02f,
            color = withAlpha(scene.ridgeFar, 205),
            random = random
        )
        drawRidge(
            canvas = canvas,
            w = w,
            horizon = horizon,
            amplitude = h * 0.08f,
            baseOffset = h * 0.05f,
            color = withAlpha(scene.ridgeNear, 240),
            random = random
        )
        val haze = Paint(Paint.ANTI_ALIAS_FLAG)
        haze.shader = LinearGradient(
            0f,
            horizon - h * 0.08f,
            0f,
            horizon + h * 0.03f,
            intArrayOf(Color.TRANSPARENT, withAlpha(scene.horizon, 70), Color.TRANSPARENT),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, horizon - h * 0.08f, w, horizon + h * 0.03f, haze)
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
            val step = w * (0.07f + random.nextFloat() * 0.08f)
            val peak = baseline - amplitude * (0.35f + random.nextFloat() * 0.65f)
            path.lineTo(x + step * 0.5f, peak)
            x += step
            path.lineTo(x, baseline - amplitude * random.nextFloat() * 0.35f)
        }
        path.lineTo(w, baseline)
        path.lineTo(w, horizon + amplitude)
        path.lineTo(0f, horizon + amplitude)
        path.close()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        canvas.drawPath(path, paint)
    }

    private fun drawWater(canvas: Canvas, w: Float, h: Float, scene: Scene, random: Random) {
        val horizon = h * 0.6f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
        repeat(34) { index ->
            val t = index / 34f
            val y = horizon + t * (h - horizon) * 0.72f
            val width = w * (0.03f + t * 0.13f)
            val x = random.nextFloat() * w
            paint.strokeWidth = 1.2f + t * 3.2f
            paint.color = withAlpha(scene.sun, (30 + (1f - t) * 70).toInt())
            canvas.drawLine(x, y, (x + width).coerceAtMost(w), y, paint)
        }
        if (scene.key == "desert" || scene.key == "alpine") {
            val mist = Paint(Paint.ANTI_ALIAS_FLAG)
            repeat(4) { index ->
                val y = horizon + index * h * 0.055f
                mist.shader = LinearGradient(
                    0f,
                    y - h * 0.02f,
                    0f,
                    y + h * 0.02f,
                    intArrayOf(Color.TRANSPARENT, withAlpha(scene.glow, 42), Color.TRANSPARENT),
                    null,
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, y - h * 0.02f, w, y + h * 0.02f, mist)
            }
        }
    }

    private fun drawLandmark(canvas: Canvas, w: Float, h: Float, scene: Scene, random: Random) {
        val horizon = h * 0.6f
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
        val cliff = Path()
        cliff.moveTo(0f, h)
        cliff.lineTo(0f, horizon + h * 0.08f)
        cliff.quadTo(w * 0.16f, horizon + h * 0.01f, w * 0.32f, horizon + h * 0.06f)
        cliff.quadTo(w * 0.44f, horizon + h * 0.1f, w * 0.5f, h)
        cliff.close()
        canvas.drawPath(cliff, paint)

        val lighthouseX = w * 0.22f
        val lighthouseBase = horizon + h * 0.035f
        val tower = Path().apply {
            moveTo(lighthouseX - w * 0.018f, lighthouseBase)
            lineTo(lighthouseX - w * 0.011f, lighthouseBase - h * 0.18f)
            lineTo(lighthouseX + w * 0.011f, lighthouseBase - h * 0.18f)
            lineTo(lighthouseX + w * 0.018f, lighthouseBase)
            close()
        }
        canvas.drawPath(tower, paint)
        canvas.drawRect(
            RectF(
                lighthouseX - w * 0.02f,
                lighthouseBase - h * 0.205f,
                lighthouseX + w * 0.02f,
                lighthouseBase - h * 0.175f
            ),
            paint
        )
        val lantern = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(scene.sun, 235)
        }
        canvas.drawCircle(lighthouseX, lighthouseBase - h * 0.195f, w * 0.011f, lantern)
        val beam = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(scene.glow, 70)
            strokeWidth = w * 0.012f
        }
        canvas.drawLine(
            lighthouseX,
            lighthouseBase - h * 0.195f,
            lighthouseX + w * 0.24f,
            lighthouseBase - h * 0.24f,
            beam
        )
        if (scene.key == "ocean") {
            val boat = Path().apply {
                moveTo(w * 0.62f, horizon + h * 0.045f)
                lineTo(w * 0.74f, horizon + h * 0.045f)
                lineTo(w * 0.71f, horizon + h * 0.075f)
                lineTo(w * 0.65f, horizon + h * 0.075f)
                close()
            }
            canvas.drawPath(boat, paint)
            val sail = Path().apply {
                moveTo(w * 0.68f, horizon + h * 0.045f)
                lineTo(w * 0.68f, horizon - h * 0.07f)
                lineTo(w * 0.74f, horizon + h * 0.04f)
                close()
            }
            canvas.drawPath(
                sail,
                withAlpha(scene.sun, 190).let { color ->
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
                }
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
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = scene.foreground }
        val buildingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = scene.foreground }
        var x = -w * 0.02f
        var index = 0
        while (x < w * 1.02f) {
            val buildingWidth = w * (0.045f + (index % 4) * 0.012f)
            val buildingHeight = h * (0.14f + random.nextFloat() * 0.2f)
            canvas.drawRect(x, horizon - buildingHeight, x + buildingWidth, h, buildingPaint)
            val window = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(scene.sun, 150)
            }
            var wy = horizon - buildingHeight + h * 0.025f
            while (wy < horizon - h * 0.01f) {
                var wx = x + buildingWidth * 0.2f
                while (wx < x + buildingWidth * 0.8f) {
                    if (random.nextFloat() > 0.38f) {
                        canvas.drawRect(wx, wy, wx + buildingWidth * 0.12f, wy + h * 0.012f, window)
                    }
                    wx += buildingWidth * 0.24f
                }
                wy += h * 0.028f
            }
            x += buildingWidth + w * 0.008f
            index += 1
        }
        canvas.drawRect(0f, horizon + h * 0.03f, w, h, paint)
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
            quadTo(w * 0.3f, horizon - h * 0.02f, w * 0.6f, horizon + h * 0.06f)
            quadTo(w * 0.82f, horizon + h * 0.1f, w, horizon + h * 0.03f)
            lineTo(w, h)
            close()
        }
        canvas.drawPath(ground, paint)
        val treePositions = floatArrayOf(0.14f, 0.28f, 0.48f, 0.72f, 0.88f)
        treePositions.forEachIndexed { index, fraction ->
            val x = w * fraction
            val base = horizon + h * (0.06f + (index % 3) * 0.025f)
            val height = h * (0.2f + (index % 2) * 0.08f)
            canvas.drawRect(x - w * 0.005f, base - height * 0.35f, x + w * 0.005f, base, paint)
            val canopy = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(scene.ridgeNear, 235)
            }
            for (layer in 0 until 4) {
                val layerY = base - height * (0.35f + layer * 0.17f)
                val halfWidth = w * (0.045f - layer * 0.008f)
                val tree = Path().apply {
                    moveTo(x, layerY - height * 0.2f)
                    lineTo(x - halfWidth, layerY)
                    lineTo(x + halfWidth, layerY)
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
            lineTo(0f, horizon + h * 0.11f)
            quadTo(w * 0.22f, horizon - h * 0.02f, w * 0.46f, horizon + h * 0.11f)
            quadTo(w * 0.68f, horizon + h * 0.16f, w * 0.84f, horizon + h * 0.04f)
            quadTo(w * 0.94f, horizon + h * 0.01f, w, horizon + h * 0.06f)
            lineTo(w, h)
            close()
        }
        canvas.drawPath(dune, paint)
        val nearDune = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(scene.foreground, 220)
        }
        val dune2 = Path().apply {
            moveTo(0f, h)
            lineTo(0f, horizon + h * 0.23f)
            quadTo(w * 0.3f, horizon + h * 0.12f, w * 0.58f, horizon + h * 0.25f)
            quadTo(w * 0.8f, horizon + h * 0.32f, w, horizon + h * 0.2f)
            lineTo(w, h)
            close()
        }
        canvas.drawPath(dune2, nearDune)
    }

    private fun drawGrain(canvas: Canvas, w: Float, h: Float, random: Random) {
        val paint = Paint().apply { style = Paint.Style.FILL }
        repeat(900) {
            val x = random.nextFloat() * w
            val y = random.nextFloat() * h
            val light = random.nextBoolean()
            paint.color = if (light) {
                Color.argb(12 + random.nextInt(16), 255, 255, 255)
            } else {
                Color.argb(12 + random.nextInt(16), 0, 0, 0)
            }
            canvas.drawRect(x, y, x + 1.5f, y + 1.5f, paint)
        }
    }

    private fun drawVignette(canvas: Canvas, w: Float, h: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = RadialGradient(
            w / 2f,
            h * 0.5f,
            maxOf(w, h) * 0.72f,
            intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(135, 0, 0, 0)),
            floatArrayOf(0f, 0.62f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, paint)
        val edge = Paint(Paint.ANTI_ALIAS_FLAG)
        edge.shader = LinearGradient(
            0f,
            h * 0.72f,
            0f,
            h,
            intArrayOf(Color.TRANSPARENT, Color.argb(90, 0, 0, 0)),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, h * 0.72f, w, h, edge)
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
internal class SyntheticMediaArtTest {
    @Test
    fun `generates deterministic populated poster and backdrop artwork`() {
        val backdrop = SyntheticMediaArt.png("/preview/backdrop-harbor.png")
        val poster = SyntheticMediaArt.png("/preview/poster-city.png")
        assertTrue(backdrop.isNotEmpty())
        assertTrue(poster.isNotEmpty())
        assertTrue(backdrop.contentEquals(SyntheticMediaArt.png("/preview/backdrop-harbor.png")))
    }

    @Test
    fun `bright white fixture renders pure white artwork for contrast tests`() {
        val bytes = SyntheticMediaArt.png("/preview/cover-bright-white.png")
        val decoded = requireNotNull(
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        )
        assertTrue(decoded.width > 0 && decoded.height > 0)
        val center = decoded.getPixel(decoded.width / 2, decoded.height / 2)
        assertTrue(
            "bright white fixture center must stay white",
            android.graphics.Color.red(center) == 255 &&
                android.graphics.Color.green(center) == 255 &&
                android.graphics.Color.blue(center) == 255
        )
    }
}
