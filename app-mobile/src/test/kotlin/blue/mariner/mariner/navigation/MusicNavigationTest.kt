package blue.mariner.mariner.navigation

import androidx.lifecycle.SavedStateHandle
import blue.mariner.mariner.core.playback.MusicQueue
import blue.mariner.mariner.core.playback.MusicTrack
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.FakeSessionGateway
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MusicNavigationTest {
    @get:Rule
    val main = MainDispatcherRule()

    @Test
    fun `duplicate transitions retire old players and cold restore or Back returns to Browse`() {
        val handle = SavedStateHandle()
        val session = FakeSessionGateway()
        val nav = DiscoveryNavigationViewModel(session, handle)
        val browse = DiscoveryDestination.Browse("lib", "Music", "music")
        val track = MusicTrack("id", "Song")
        val queue = requireNotNull(MusicQueue.start(listOf(track, track, track), 0))
        val player = queue.destination()
        nav.navigate(browse)
        nav.navigate(player)
        nav.changeTrack(player, requireNotNull(queue.next()), play = false)
        val second = nav.uiState.value.current as DiscoveryDestination.Playback
        assertNotEquals(player.key, second.key)
        assertFalse(second.startPlaying)
        nav.changeTrack(player, requireNotNull(queue.select(2)), play = true)
        assertSame(second, nav.uiState.value.current)
        assertEquals(browse, DiscoveryNavigationViewModel(session, handle).uiState.value.current)
        nav.back()
        nav.changeTrack(second, queue, play = true)
        assertSame(browse, nav.uiState.value.current)
    }

    @Test
    fun `sign out fences a pending end`() = runTest {
        val session = FakeSessionGateway()
        val nav = DiscoveryNavigationViewModel(session, SavedStateHandle())
        val queue = requireNotNull(MusicQueue.start(List(2) { MusicTrack("$it", "Song") }, 0))
        val player = queue.destination()
        nav.navigate(player)
        session.signOut()
        nav.changeTrack(player, requireNotNull(queue.next()), play = true)
        assertEquals(DiscoveryDestination.Home, nav.uiState.value.current)
    }
}
