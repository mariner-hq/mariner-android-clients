package blue.mariner.mariner.tv

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.home.TV_HOME_PLAY_TEST_TAG
import blue.mariner.mariner.tv.home.TvHomeMapper
import blue.mariner.mariner.tv.home.TvHomeRoute
import blue.mariner.mariner.tv.home.TvHomeState
import blue.mariner.mariner.tv.home.TvHomeViewModel
import blue.mariner.mariner.tv.playback.TvPlaybackChanges
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w1280dp-h720dp")
class TvHomeRouteTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val gateway = FakeTvGateway()
    private val session = FakeTvSessionGateway()
    private val changes = TvPlaybackChanges()
    private val visible = mutableStateOf(true)
    private val home by lazy {
        TvHomeViewModel(
            gateway,
            session,
            TvHomeMapper(context, TvDiscoveryMapper(context)),
            TvErrorMessages(context),
            context,
            changes
        )
    }

    private fun showRetainedHome() {
        val viewModel = home
        composeRule.setContent {
            MarinerTheme {
                val holder = rememberSaveableStateHolder()
                if (visible.value) {
                    holder.SaveableStateProvider("home") {
                        TvHomeRoute({}, {}, viewModel = viewModel)
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun setHomeVisible(show: Boolean) {
        composeRule.runOnIdle { visible.value = show }
        composeRule.waitForIdle()
    }

    @Test
    fun `return before final save updates retained Home once and keeps Resume focused`() = runTest {
        val engine = FakeTvPlaybackEngine()
        val player = createTvPlaybackViewModel(context, gateway, session, engine, changes = changes)
        showRetainedHome()
        setHomeVisible(false)
        val save = CompletableDeferred<Unit>()
        gateway.updateHandler = { id, request ->
            save.await()
            val feed = sampleTvHome()
            val movie = feed.continueWatching.single().copy(
                positionSeconds = request.positionSeconds
            )
            gateway.homeHandler = { feed.copy(continueWatching = listOf(movie)) }
            sampleTvPlaybackState(id, request.positionSeconds)
        }
        player.loadAndAwaitPrepare(engine, "Continue Movie", "item-c1")
        player.emitReadyAndAwaitState(engine)
        engine.positionMs = 52_000
        player.close()
        setHomeVisible(true)
        assertEquals(1, gateway.homeCalls.size)
        save.complete(Unit)
        composeRule.waitForIdle()
        assertEquals(52.0, gateway.updateRequests.single().second.positionSeconds, 0.001)
        val loaded = home.uiState.value.state as TvHomeState.Loaded
        assertEquals(0.52f, loaded.content.spotlight?.progress ?: 0f, 0.001f)
        assertEquals(2, gateway.homeCalls.size)
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).assertIsFocused()
    }

    @Test
    fun `nested return consumes hidden saves once without losing the saved shelf card`() {
        val feed = sampleTvHome().copy(
            featured = listOf(sampleTvShowEntry("other", "Other Show"), sampleTvShowEntry())
        )
        gateway.homeHandler = { feed }
        showRetainedHome()
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).performKeyInput {
            pressKey(Key.DirectionDown)
        }
        composeRule.onNodeWithText("Other Show").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.onNodeWithText("The Show").assertIsFocused()
        setHomeVisible(false)
        val movie = feed.continueWatching.single().copy(positionSeconds = 61.0)
        gateway.homeHandler = { feed.copy(continueWatching = listOf(movie)) }
        repeat(2) { changes.publish(checkNotNull(session.currentSignOutFence())) }
        assertEquals(1, gateway.homeCalls.size)
        setHomeVisible(true)
        composeRule.onNodeWithText("The Show").assertIsFocused()
        assertEquals(2, gateway.homeCalls.size)
        setHomeVisible(false)
        setHomeVisible(true)
        composeRule.onNodeWithText("The Show").assertIsFocused()
        assertEquals(2, gateway.homeCalls.size)
    }

    @Test
    fun `change during refresh waits for one trailing request and ignores old sessions`() {
        showRetainedHome()
        val account = checkNotNull(session.currentSignOutFence())
        val pending = CompletableDeferred<Unit>()
        gateway.homeHandler = {
            pending.await()
            sampleTvHome()
        }
        home.refresh()
        repeat(2) { changes.publish(account) }
        composeRule.waitForIdle()
        assertEquals(2, gateway.homeCalls.size)
        pending.complete(Unit)
        composeRule.waitForIdle()
        assertEquals(3, gateway.homeCalls.size)
        changes.publish(account.copy(generation = account.generation + 1))
        composeRule.waitForIdle()
        assertEquals(3, gateway.homeCalls.size)
    }

    @Test
    fun `home route forwards hero play and detail actions`() {
        val plays = mutableListOf<Pair<String, String>>()
        val openedItems = mutableListOf<String>()
        val viewModel = home
        composeRule.setContent {
            MarinerTheme {
                TvHomeRoute(
                    onOpenItem = { openedItems += it },
                    onOpenShow = {},
                    onPlay = { id, title -> plays += id to title },
                    viewModel = viewModel
                )
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(context.getString(R.string.tvHome_resume))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag(TV_HOME_PLAY_TEST_TAG).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("item-c1" to "Continue Movie"), plays)
        assertEquals(emptyList<String>(), openedItems)
    }
}
