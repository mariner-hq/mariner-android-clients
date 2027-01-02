package blue.mariner.mariner.tv

import androidx.activity.ComponentDialog
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.LayoutDirection
import blue.mariner.mariner.core.api.ItemDetail
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.PaginatedMediaItems
import blue.mariner.mariner.core.api.PlaybackSnapshotItem
import blue.mariner.mariner.core.api.PlaybackSnapshotsResponse
import blue.mariner.mariner.core.api.PlaybackStateResponse
import blue.mariner.mariner.core.api.PlaybackSyncResponse
import blue.mariner.mariner.core.api.Season
import blue.mariner.mariner.core.api.SeasonDetail
import blue.mariner.mariner.core.api.ShowDetail
import blue.mariner.mariner.core.api.ShowMetadata
import blue.mariner.mariner.core.api.ShowReference
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.playback.EpisodeNavigationGateway
import blue.mariner.mariner.tv.playback.TvEpisodeNavigation
import blue.mariner.mariner.tv.playback.TvPlaybackScreen
import blue.mariner.mariner.tv.playback.TvPlaybackUiPhase
import blue.mariner.mariner.tv.playback.TvPlaybackUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp")
class TvEpisodeBrowserTest {
    @get:Rule
    val rule = createComposeRule()

    private var phase by mutableStateOf<TvPlaybackUiPhase>(TvPlaybackUiPhase.Ready)
    private val played = mutableListOf<Pair<String, String>>()
    private val batches = mutableListOf<List<String>>()
    private var failPage = false
    private var failHistory = false
    private var nextCalls = 0
    private var failNext = false
    private val current = ItemDetail("now", "lib", "Pilot", seasonId = "s1", episodeNumber = 2)
    private val first = Season("s1", "show", 1)
    private val gateway = object : EpisodeNavigationGateway {
        override val viewerId = "viewer"
        override suspend fun item(id: String) = current
        override suspend fun previousEpisode(id: String) = current.copy(id = "prev", title = "Old")
        override suspend fun nextUp(id: String): ItemDetail {
            nextCalls++
            if (failNext) throw MarinerError.Server(500)
            return current.copy(id = "next", title = "New", episodeNumber = 3)
        }

        override suspend fun season(id: String) = SeasonDetail(first, ShowReference("show", "Show"))
        override suspend fun show(id: String) = ShowDetail(
            ShowMetadata("show", "lib", "Show"),
            listOf(first, Season("s2", "show", 2))
        )

        override suspend fun seasonItems(id: String, offset: Int, limit: Int): PaginatedMediaItems {
            if (failPage) throw MarinerError.Server(500)
            val rows = when {
                id == "s2" -> listOf(MediaItem("other", "Other", episodeNumber = 1))
                offset == 0 -> listOf(
                    MediaItem("prev", "Old", episodeNumber = 1),
                    MediaItem("now", "Pilot", episodeNumber = 2)
                )
                else -> listOf(MediaItem("next", "New", episodeNumber = 3))
            }
            return PaginatedMediaItems(rows, if (id == "s2") 1 else 3, offset.toLong())
        }

        override suspend fun playbackSnapshots(ids: List<String>): PlaybackSnapshotsResponse {
            batches.add(ids)
            if (failHistory) throw MarinerError.Server(500)
            return PlaybackSnapshotsResponse(
                1,
                ids.map {
                    val saved = PlaybackStateResponse(it, 25.0, 100.0, it == "prev", 1)
                    val snapshot = PlaybackSyncResponse(1, viewerId, 1, saved, "current", true)
                    PlaybackSnapshotItem(it, snapshot)
                }
            )
        }
    }

    private fun player(direction: LayoutDirection = LayoutDirection.Ltr) {
        rule.setContent {
            val scope = rememberCoroutineScope()
            val holder = remember {
                TvEpisodeNavigation(scope, gateway, "now", { true }) { error("Expired") }
            }
            MarinerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    TvPlaybackScreen(
                        TvPlaybackUiState("now", "Pilot", phase),
                        onClose = { error("Unexpected close") },
                        onRetry = {},
                        onReplay = {},
                        onTogglePlayPause = { error("Unexpected pause") },
                        onSeek = { error("Unexpected seek") },
                        episodes = holder,
                        onEpisode = { id, title -> played.add(id to title) }
                    )
                }
            }
        }
    }

    @Test
    fun `remote opens current episode and Back restores Episodes in RTL`() {
        player(LayoutDirection.Rtl)
        rule.pressFocused(Key.DirectionUp)
        val episodes = rule.onNodeWithText("Episodes")
        episodes.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        rule.onNodeWithText("Current episode", substring = true).assertIsFocused()
        rule.onNodeWithText("25% watched", substring = true).assertExists()
        assertEquals(listOf(listOf("prev", "now")), batches)
        val dialog = checkNotNull(ShadowDialog.getLatestDialog() as? ComponentDialog)
        rule.runOnUiThread { dialog.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        episodes.assertIsFocused()
        assertEquals(emptyList<Pair<String, String>>(), played)
    }

    @Test
    fun `failed page and batch retry then paging focuses the newly loaded episode`() {
        failPage = true
        failHistory = true
        player()
        rule.onNodeWithText("Episodes").performClick()
        rule.onNodeWithText("Retry loading episodes").assertExists()
        failPage = false
        rule.onNodeWithText("Retry loading episodes").performClick()
        rule.onNodeWithText("Retry loading watch progress").assertExists()
        failHistory = false
        rule.onNodeWithText("Retry loading watch progress").performClick()
        rule.onNodeWithText("Watched", substring = true).assertExists()
        rule.onNodeWithText("Load more").performClick()
        rule.onNodeWithText("New", substring = true).assertIsFocused()
        assertEquals(3, batches.size)
        rule.onNodeWithText("Season 2").performClick()
        rule.onNodeWithText("Other", substring = true).performClick()
        assertEquals(listOf("other" to "Other"), played)
    }

    @Test
    fun `ended playback offers the resolved next title once and waits for selection`() {
        player()
        rule.onNodeWithText("Next episode").assertExists()
        rule.runOnIdle { phase = TvPlaybackUiPhase.Ended }
        val offer = rule.onNodeWithText("Up next: Episode 3 · New")
        offer.assertExists()
        assertEquals(1, nextCalls)
        assertEquals(emptyList<Pair<String, String>>(), played)
        rule.pressFocused(Key.DirectionDown)
        offer.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(listOf("next" to "New"), played)
    }

    @Test
    fun `retry next returns remote focus without launching until selected`() {
        failNext = true
        player()
        val retry = rule.onNodeWithText("Next episode · Try again")
        retry.assertExists()
        failNext = false
        retry.performClick()
        rule.onNodeWithText("Episodes").assertIsFocused()
        assertEquals(2, nextCalls)
        assertEquals(emptyList<Pair<String, String>>(), played)
        rule.pressFocused(Key.DirectionRight)
        rule.onNodeWithText("Next episode").assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(listOf("next" to "New"), played)
    }

    @Test
    fun `previous uses its resolved title`() {
        player()
        rule.onNodeWithText("Previous episode").performClick()
        assertEquals(listOf("prev" to "Old"), played)
    }
}
