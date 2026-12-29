package blue.mariner.mariner.tv

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.tv.discovery.TvEntryKind
import blue.mariner.mariner.tv.discovery.TvEntryUi
import blue.mariner.mariner.tv.home.TvHomeCardUi
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp")
class TvMediaCardPreviewTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val shared = MarinerImageLoader.Shared

    @After
    fun reset() {
        resetTvArtwork()
    }

    private fun configureArtwork() {
        shared.configure("tv-media-card-preview") { path, _ ->
            ArtworkFetchResult.Success(previewArtwork(path), "image/png")
        }
    }

    private fun waitForArtwork(vararg paths: String) {
        composeRule.waitUntil(5_000) {
            paths.all { path -> shared.cachedImage(path) != null }
        }
    }

    private fun previewArtwork(path: String): ByteArray {
        val palettes = arrayOf(
            Triple(0xFFF59E0B.toInt(), 0xFF7C2D12.toInt(), 0xFFFFE7B3.toInt()),
            Triple(0xFF2DD4BF.toInt(), 0xFF0F3D4C.toInt(), 0xFFB8FFF2.toInt()),
            Triple(0xFF8B5CF6.toInt(), 0xFF2E1065.toInt(), 0xFFD9C7FF.toInt()),
            Triple(0xFFF472B6.toInt(), 0xFF5B1A3B.toInt(), 0xFFFFD0E4.toInt()),
            Triple(0xFF60A5FA.toInt(), 0xFF102A56.toInt(), 0xFFC9E0FF.toInt())
        )
        val palette = palettes[(path.hashCode() and Int.MAX_VALUE) % palettes.size]
        val bitmap = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(
            0f,
            0f,
            320f,
            180f,
            palette.first,
            palette.second,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, 320f, 180f, paint)
        paint.shader = null
        paint.color = palette.third
        canvas.drawCircle(242f, 52f, 26f, paint)
        paint.color = Color.argb(60, 255, 255, 255)
        canvas.drawRect(0f, 118f, 320f, 122f, paint)
        canvas.drawRect(0f, 132f, 320f, 135f, paint)
        val output = ByteArrayOutputStream()
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
        return output.toByteArray()
    }

    private fun capturePreview(name: String) {
        composeRule.waitForIdle()
        val image = composeRule.onRoot().captureToImage().asAndroidBitmap()
        val directory = tvPreviewDirectory("tv-media-card-previews")
        val file = File(directory, name)
        image.writeTvPreview(file)
    }

    private fun homeCards(): List<TvHomeCardUi> = listOf(
        TvHomeCardUi(
            id = "arrival",
            title = "Arrival",
            kind = TvEntryKind.Item,
            subtitle = "2016",
            hasArtwork = true,
            posterPath = "/preview/arrival.png"
        ),
        TvHomeCardUi(
            id = "long",
            title = LONG_CARD_TITLE,
            kind = TvEntryKind.Item,
            subtitle = "2016",
            metadata = "1h 56m",
            hasArtwork = true,
            posterPath = "/preview/long.png"
        ),
        TvHomeCardUi(
            id = "progress",
            title = "The Last Lighthouse",
            kind = TvEntryKind.Item,
            subtitle = "2021",
            metadata = "30% watched",
            progress = 0.3f,
            hasArtwork = true,
            posterPath = "/preview/progress.png"
        ),
        TvHomeCardUi(
            id = "orbit",
            title = "The Silent Orbit",
            kind = TvEntryKind.Item,
            subtitle = "2016",
            hasArtwork = true,
            posterPath = "/preview/orbit.png"
        )
    )

    private fun browseEntries(): List<TvEntryUi> = listOf(
        TvEntryUi("e1", TvEntryKind.Item, "Arrival", subtitle = "2016"),
        TvEntryUi("e2", TvEntryKind.Item, LONG_CARD_TITLE, subtitle = "2016", metadata = "1h 56m"),
        TvEntryUi("e3", TvEntryKind.Item, "Missing Film", subtitle = "2016"),
        TvEntryUi("e4", TvEntryKind.Item, "The Silent Orbit", subtitle = "2016"),
        TvEntryUi("e5", TvEntryKind.Item, "The Last Lighthouse", subtitle = "2021"),
        TvEntryUi(
            "e6",
            TvEntryKind.Show,
            "Harbor Lights",
            subtitle = "2019",
            metadata = "8 episodes"
        ),
        TvEntryUi("e7", TvEntryKind.Item, "The Long Winter Signal", subtitle = "2018"),
        TvEntryUi("e8", TvEntryKind.Item, "Amber Coast", subtitle = "2017")
    )

    private fun renderPreview(fontScale: Float, content: @Composable () -> Unit) {
        configureArtwork()
        composeRule.setContent {
            val screen: @Composable () -> Unit = {
                MarinerTheme {
                    Box(Modifier.fillMaxSize().background(MarinerPalette.Background)) {
                        content()
                    }
                }
            }
            if (fontScale == 1f) {
                screen()
            } else {
                CompositionLocalProvider(
                    LocalDensity provides Density(LocalDensity.current.density, fontScale),
                    content = screen
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun previewHome(name: String, fontScale: Float, rtl: Boolean = false) {
        val state = cardShelf(if (rtl) rtlHomeCards() else homeCards(), rtl)
        renderPreview(fontScale) { HomeTestScreen(state) }
        waitForArtwork(
            "/preview/arrival.png",
            "/preview/long.png",
            "/preview/progress.png",
            "/preview/orbit.png"
        )
        capturePreview(name)
    }

    private fun previewBrowse(name: String, fontScale: Float, rtl: Boolean = false) {
        val entries = if (rtl) rtlBrowseEntries() else browseEntries()
        val paths = entries.indices.map { "/preview/browse-$it.png" }
        val state = cardGrid(
            entries.mapIndexed { index, entry ->
                entry.copy(hasArtwork = true, posterPath = paths[index])
            },
            libraryName = if (rtl) "أفلام" else "Movies"
        )
        renderPreview(fontScale) { BrowseScreenFixture(state) }
        waitForArtwork(*paths.toTypedArray())
        capturePreview(name)
    }

    @Test
    fun `renders populated home shelf previews for short and long titles`() {
        previewHome("home_short_long_normal.png", 1f)
    }

    @Test
    fun `renders populated home shelf previews at large text`() {
        previewHome("home_short_long_large_text.png", 1.5f)
    }

    @Test
    fun `renders populated home shelf previews at 200 percent text`() {
        previewHome("home_short_long_large_text_200.png", 2f)
    }

    @Test
    fun `renders populated browse grid previews for short and long titles`() {
        previewBrowse("browse_short_long_normal.png", 1f)
    }

    @Test
    fun `renders populated browse grid previews at large text`() {
        previewBrowse("browse_short_long_large_text.png", 1.5f)
    }

    private fun rtlHomeCards(): List<TvHomeCardUi> {
        val longArabicTitle = "وصول إلى ميناء الفنار ".repeat(4).trim()
        return listOf(
            TvHomeCardUi(
                id = "arrival",
                title = "وصول",
                kind = TvEntryKind.Item,
                subtitle = "٢٠١٦",
                hasArtwork = true,
                posterPath = "/preview/arrival.png"
            ),
            TvHomeCardUi(
                id = "long",
                title = longArabicTitle,
                kind = TvEntryKind.Item,
                subtitle = "٢٠١٦",
                metadata = "١ ساعة ٥٦ دقيقة",
                hasArtwork = true,
                posterPath = "/preview/long.png"
            ),
            TvHomeCardUi(
                id = "progress",
                title = "المنارة الأخيرة",
                kind = TvEntryKind.Item,
                subtitle = "٢٠٢١",
                metadata = "٣٠٪ مشاهدة",
                progress = 0.3f,
                hasArtwork = true,
                posterPath = "/preview/progress.png"
            ),
            TvHomeCardUi(
                id = "orbit",
                title = "المدار الصامت",
                kind = TvEntryKind.Item,
                subtitle = "٢٠١٦",
                hasArtwork = true,
                posterPath = "/preview/orbit.png"
            )
        )
    }

    private fun rtlBrowseEntries(): List<TvEntryUi> {
        val longArabicTitle = "وصول إلى ميناء الفنار ".repeat(4).trim()
        return listOf(
            TvEntryUi("e1", TvEntryKind.Item, "وصول", subtitle = "٢٠١٦"),
            TvEntryUi(
                "e2",
                TvEntryKind.Item,
                longArabicTitle,
                subtitle = "٢٠١٦",
                metadata = "١ ساعة ٥٦ دقيقة"
            ),
            TvEntryUi("e3", TvEntryKind.Item, "الفيلم المفقود", subtitle = "٢٠١٦"),
            TvEntryUi("e4", TvEntryKind.Item, "المدار الصامت", subtitle = "٢٠١٦"),
            TvEntryUi("e5", TvEntryKind.Item, "المنارة الأخيرة", subtitle = "٢٠٢١"),
            TvEntryUi(
                "e6",
                TvEntryKind.Show,
                "أضواء الميناء",
                subtitle = "٢٠١٩",
                metadata = "٨ حلقات"
            )
        )
    }

    @Test
    fun `renders populated browse grid previews at 200 percent text`() {
        previewBrowse("browse_short_long_large_text_200.png", 2f)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp")
    fun `renders populated rtl home shelf preview at large text`() {
        previewHome("home_short_long_rtl_large_text.png", 1.5f, rtl = true)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp")
    fun `renders populated rtl home shelf preview at 200 percent text`() {
        previewHome("home_short_long_rtl_large_text_200.png", 2f, rtl = true)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp")
    fun `renders populated rtl browse grid preview at large text`() {
        previewBrowse("browse_short_long_rtl_large_text.png", 1.5f, rtl = true)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp")
    fun `renders populated rtl browse grid preview at 200 percent text`() {
        previewBrowse("browse_short_long_rtl_large_text_200.png", 2f, rtl = true)
    }
}
