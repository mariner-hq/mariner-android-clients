package blue.mariner.mariner.home

import android.content.Context
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import blue.mariner.mariner.R
import blue.mariner.mariner.account.AccountUiState
import blue.mariner.mariner.account.AvatarCatalog
import blue.mariner.mariner.core.api.ArtworkFetchResult
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerImageResult
import blue.mariner.mariner.discovery.DiscoveryEntryUi
import blue.mariner.mariner.discovery.SearchResultState
import blue.mariner.mariner.discovery.SearchUiState
import java.io.File
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

internal data class ExpectedArtwork(
    val path: String,
    val rendition: MarinerImageRendition = MarinerImageRendition.Card
)

/**
 * Deterministic, fail-closed artwork barrier for visual preview tests. Each
 * expected visible artwork path must be requested by the composed UI, finish
 * decoding and be cached for that exact rendition before the preview captures.
 * The barrier never issues requests of its own: it awaits the UI-owned load so
 * missing or wrong-rendition renders fail closed. Expected paths are scoped to
 * what is currently visible so lazily prefetched or disposed work never blocks
 * or weakens checks.
 */
internal class PreviewArtworkBarrier(
    private val loader: MarinerImageLoader = MarinerImageLoader.Shared,
    private val photos: List<ByteArray> = localValidationPhotos()
) {
    private val requested = CopyOnWriteArrayList<String>()

    fun configure(namespace: String): PreviewArtworkBarrier {
        loader.configure(namespace) { path, _ ->
            requested += path
            val photo = if (photos.isEmpty()) {
                null
            } else {
                photos[Math.floorMod(path.hashCode(), photos.size)]
            }
            if (photo != null) {
                ArtworkFetchResult.Success(photo, "image/jpeg")
            } else {
                ArtworkFetchResult.Success(SyntheticMediaArt.png(path), "image/png")
            }
        }
        return this
    }

    fun awaitVisibleHomeArtwork(composeRule: ComposeContentTestRule, state: HomeUiState) {
        awaitVisibleArtwork(composeRule, visibleHomeArtwork(composeRule, state))
    }

    fun awaitVisibleArtwork(composeRule: ComposeContentTestRule, expected: List<ExpectedArtwork>) {
        val distinctExpected = expected.distinct()
        composeRule.waitForIdle()
        distinctExpected.forEach { artwork ->
            if (loader.cachedImage(artwork.path, artwork.rendition) != null) {
                assertTrue(
                    "Expected visible artwork ${artwork.path} was never requested by UI",
                    requested.contains(artwork.path)
                )
            } else {
                awaitCachedRendition(composeRule, artwork)
            }
        }
        composeRule.waitForIdle()
    }

    private fun awaitCachedRendition(
        composeRule: ComposeContentTestRule,
        artwork: ExpectedArtwork
    ) {
        try {
            composeRule.waitUntil(ARTWORK_TIMEOUT_MILLIS) {
                loader.cachedImage(artwork.path, artwork.rendition) != null
            }
        } catch (_: ComposeTimeoutException) {
            val cachedRenditions = MarinerImageRendition.entries
                .filter { loader.cachedImage(artwork.path, it) != null }
                .map { it.name }
            assertTrue(
                "Expected visible artwork ${artwork.path} (${artwork.rendition.name}) " +
                    "was not requested and rendered by UI; requested=${requested.toList()} " +
                    "cachedRenditions=$cachedRenditions",
                false
            )
        }
    }

    private companion object {
        const val ARTWORK_TIMEOUT_MILLIS = 8_000L
        val LOCAL_PHOTO_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")
        const val PREVIEW_ART_COUNT = 12

        /** Reads local-only validation photos when present; previews never fetch the network. */
        fun localValidationPhotos(): List<ByteArray> {
            val directory = File(
                System.getProperty("user.home").orEmpty(),
                ".local/state/mariner-android-rc/validation/visual-reference"
            )
            if (!directory.isDirectory) return emptyList()
            val files = directory.listFiles { file ->
                file.isFile &&
                    file.extension.lowercase(Locale.ROOT) in LOCAL_PHOTO_EXTENSIONS
            }?.sortedBy { it.name }.orEmpty()
            return files.mapNotNull { file ->
                runCatching { file.readBytes() }.getOrNull()
            }.take(PREVIEW_ART_COUNT)
        }
    }
}

/**
 * Derives the artwork paths currently visible in Home from its composed
 * semantics nodes and bounds. Prefetched or disposed lazy rows are excluded,
 * and only cards intersecting the Home feed viewport are required.
 */
internal fun visibleHomeArtwork(
    composeRule: ComposeContentTestRule,
    state: HomeUiState
): List<ExpectedArtwork> {
    val content = (state.state as? HomeState.Loaded)?.content ?: return emptyList()
    composeRule.waitForIdle()
    val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
    val viewport = runCatching {
        composeRule.onNodeWithTag("home-feed").fetchSemanticsNode().boundsInRoot
    }.getOrDefault(root)

    val spotlight = HomeSpotlightSelection.select(content)
    val remaining = HomeSpotlightSelection.remaining(content, spotlight)
    val cardsByTitle = (
        remaining.continueWatching +
            remaining.featured +
            remaining.upNext +
            content.favorites +
            content.recentlyAdded.flatMap { it.entries }
        ).groupBy { it.title }
    val librariesByName = content.libraries.groupBy { it.name }
    val visible = linkedSetOf<ExpectedArtwork>()

    val heroBounds = runCatching {
        composeRule.onNodeWithTag("home-spotlight-backdrop").fetchSemanticsNode().boundsInRoot
    }.getOrNull()
    if (spotlight != null && heroBounds != null && heroBounds.isVisibleIn(viewport)) {
        spotlightArtwork(spotlight.card)?.let(visible::add)
    }
    composeRule.onAllNodesWithTag("home-poster-card").fetchSemanticsNodes().forEach { node ->
        if (!node.boundsInRoot.isVisibleIn(viewport)) return@forEach
        val title = node.textStrings().firstOrNull() ?: return@forEach
        cardsByTitle[title]?.firstNotNullOfOrNull(::posterArtwork)?.let(visible::add)
    }
    composeRule.onAllNodesWithTag("home-wide-card").fetchSemanticsNodes().forEach { node ->
        if (!node.boundsInRoot.isVisibleIn(viewport)) return@forEach
        val title = node.textStrings().firstOrNull() ?: return@forEach
        cardsByTitle[title]?.firstNotNullOfOrNull(::wideArtwork)?.let(visible::add)
    }
    composeRule.onAllNodesWithTag("home-library-cover").fetchSemanticsNodes().forEach { node ->
        if (!node.boundsInRoot.isVisibleIn(viewport)) return@forEach
        val name = node.textStrings().firstOrNull() ?: return@forEach
        librariesByName[name]?.firstNotNullOfOrNull(::libraryArtwork)?.let(visible::add)
    }
    state.partyInvite?.let { invite ->
        val path = invite.posterPath?.trim().orEmpty()
        val visiblePoster = composeRule.onAllNodesWithTag("home-together-art")
            .fetchSemanticsNodes().any { it.boundsInRoot.isVisibleIn(viewport) }
        if (path.isNotEmpty() && visiblePoster) {
            visible += ExpectedArtwork(path, MarinerImageRendition.Card)
        }
    }
    state.partySpotlight?.let { room ->
        val title = room.itemTitle.trim()
        if (title.isNotEmpty()) {
            val titleVisible = composeRule.onAllNodesWithText(
                title,
                useUnmergedTree = true
            ).fetchSemanticsNodes().any { it.boundsInRoot.isVisibleIn(viewport) }
            if (titleVisible) {
                val path = room.posterUrl.trim()
                if (path.isNotEmpty()) visible += ExpectedArtwork(path, MarinerImageRendition.Card)
            }
        }
    }
    return visible.toList()
}

/**
 * Derives the artwork paths currently visible in Search from the composed
 * result cards and person rows. Only nodes intersecting the results viewport
 * are expected, matching the exact path and rendition the UI renders.
 */
internal fun visibleSearchArtwork(
    composeRule: ComposeContentTestRule,
    state: SearchUiState
): List<ExpectedArtwork> {
    val result = state.result as? SearchResultState.Success ?: return emptyList()
    composeRule.waitForIdle()
    val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
    val viewport = runCatching {
        composeRule.onNodeWithTag("search-results").fetchSemanticsNode().boundsInRoot
    }.getOrDefault(root)
    val visible = linkedSetOf<ExpectedArtwork>()
    composeRule.onAllNodesWithTag("search-result-card").fetchSemanticsNodes().forEach { node ->
        if (!node.boundsInRoot.isVisibleIn(viewport)) return@forEach
        val texts = node.textStrings().toSet()
        val entry = result.items.firstOrNull { it.title in texts } ?: return@forEach
        searchEntryArtwork(entry)?.let(visible::add)
    }
    composeRule.onAllNodesWithTag("search-person-row").fetchSemanticsNodes().forEach { node ->
        if (!node.boundsInRoot.isVisibleIn(viewport)) return@forEach
        val texts = node.textStrings().toSet()
        val person = result.people.firstOrNull { it.name in texts } ?: return@forEach
        val path = person.headshotPath?.trim()?.takeIf(String::isNotEmpty) ?: return@forEach
        visible += ExpectedArtwork(path, MarinerImageRendition.Avatar)
    }
    return visible.toList()
}

/**
 * Derives the visible Account profile avatar from its composed semantics and
 * bounds, requiring the exact Avatar rendition the profile card renders.
 */
internal fun visibleAccountArtwork(
    composeRule: ComposeContentTestRule,
    state: AccountUiState,
    context: Context
): List<ExpectedArtwork> {
    val profile = state.profile ?: return emptyList()
    val path = AvatarCatalog.pathFor(profile.avatarKey) ?: return emptyList()
    composeRule.waitForIdle()
    val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
    val description = context.getString(R.string.account_avatarDescription, profile.displayName)
    val visible = composeRule.onAllNodesWithContentDescription(
        description,
        useUnmergedTree = true
    ).fetchSemanticsNodes().any { it.boundsInRoot.isVisibleIn(root) }
    return if (visible) listOf(ExpectedArtwork(path, MarinerImageRendition.Avatar)) else emptyList()
}

private fun Rect.isVisibleIn(viewport: Rect): Boolean = width > 0.5f &&
    height > 0.5f &&
    right > viewport.left + 0.5f &&
    left < viewport.right - 0.5f &&
    bottom > viewport.top + 0.5f &&
    top < viewport.bottom - 0.5f

private fun searchEntryArtwork(entry: DiscoveryEntryUi): ExpectedArtwork? {
    val posterPath = entry.posterPath?.trim()?.takeIf(String::isNotEmpty)
    val backdropPath = entry.backdropPath?.trim()?.takeIf(String::isNotEmpty)
    val path = posterPath ?: backdropPath ?: return null
    return ExpectedArtwork(
        path,
        if (posterPath != null) MarinerImageRendition.Card else MarinerImageRendition.Backdrop
    )
}

private fun SemanticsNode.textStrings(): List<String> {
    val direct = config.getOrNull(SemanticsProperties.Text)
        ?.map { it.text }
        .orEmpty()
    if (direct.isNotEmpty()) return direct
    return children.flatMap { it.textStrings() }
}

private fun spotlightArtwork(card: HomeCard): ExpectedArtwork? = cardArtwork(
    path = card.backdropPath ?: card.posterPath,
    backdropRendition = card.backdropPath != null
)

private fun wideArtwork(card: HomeCard): ExpectedArtwork? = cardArtwork(
    path = card.backdropPath ?: card.posterPath,
    backdropRendition = card.backdropPath != null
)

private fun posterArtwork(card: HomeCard): ExpectedArtwork? {
    val usePortrait = card.posterPath != null || card.backdropPath == null
    return cardArtwork(
        path = if (usePortrait) card.posterPath ?: card.backdropPath else card.backdropPath,
        backdropRendition = !usePortrait
    )
}

private fun libraryArtwork(library: HomeLibraryUi): ExpectedArtwork? = cardArtwork(
    path = library.coverPath,
    backdropRendition = library.coverPath != null
)

private fun cardArtwork(path: String?, backdropRendition: Boolean): ExpectedArtwork? {
    val normalized = path?.trim().orEmpty()
    if (normalized.isEmpty()) return null
    return ExpectedArtwork(
        normalized,
        if (backdropRendition) MarinerImageRendition.Backdrop else MarinerImageRendition.Card
    )
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PreviewArtworkBarrierTest {
    @Test
    fun `barrier fetches deterministic synthetic artwork without local photos`() = runBlocking {
        val loader = MarinerImageLoader()
        PreviewArtworkBarrier(loader, photos = emptyList()).configure("barrier-test")
        val result = loader.load(
            "/preview/backdrop-harbor.png",
            MarinerImageRendition.Backdrop
        )
        assertTrue(result is MarinerImageResult.Success)
    }
}
