package blue.mariner.mariner.tv

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerThemeSnapshot
import blue.mariner.mariner.tv.components.TV_HERO_TEXT_MIN_SCRIM_ALPHA
import blue.mariner.mariner.tv.components.resolveTvHeroMediaColors
import blue.mariner.mariner.tv.discovery.TV_DETAIL_METADATA_TEST_TAG
import blue.mariner.mariner.tv.discovery.TV_DETAIL_PLAY_TEST_TAG
import blue.mariner.mariner.tv.discovery.TV_DETAIL_TITLE_TEST_TAG
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.discovery.TvItemDetailState
import blue.mariner.mariner.tv.home.TV_HOME_PLAY_TEST_TAG
import blue.mariner.mariner.tv.home.TV_HOME_SOURCE_TEST_TAG
import blue.mariner.mariner.tv.home.TvHomeCardUi
import blue.mariner.mariner.tv.home.TvHomeContentUi
import blue.mariner.mariner.tv.home.TvHomeRowUi
import blue.mariner.mariner.tv.home.TvHomeSpotlightSource
import blue.mariner.mariner.tv.home.TvHomeSpotlightUi
import blue.mariner.mariner.tv.home.TvHomeState
import blue.mariner.mariner.tv.home.TvHomeUiState
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.pow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Rendered TV hero typography contrast against adjacent pixels across full
 * shell Home and detail compositions. Previews use real local reference
 * photographs when available; the assertions still run on deterministic bright
 * and dark fallback frames in a clean checkout.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w962dp-h541dp-213dpi")
class TvHeroTextContrastTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val shared = MarinerImageLoader.Shared
    private val recorded = LinkedHashMap<String, Map<String, Any>>()

    @After
    fun reset() {
        resetTvArtwork()
    }

    @Test
    fun `hero media colors resolve semantic foreground and fallback for worst case backdrops`() {
        val lightSnapshot = MarinerThemeSnapshot.MarinerLight
        val darkSnapshot = MarinerThemeSnapshot.MarinerDark
        val lightContent = requireNotNull(lightSnapshot.color("on-surface"))
        val darkContent = requireNotNull(darkSnapshot.color("on-media"))
        val lightAccent = requireNotNull(lightSnapshot.color("accent-sea-glass"))
        val darkAccent = Color(0xFF37D2BC)
        val light = resolveTvHeroMediaColors(
            background = requireNotNull(lightSnapshot.color("background")),
            onSurface = lightContent,
            onMedia = requireNotNull(lightSnapshot.color("on-media")),
            accent = lightAccent,
            isLight = true
        )
        assertEquals("light scrim follows canvas", Color(0xFFF8FAFC), light.scrim)
        assertEquals("light content uses dark semantic foreground", lightContent, light.content)
        assertTrue("light content is dark", light.content.luminance() < 0.1f)
        assertEquals("light accent uses readable brand", lightAccent, light.accent)
        val dark = resolveTvHeroMediaColors(
            background = requireNotNull(darkSnapshot.color("background")),
            onSurface = requireNotNull(darkSnapshot.color("on-surface")),
            onMedia = darkContent,
            accent = darkAccent,
            isLight = false
        )
        assertEquals("dark scrim follows canvas", Color(0xFF131314), dark.scrim)
        assertEquals("dark content uses on-media", darkContent, dark.content)
        assertEquals("dark muted stays opaque at the text fade", darkContent, dark.mutedContent)
        assertEquals("dark accent uses brand", darkAccent, dark.accent)
        val midGrey = resolveTvHeroMediaColors(
            background = Color(0xFF777777),
            onSurface = Color(0xFF111111),
            onMedia = Color(0xFFF8FAFC),
            accent = Color(0xFF777777),
            isLight = false
        )
        val fallbackScrim = requireNotNull(darkSnapshot.color("overlay-scrim"))
        assertEquals("bad canvas falls back to dark scrim", fallbackScrim, midGrey.scrim)
        assertEquals("bad canvas falls back to media content", darkContent, midGrey.content)
        assertEquals("bad accent falls back to content", midGrey.content, midGrey.accent)
        val brightBrand = resolveTvHeroMediaColors(
            background = Color(0xFFF8FAFC),
            onSurface = lightContent,
            onMedia = Color(0xFFF8FAFC),
            accent = Color(0xFF37D2BC),
            isLight = true
        )
        assertEquals("bright brand accent falls back", lightContent, brightBrand.accent)
        for ((name, media) in listOf(
            "light" to light,
            "dark" to dark,
            "mid-grey fallback" to midGrey,
            "bright brand" to brightBrand
        )) {
            for (frame in listOf(Color.White, Color.Black)) {
                val renderedScrim = media.scrim
                    .copy(alpha = TV_HERO_TEXT_MIN_SCRIM_ALPHA)
                    .compositeOver(frame)
                val renderedContent = media.content.compositeOver(renderedScrim)
                val renderedMuted = media.mutedContent.compositeOver(renderedScrim)
                assertTrue(
                    "$name content contrast over $frame",
                    contrastRatio(renderedContent, renderedScrim) >= 4.5f
                )
                assertTrue(
                    "$name muted contrast over $frame",
                    contrastRatio(renderedMuted, renderedScrim) >= 4.5f
                )
            }
        }
    }

    @Test
    fun `home full shell hero glyphs keep rendered contrast over photos and themes`() {
        val title = text(HERO_TITLE)
        assertHeroContrast(
            screen = "home",
            playTag = TV_HOME_PLAY_TEST_TAG,
            title = title,
            targets = listOf(
                GlyphTarget("display name", text("Alex")),
                GlyphTarget("source label", tagged(TV_HOME_SOURCE_TEST_TAG)),
                GlyphTarget("title", title, 3f),
                GlyphTarget("metadata", text("2016")),
                GlyphTarget("progress", text(context.getString(R.string.tvHome_progress, 42))),
                GlyphTarget("minutes", text(context.getString(R.string.tvHome_minutesLeft, 35)))
            ),
            stateFor = ::homeState
        ) { ContrastHome(it) }
    }

    @Test
    fun `detail full shell hero glyphs keep rendered contrast over photos and themes`() {
        val title = tagged(TV_DETAIL_TITLE_TEST_TAG)
        assertHeroContrast(
            screen = "detail",
            playTag = TV_DETAIL_PLAY_TEST_TAG,
            title = title,
            targets = listOf(
                GlyphTarget("back", text(context.getString(R.string.tvCommon_back))),
                GlyphTarget(
                    "eyebrow",
                    text(context.getString(R.string.tvDetail_episodeNumber, 3L))
                ),
                GlyphTarget("title", title, 3f),
                GlyphTarget("metadata", tagged(TV_DETAIL_METADATA_TEST_TAG)),
                GlyphTarget("genres", text("Science fiction, Drama")),
                GlyphTarget("overview", text(HERO_OVERVIEW))
            ),
            stateFor = ::itemDetailState
        ) { ContrastDetail(it) }
    }

    private fun text(value: String) = composeRule.onNodeWithText(value, useUnmergedTree = true)

    private fun tagged(tag: String) = composeRule.onNodeWithTag(tag, useUnmergedTree = true)

    private fun <T> assertHeroContrast(
        screen: String,
        playTag: String,
        title: SemanticsNodeInteraction,
        targets: List<GlyphTarget>,
        stateFor: (ArtCase) -> T,
        content: @Composable (T) -> Unit
    ) {
        val photos = loadReferencePhotos()
        recordPhotos(photos)
        val requested = configureArtwork(photos)
        var state by mutableStateOf(stateFor(ArtCase.Missing))
        val focusManager = composeRule.setContrastShell { content(state) }
        var baselineTitle: Rect? = null
        var baselinePlay: Rect? = null
        for (scenario in tvContrastCases()) {
            composeRule.applyTheme(scenario.snapshot)
            for (art in ArtCase.entries) {
                state = stateFor(art)
                composeRule.waitForIdle()
                if (art.hasArtwork) composeRule.waitForArtwork(requested)
                composeRule.waitForIdle()
                val image = captureRoot()
                val tag = "${scenario.name}_${art.label}"
                captureProof("${screen}_$tag.png", image)
                composeRule.onNodeWithTag(playTag).assertIsFocused()
                val titleBounds = title.fetchSemanticsNode().boundsInRoot
                val playBounds = boundsInRoot(playTag)
                if (baselineTitle == null) {
                    baselineTitle = titleBounds
                    baselinePlay = playBounds
                } else {
                    assertEquals("$tag $screen title bounds", baselineTitle, titleBounds)
                    assertEquals("$tag $screen play bounds", baselinePlay, playBounds)
                }
                for (target in targets) {
                    val measurement = measureGlyph(image, target)
                    recorded["$screen $tag ${target.name}"] =
                        measurement.toMap(target.minimumContrast)
                    assertTrue(
                        "$screen $tag ${target.name} contrast ${measurement.contrast} " +
                            "must be >= ${target.minimumContrast}; " +
                            "glyphs=${measurement.glyphPixels} bounds=${measurement.bounds}",
                        measurement.contrast >= target.minimumContrast
                    )
                    assertTrue(
                        "$screen $tag ${target.name} must render legible glyph pixels",
                        measurement.glyphPixels >= MIN_GLYPH_PIXELS
                    )
                }
                if (art == ArtCase.Bright) {
                    assertFocalArtPreserved(label = "$screen $tag", image = image)
                }
            }
        }
        composeRule.runOnIdle { focusManager.clearFocus(force = true) }
        writeContrastMetrics(
            "tv-hero-contrast-previews",
            "measurements-$screen-hero-text.json",
            recorded
        )
    }

    private fun homeState(art: ArtCase): TvHomeUiState = TvHomeUiState(
        displayName = "Alex",
        state = TvHomeState.Loaded(
            TvHomeContentUi(
                spotlight = TvHomeSpotlightUi(
                    id = "hero",
                    title = HERO_TITLE,
                    kind = TvEntryKind.Item,
                    source = TvHomeSpotlightSource.ContinueWatching,
                    metadata = "2016",
                    progress = 0.42f,
                    remainingMinutes = 35,
                    playable = true,
                    hasArtwork = art.hasArtwork,
                    posterPath = art.posterPath,
                    backdropPath = art.backdropPath
                ),
                rows = listOf(
                    TvHomeRowUi(
                        key = "featured",
                        title = "Featured",
                        cards = listOf(
                            TvHomeCardUi(
                                id = "f1",
                                title = "Amber Coast",
                                kind = TvEntryKind.Item,
                                hasArtwork = art.hasArtwork,
                                posterPath = art.cardPath
                            )
                        )
                    )
                ),
                hasLibraries = true
            )
        )
    )

    private fun itemDetailState(art: ArtCase): TvItemDetailState.Loaded {
        val mapper = TvDiscoveryMapper(context)
        val detail = sampleTvItemDetail().copy(
            title = HERO_TITLE,
            overview = HERO_OVERVIEW,
            episodeNumber = 3L,
            posterUrl = art.posterPath,
            backdropUrl = art.backdropPath
        )
        val mapped = mapper.itemDetail(detail)
        return TvItemDetailState.Loaded(
            mapped.copy(
                hasArtwork = art.hasArtwork,
                posterPath = art.posterPath,
                backdropPath = art.backdropPath
            )
        )
    }

    private fun configureArtwork(photos: ReferencePhotos): List<String> {
        val requested = CopyOnWriteArrayList<String>()
        shared.configure("tv-hero-contrast") { path, _ ->
            requested += path
            val isDark = path.contains("dark")
            val bytes = if (isDark) photos.dark else photos.bright
            val contentType = if (photos.usesRealPhotos) "image/jpeg" else "image/png"
            ArtworkFetchResult.Success(bytes, contentType)
        }
        return requested
    }

    private data class ReferencePhotos(
        val bright: ByteArray,
        val dark: ByteArray,
        val brightSource: String,
        val darkSource: String,
        val usesRealPhotos: Boolean
    )

    private fun loadReferencePhotos(): ReferencePhotos {
        val directory = File(
            System.getProperty("user.home").orEmpty(),
            ".local/state/mariner-android-rc/validation/visual-reference"
        )
        val files = if (directory.isDirectory) {
            directory.listFiles { file ->
                file.isFile && file.extension.lowercase() in setOf("jpg", "jpeg", "png")
            }?.sortedBy { it.name }.orEmpty()
        } else {
            emptyList()
        }
        val measured = files.mapNotNull { file ->
            runCatching {
                val bytes = file.readBytes()
                file to PhotoSample(bytes, averageLuminance(bytes))
            }.getOrNull()
        }
        if (measured.isNotEmpty()) {
            val bright = measured.maxByOrNull { it.second.luminance } ?: measured.first()
            val dark = measured.minByOrNull { it.second.luminance } ?: measured.first()
            return ReferencePhotos(
                bright = bright.second.bytes,
                dark = dark.second.bytes,
                brightSource = bright.first.name,
                darkSource = dark.first.name,
                usesRealPhotos = true
            )
        }
        return ReferencePhotos(
            bright = solidPng(AndroidColor.WHITE),
            dark = solidPng(AndroidColor.rgb(8, 8, 10)),
            brightSource = "generated-bright-fallback",
            darkSource = "generated-dark-fallback",
            usesRealPhotos = false
        )
    }

    private data class PhotoSample(val bytes: ByteArray, val luminance: Float)

    private fun averageLuminance(bytes: ByteArray): Float {
        val options = BitmapFactory.Options().apply { inSampleSize = 8 }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            ?: return 0f
        var sum = 0f
        var count = 0
        for (y in 0 until bitmap.height) {
            for (x in 0 until bitmap.width) {
                sum += Color(bitmap.getPixel(x, y)).luminance()
                count += 1
            }
        }
        bitmap.recycle()
        return if (count > 0) sum / count else 0f
    }

    private fun solidPng(argb: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(960, 540, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(argb)
        val output = ByteArrayOutputStream()
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
        return output.toByteArray()
    }

    private fun recordPhotos(photos: ReferencePhotos) {
        recorded["photos"] = linkedMapOf(
            "bright_source" to photos.brightSource,
            "dark_source" to photos.darkSource,
            "uses_real_photos" to photos.usesRealPhotos
        )
    }

    private fun captureRoot(): Bitmap {
        val image = composeRule.onRoot().captureToImage().asAndroidBitmap()
        assertTrue("full shell width", image.width >= 1100)
        assertTrue("full shell height", image.height >= 600)
        return image
    }

    private fun captureProof(name: String, bitmap: Bitmap) {
        val folder = tvPreviewDirectory("tv-hero-contrast-previews/full-shell")
        val file = File(folder, name)
        bitmap.writeTvPreview(file)
        assertTrue("hero proof $name must show rendered artwork", bitmap.sampledColors(24, 16) > 12)
    }

    private fun boundsInRoot(tag: String): Rect =
        composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    private data class GlyphTarget(
        val name: String,
        val node: SemanticsNodeInteraction,
        val minimumContrast: Float = 4.5f
    )

    private data class GlyphMeasurement(
        val contrast: Float,
        val glyphPixels: Int,
        val sampledPixels: Int,
        val bounds: Rect
    ) {
        fun toMap(requiredContrast: Float): Map<String, Any> = linkedMapOf(
            "rendered_contrast" to contrast.toDouble(),
            "required_contrast" to requiredContrast.toDouble(),
            "legible_pixels" to glyphPixels,
            "sampled_pixels" to sampledPixels,
            "bounds" to "[${bounds.left.toInt()},${bounds.top.toInt()}," +
                "${bounds.right.toInt()},${bounds.bottom.toInt()}]"
        )
    }

    /**
     * Measures actual glyph pixels against the median adjacent background of
     * each horizontal text band. The top 4 percent most contrasting pixels are
     * the glyph core; photo texture under the scrim stays well below normal
     * text contrast so an invisible label cannot pass on background noise.
     */
    private fun measureGlyph(bitmap: Bitmap, target: GlyphTarget): GlyphMeasurement {
        val bounds = target.node.fetchSemanticsNode().boundsInRoot
        val left = bounds.left.toInt().coerceIn(1, bitmap.width - 2)
        val top = bounds.top.toInt().coerceIn(1, bitmap.height - 2)
        val right = bounds.right.toInt().coerceIn(left + 1, bitmap.width - 1)
        val bottom = bounds.bottom.toInt().coerceIn(top + 1, bitmap.height - 1)
        val width = right - left
        val height = bottom - top
        assertTrue(
            "glyph bounds too small for ${target.name}: $bounds",
            width >= 6 && height >= 6
        )
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, left, top, width, height)
        val contrasts = FloatArray(width * height)
        var count = 0
        val bandWidth = max(12, minOf(40, height * 2))
        var bandStart = 0
        while (bandStart < width) {
            val bandEnd = minOf(width, bandStart + bandWidth)
            val bandPixels = (bandEnd - bandStart) * height
            val reds = IntArray(bandPixels)
            val greens = IntArray(bandPixels)
            val blues = IntArray(bandPixels)
            var index = 0
            for (y in 0 until height) {
                val row = y * width
                for (x in bandStart until bandEnd) {
                    val argb = pixels[row + x]
                    reds[index] = (argb shr 16) and 0xFF
                    greens[index] = (argb shr 8) and 0xFF
                    blues[index] = argb and 0xFF
                    index += 1
                }
            }
            reds.sort()
            greens.sort()
            blues.sort()
            val background = AndroidColor.rgb(
                reds[bandPixels / 2],
                greens[bandPixels / 2],
                blues[bandPixels / 2]
            )
            val backgroundLuminance = luminanceArgb(background)
            for (y in 0 until height) {
                val row = y * width
                for (x in bandStart until bandEnd) {
                    val argb = pixels[row + x]
                    contrasts[count] = contrastRatio(
                        luminanceArgb(argb),
                        backgroundLuminance
                    )
                    count += 1
                }
            }
            bandStart = bandEnd
        }
        java.util.Arrays.sort(contrasts, 0, count)
        val coreCount = max(MIN_GLYPH_PIXELS, ceil(count * GLYPH_CORE_FRACTION).toInt())
        val coreIndex = (count - coreCount).coerceIn(0, count - 1)
        val contrast = contrasts[coreIndex]
        var legible = 0
        for (i in 0 until count) {
            if (contrasts[i] >= target.minimumContrast) legible += 1
        }
        return GlyphMeasurement(
            contrast = contrast,
            glyphPixels = legible,
            sampledPixels = count,
            bounds = Rect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())
        )
    }

    private fun assertFocalArtPreserved(label: String, image: Bitmap) {
        val left = (image.width * 0.72f).toInt()
        val right = (image.width * 0.99f).toInt()
        val top = (image.height * 0.08f).toInt()
        val bottom = (image.height * 0.45f).toInt()
        val samples = ArrayList<Float>()
        val stepX = max(1, (right - left) / 48)
        val stepY = max(1, (bottom - top) / 32)
        var y = top
        while (y < bottom) {
            var x = left
            while (x < right) {
                samples += Color(image.getPixel(x, y)).luminance()
                x += stepX
            }
            y += stepY
        }
        samples.sort()
        val p90 = samples[(samples.size * 0.90f).toInt().coerceIn(0, samples.lastIndex)]
        val p99 = samples[(samples.size * 0.99f).toInt().coerceIn(0, samples.lastIndex)]
        assertTrue(
            "$label focal artwork was veiled: p90=$p90 p99=$p99 samples=${samples.size}",
            p90 >= 0.12f && p99 >= 0.20f
        )
    }

    private fun luminanceArgb(argb: Int): Float {
        val red = linearize((argb shr 16) and 0xFF)
        val green = linearize((argb shr 8) and 0xFF)
        val blue = linearize(argb and 0xFF)
        return 0.2126f * red + 0.7152f * green + 0.0722f * blue
    }

    private fun linearize(channel: Int): Float {
        val value = channel / 255f
        return if (value <= 0.04045f) {
            value / 12.92f
        } else {
            ((value + 0.055f) / 1.055f).pow(2.4f)
        }
    }

    private enum class ArtCase(
        val label: String,
        val hasArtwork: Boolean,
        val posterPath: String?,
        val backdropPath: String?,
        val cardPath: String?
    ) {
        Missing("missing-art", false, null, null, null),
        Dark(
            "dark-photo",
            true,
            "/hero-proof/poster-dark.jpg",
            "/hero-proof/backdrop-dark.jpg",
            "/hero-proof/card-dark.jpg"
        ),
        Bright(
            "bright-photo",
            true,
            "/hero-proof/poster-bright.jpg",
            "/hero-proof/backdrop-bright.jpg",
            "/hero-proof/card-bright.jpg"
        )
    }

    private companion object {
        const val HERO_TITLE = "Arrival"
        const val HERO_OVERVIEW = "A linguist returns to the harbor lighthouse before the " +
            "last fog closes the channel, following a signal no one else can hear."
        const val GLYPH_CORE_FRACTION = 0.04f
        const val MIN_GLYPH_PIXELS = 8
    }
}
