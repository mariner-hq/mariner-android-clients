package blue.mariner.mariner.discovery

import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.home.SyntheticMediaArt
import blue.mariner.mariner.visual.captureContent
import blue.mariner.mariner.visual.waitForArtwork
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertEquals

internal abstract class BrowsePreviewFixture : BrowseGeometryFixture() {
    private val sharedLoader = MarinerImageLoader.Shared

    @After
    fun resetArtwork() {
        sharedLoader.setFetcher(null)
        sharedLoader.setNamespace(null)
        sharedLoader.clear()
    }

    protected fun previewState(
        arabic: Boolean = false,
        longTitles: Boolean = false,
        missingArt: Boolean = false,
        query: DiscoveryQueryUi = DiscoveryQueryUi()
    ): BrowseUiState = browseState(
        entries = previewEntries(longTitles, missingArt, arabic),
        libraryTitle = if (arabic) "أفلام المرفأ" else "Harbor Films",
        total = 128,
        hasMore = true,
        query = query
    )

    protected fun capture(
        name: String,
        minDistinctColors: Int = 16,
        state: BrowseUiState = previewState(),
        rtl: Boolean = false,
        fontScale: Float = 1f,
        artwork: Boolean = true,
        scrollTo: String? = null,
        checkNormal: Boolean = false
    ): Bitmap {
        val requested = if (artwork) sharedLoader.recordBrowseArtwork() else null
        setBrowseInShell(state = { state }, rtl = rtl, fontScale = fontScale)
        val entries = (state.state as BrowseState.Loaded).entries
        if (requested != null) waitForPosters(requested, entries)
        if (scrollTo != null) {
            scrollToTitle(scrollTo, state.query.layout)
            if (requested != null) {
                waitForPosters(requested, entries, entries.single { it.title == scrollTo })
            }
        }
        if (checkNormal) {
            composeRule.onNodeWithTag("browse-refresh-feedback").assertDoesNotExist()
            composeRule.onNodeWithTag("browse-load-more-error").assertDoesNotExist()
        }
        val image = composeRule.captureContent(
            File("build/outputs/browse-previews", name),
            minDistinctColors
        )
        val header = composeRule.onNodeWithTag("browse-header").visibleBounds()
        assertEquals("$name status inset", rootBounds().top + 24f * density, header.top, 1f)
        return image
    }

    private fun waitForPosters(
        requested: List<String>,
        entries: List<DiscoveryEntryUi>,
        destination: DiscoveryEntryUi? = null
    ) {
        val byLabel = entries.associateBy {
            context.getString(R.string.browse_openDescription, it.title)
        }
        val visible = composeRule.onAllNodesWithTag("browse-entry-artwork", useUnmergedTree = true)
            .fetchSemanticsNodes()
            .filter { !it.boundsInRoot.isEmpty }
            .map { artwork ->
                val label = requireNotNull(artwork.parent).config[SemanticsActions.OnClick].label
                byLabel.getValue(requireNotNull(label))
            }
        check(visible.isNotEmpty()) { "Expected visible Browse artwork" }
        // Check the whole initial request set. After scrolling, intermediate rows
        // can be cancelled, so only require the destination and visible neighbors.
        val paths = visible.map { requireNotNull(it.posterPath) }.toMutableSet()
        if (destination == null) {
            paths.addAll(requested)
        } else {
            paths.add(requireNotNull(destination.posterPath))
        }
        composeRule.waitForArtwork(requested, paths.map { it to MarinerImageRendition.Card })
    }

    private fun previewEntries(
        longTitles: Boolean = false,
        missingArt: Boolean = false,
        arabic: Boolean = false
    ): List<DiscoveryEntryUi> {
        val scenes = listOf(
            "harbor",
            "city",
            "alpine",
            "forest",
            "desert",
            "ocean",
            "aurora",
            "harbor-night",
            "city-night",
            "alpine-dusk",
            "forest-trail",
            "desert-mist"
        )
        val englishTitles = listOf(
            if (longTitles) LONG_BROWSE_TITLE else "Arrival",
            if (longTitles) {
                "Live Performances from the Old Port Concert Hall and Guest Ensembles"
            } else {
                "Night Series"
            },
            "The Last Lighthouse",
            "Harbor Lights",
            "Desert Crossing",
            "Ocean Signal",
            "Aurora Line"
        ) + (8..12).map { "Harbor Film $it" }
        val arabicTitles = listOf(
            if (longTitles) LONG_ARABIC_BROWSE_TITLE else "أفلام الميناء",
            "مسلسلات الليل",
            "المنارة الأخيرة",
            "أضواء المرفأ",
            "عبور الصحراء",
            "إشارة المحيط",
            "خط الشفق"
        ) + (8..12).map { index -> "فيلم الميناء $index" }
        return scenes.mapIndexed { index, scene ->
            val art = if (missingArt) null else "/preview/poster-${index + 1}-$scene.png"
            DiscoveryEntryUi(
                id = "entry-${index + 1}",
                kind = if (index % 3 == 1) DiscoveryEntryKind.Show else DiscoveryEntryKind.Item,
                title = if (arabic) arabicTitles[index] else englishTitles[index],
                subtitle = if (arabic) "2023" else "2021",
                metadata = when {
                    arabic -> "8 حلقات"
                    index % 3 == 1 -> "8 episodes"
                    else -> null
                },
                hasArtwork = !missingArt,
                posterPath = art,
                backdropPath = art
            )
        }
    }
}

internal fun MarinerImageLoader.recordBrowseArtwork(): List<String> {
    val photos = localPhotoFixtures()
    val requested = CopyOnWriteArrayList<String>()
    configure("browse-preview") { path, _ ->
        requested += path
        val index = posterArtIndex(path)
        val photo = index?.let(photos::getOrNull)
        if (photo != null) {
            ArtworkFetchResult.Success(photo, "image/jpeg")
        } else {
            val variation = "-".repeat((index ?: 0) + 1)
            ArtworkFetchResult.Success(
                SyntheticMediaArt.png(path + variation),
                "image/png"
            )
        }
    }
    return requested
}

/** Reads local-only validation photos when present; previews never fetch the network. */
private fun localPhotoFixtures(): List<ByteArray> {
    val directory = File(
        System.getProperty("user.home").orEmpty(),
        ".local/state/mariner-android-rc/validation/visual-reference"
    )
    if (!directory.isDirectory) return emptyList()
    val files = directory.listFiles { file ->
        file.isFile && file.extension.lowercase() in LOCAL_PHOTO_EXTENSIONS
    }?.sortedBy { it.name }.orEmpty()
    return files.mapNotNull { file ->
        runCatching { file.readBytes() }.getOrNull()
    }.take(PREVIEW_ART_COUNT)
}

private fun posterArtIndex(path: String): Int? =
    POSTER_ART_INDEX.find(path)?.groupValues?.getOrNull(1)?.toIntOrNull()?.minus(1)

private const val PREVIEW_ART_COUNT = 12
private val LOCAL_PHOTO_EXTENSIONS = setOf("jpg", "jpeg", "png")
private val POSTER_ART_INDEX = Regex("poster-(\\d+)-")
