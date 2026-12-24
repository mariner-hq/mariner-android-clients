package blue.mariner.mariner.tv

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.api.ResolvedTheme
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeSnapshot
import blue.mariner.mariner.tv.components.TV_HERO_TEXT_MIN_SCRIM_ALPHA
import blue.mariner.mariner.tv.components.resolveTvHeroMediaColors
import blue.mariner.mariner.tv.discovery.TV_DETAIL_METADATA_TEST_TAG
import blue.mariner.mariner.tv.discovery.TV_DETAIL_PLAY_TEST_TAG
import blue.mariner.mariner.tv.discovery.TV_DETAIL_TITLE_TEST_TAG
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.discovery.TvItemDetailScreen
import blue.mariner.mariner.tv.discovery.TvItemDetailState
import blue.mariner.mariner.tv.home.TV_HOME_PLAY_TEST_TAG
import blue.mariner.mariner.tv.home.TV_HOME_SOURCE_TEST_TAG
import blue.mariner.mariner.tv.home.TvHomeCardUi
import blue.mariner.mariner.tv.home.TvHomeContentUi
import blue.mariner.mariner.tv.home.TvHomeRowUi
import blue.mariner.mariner.tv.home.TvHomeScreen
import blue.mariner.mariner.tv.home.TvHomeSpotlightSource
import blue.mariner.mariner.tv.home.TvHomeSpotlightUi
import blue.mariner.mariner.tv.home.TvHomeState
import blue.mariner.mariner.tv.home.TvHomeUiState
import blue.mariner.mariner.tv.navigation.TvNavigationShell
import blue.mariner.mariner.tv.navigation.TvPrimaryDestination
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
        val photos = loadReferencePhotos()
        recordPhotos(photos)
        val requested = configureArtwork(photos)
        var state by mutableStateOf(homeState(ArtCase.Missing))
        var focusManager: FocusManager? = null
        composeRule.setContent {
            MarinerTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MarinerPalette.Background)
                ) {
                    focusManager = LocalFocusManager.current
                    TvNavigationShell(
                        selected = TvPrimaryDestination.Home,
                        showRail = true,
                        onSelectTab = {},
                        bleedContent = true
                    ) {
                        TvHomeScreen(
                            state = state,
                            onRetry = {},
                            onRefresh = {},
                            onOpenItem = {},
                            onOpenShow = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        var baselineTitle: Rect? = null
        var baselinePlay: Rect? = null
        for (scenario in proofScenarios()) {
            composeRule.applyTheme(scenario.snapshot)
            for (art in ArtCase.entries) {
                state = homeState(art)
                composeRule.waitForIdle()
                if (art.hasArtwork) composeRule.waitForArtwork(requested)
                composeRule.waitForIdle()
                val image = captureRoot()
                val tag = "${scenario.name}_${art.label}"
                captureProof("home_$tag.png", image)
                composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
                val titleBounds = composeRule
                    .onNodeWithText(HERO_TITLE, useUnmergedTree = true)
                    .fetchSemanticsNode()
                    .boundsInRoot
                val playBounds = boundsInRoot(TV_HOME_PLAY_TEST_TAG)
                if (baselineTitle == null) {
                    baselineTitle = titleBounds
                    baselinePlay = playBounds
                } else {
                    assertEquals("$tag hero title bounds", baselineTitle, titleBounds)
                    assertEquals("$tag hero play bounds", baselinePlay, playBounds)
                }
                val targets = listOf(
                    GlyphTarget(
                        name = "display name",
                        node = composeRule.onNodeWithText("Alex", useUnmergedTree = true),
                        minimumContrast = 4.5f
                    ),
                    GlyphTarget(
                        name = "source label",
                        node = composeRule.onNodeWithTag(
                            TV_HOME_SOURCE_TEST_TAG,
                            useUnmergedTree = true
                        ),
                        minimumContrast = 4.5f
                    ),
                    GlyphTarget(
                        name = "title",
                        node = composeRule.onNodeWithText(HERO_TITLE, useUnmergedTree = true),
                        minimumContrast = 3f
                    ),
                    GlyphTarget(
                        name = "metadata",
                        node = composeRule.onNodeWithText("2016", useUnmergedTree = true),
                        minimumContrast = 4.5f
                    ),
                    GlyphTarget(
                        name = "progress",
                        node = composeRule.onNodeWithText(
                            context.getString(R.string.tvHome_progress, 42),
                            useUnmergedTree = true
                        ),
                        minimumContrast = 4.5f
                    ),
                    GlyphTarget(
                        name = "minutes",
                        node = composeRule.onNodeWithText(
                            context.getString(R.string.tvHome_minutesLeft, 35),
                            useUnmergedTree = true
                        ),
                        minimumContrast = 4.5f
                    )
                )
                for (target in targets) {
                    val measurement = measureGlyph(image, target)
                    recorded["home $tag ${target.name}"] = measurement.toMap(target.minimumContrast)
                    assertTrue(
                        "home $tag ${target.name} contrast ${measurement.contrast} " +
                            "must be >= ${target.minimumContrast}; " +
                            "glyphs=${measurement.glyphPixels} bounds=${measurement.bounds}",
                        measurement.contrast >= target.minimumContrast
                    )
                    assertTrue(
                        "home $tag ${target.name} must render legible glyph pixels",
                        measurement.glyphPixels >= MIN_GLYPH_PIXELS
                    )
                }
                if (art == ArtCase.Bright) {
                    assertFocalArtPreserved(label = "home $tag", image = image)
                }
            }
        }
        composeRule.runOnIdle { focusManager?.clearFocus(force = true) }
        writeMetrics("measurements-home-hero-text.json")
    }

    @Test
    fun `detail full shell hero glyphs keep rendered contrast over photos and themes`() {
        val photos = loadReferencePhotos()
        recordPhotos(photos)
        val requested = configureArtwork(photos)
        var state by mutableStateOf(itemDetailState(ArtCase.Missing))
        var focusManager: FocusManager? = null
        val backLabel = context.getString(R.string.tvCommon_back)
        val eyebrow = context.getString(R.string.tvDetail_episodeNumber, 3L)
        val genres = "Science fiction, Drama"
        composeRule.setContent {
            MarinerTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MarinerPalette.Background)
                ) {
                    focusManager = LocalFocusManager.current
                    TvNavigationShell(
                        selected = TvPrimaryDestination.Home,
                        showRail = true,
                        onSelectTab = {}
                    ) {
                        TvItemDetailScreen(
                            state = state,
                            onBack = {},
                            onRetry = {},
                            onPlay = { _, _ -> }
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        var baselineTitle: Rect? = null
        var baselinePlay: Rect? = null
        for (scenario in proofScenarios()) {
            composeRule.applyTheme(scenario.snapshot)
            for (art in ArtCase.entries) {
                state = itemDetailState(art)
                composeRule.waitForIdle()
                if (art.hasArtwork) composeRule.waitForArtwork(requested)
                composeRule.waitForIdle()
                val image = captureRoot()
                val tag = "${scenario.name}_${art.label}"
                captureProof("detail_$tag.png", image)
                composeRule.onNodeWithTag(TV_DETAIL_PLAY_TEST_TAG).assertIsFocused()
                val titleBounds = composeRule
                    .onNodeWithTag(TV_DETAIL_TITLE_TEST_TAG, useUnmergedTree = true)
                    .fetchSemanticsNode()
                    .boundsInRoot
                val playBounds = boundsInRoot(TV_DETAIL_PLAY_TEST_TAG)
                if (baselineTitle == null) {
                    baselineTitle = titleBounds
                    baselinePlay = playBounds
                } else {
                    assertEquals("$tag detail title bounds", baselineTitle, titleBounds)
                    assertEquals("$tag detail play bounds", baselinePlay, playBounds)
                }
                val targets = listOf(
                    GlyphTarget(
                        name = "back",
                        node = composeRule.onNodeWithText(backLabel, useUnmergedTree = true),
                        minimumContrast = 4.5f
                    ),
                    GlyphTarget(
                        name = "eyebrow",
                        node = composeRule.onNodeWithText(eyebrow, useUnmergedTree = true),
                        minimumContrast = 4.5f
                    ),
                    GlyphTarget(
                        name = "title",
                        node = composeRule.onNodeWithTag(
                            TV_DETAIL_TITLE_TEST_TAG,
                            useUnmergedTree = true
                        ),
                        minimumContrast = 3f
                    ),
                    GlyphTarget(
                        name = "metadata",
                        node = composeRule.onNodeWithTag(
                            TV_DETAIL_METADATA_TEST_TAG,
                            useUnmergedTree = true
                        ),
                        minimumContrast = 4.5f
                    ),
                    GlyphTarget(
                        name = "genres",
                        node = composeRule.onNodeWithText(genres, useUnmergedTree = true),
                        minimumContrast = 4.5f
                    ),
                    GlyphTarget(
                        name = "overview",
                        node = composeRule.onNodeWithText(HERO_OVERVIEW, useUnmergedTree = true),
                        minimumContrast = 4.5f
                    )
                )
                for (target in targets) {
                    val measurement = measureGlyph(image, target)
                    recorded["detail $tag ${target.name}"] =
                        measurement.toMap(target.minimumContrast)
                    assertTrue(
                        "detail $tag ${target.name} contrast ${measurement.contrast} " +
                            "must be >= ${target.minimumContrast}; " +
                            "glyphs=${measurement.glyphPixels} bounds=${measurement.bounds}",
                        measurement.contrast >= target.minimumContrast
                    )
                    assertTrue(
                        "detail $tag ${target.name} must render legible glyph pixels",
                        measurement.glyphPixels >= MIN_GLYPH_PIXELS
                    )
                }
                if (art == ArtCase.Bright) {
                    assertFocalArtPreserved(label = "detail $tag", image = image)
                }
            }
        }
        composeRule.runOnIdle { focusManager?.clearFocus(force = true) }
        writeMetrics("measurements-detail-hero-text.json")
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
        val minimumContrast: Float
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

    private fun writeMetrics(name: String) {
        val directory = tvPreviewDirectory("tv-hero-contrast-previews")
        val body = recorded.entries.joinToString(",\n") { (key, values) ->
            val fields = values.entries.joinToString(", ") { (field, value) ->
                val encoded = when (value) {
                    is String -> "\"$value\""
                    is Map<*, *> -> value.entries.joinToString(", ", "{", "}") { (k, v) ->
                        "\"${k.toString().replace("\"", "\\\"")}\": " +
                            if (v is String) "\"$v\"" else v.toString()
                    }
                    else -> value.toString()
                }
                "\"$field\": $encoded"
            }
            "  \"${key.replace("\"", "\\\"")}\": {$fields}"
        }
        File(directory, name).writeText("{\n$body\n}\n")
    }

    private data class Scenario(val name: String, val snapshot: MarinerThemeSnapshot)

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

    private fun proofScenarios(): List<Scenario> = listOf(
        Scenario("embedded-dark", MarinerThemeSnapshot.MarinerDark),
        Scenario("embedded-light", MarinerThemeSnapshot.MarinerLight),
        Scenario(
            "production-server-dark",
            snapshot(
                id = "production-server-dark",
                tokens = mapOf(
                    "color-scheme" to "dark",
                    "background" to "#0b1622",
                    "on-primary" to "#ffffff"
                )
            )
        ),
        Scenario(
            "production-server-light",
            snapshot(
                id = "production-server-light",
                tokens = mapOf(
                    "color-scheme" to "light",
                    "background" to "#f8fafc",
                    "on-primary" to "#ffffff"
                )
            )
        ),
        Scenario(
            "custom-dark-low-contrast",
            snapshot(
                id = "custom-dark-low-contrast",
                tokens = lowContrastAlternatives(
                    scheme = "dark",
                    primary = "#777777",
                    alternative = "#7a7a7a"
                ) + mapOf("port-light" to "#777777")
            )
        ),
        Scenario(
            "custom-light-bright-brand",
            snapshot(
                id = "custom-light-bright-brand",
                tokens = lowContrastAlternatives(
                    scheme = "light",
                    primary = "#f8fafc",
                    alternative = "#f8fafc"
                ) + mapOf(
                    "background" to "#f8fafc",
                    "port-light" to "#37d2bc"
                )
            )
        )
    )

    private fun lowContrastAlternatives(
        scheme: String,
        primary: String,
        alternative: String
    ): Map<String, String> = buildMap {
        put("color-scheme", scheme)
        put("primary", primary)
        for (token in ALTERNATIVE_TOKENS) put(token, alternative)
    }

    private fun snapshot(id: String, tokens: Map<String, String>): MarinerThemeSnapshot =
        MarinerThemeSnapshot.from(ResolvedTheme(id = id, name = id, tokens = tokens))

    private companion object {
        const val HERO_TITLE = "Arrival"
        const val HERO_OVERVIEW = "A linguist returns to the harbor lighthouse before the " +
            "last fog closes the channel, following a signal no one else can hear."
        const val GLYPH_CORE_FRACTION = 0.04f
        const val MIN_GLYPH_PIXELS = 8
        val ALTERNATIVE_TOKENS = listOf(
            "on-primary",
            "primary-foreground",
            "on-primary-fixed",
            "on-primary-fixed-variant",
            "on-primary-container",
            "on-surface",
            "on-background",
            "text-foam",
            "on-surface-variant",
            "muted-foreground",
            "on-secondary",
            "on-tertiary",
            "inverse-on-surface"
        )
    }
}
