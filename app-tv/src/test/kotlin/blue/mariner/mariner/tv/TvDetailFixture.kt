package blue.mariner.mariner.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import blue.mariner.mariner.core.api.CastMember
import blue.mariner.mariner.core.api.CrewMember
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.tv.discovery.TvItemDetailScreen
import blue.mariner.mariner.tv.discovery.TvItemDetailState
import blue.mariner.mariner.tv.discovery.TvSeasonDetailScreen
import blue.mariner.mariner.tv.discovery.TvSeasonDetailState
import blue.mariner.mariner.tv.discovery.TvShowDetailScreen
import blue.mariner.mariner.tv.discovery.TvShowDetailState
import blue.mariner.mariner.tv.navigation.TvNavigationShell
import blue.mariner.mariner.tv.navigation.TvPrimaryDestination

internal fun detailMovieWithCredits() = sampleTvItemDetail().copy(
    cast = listOf(
        CastMember(
            id = "cast-1",
            personId = "p1",
            name = "Amy Adams",
            characterName = "Louise Banks"
        ),
        CastMember(
            id = "cast-2",
            personId = "p2",
            name = "Jeremy Renner",
            characterName = "Ian Donnelly"
        ),
        CastMember(
            id = "cast-3",
            personId = "p3",
            name = "Forest Whitaker",
            characterName = "Colonel Weber"
        )
    ),
    crew = listOf(
        CrewMember(id = "crew-1", personId = "p4", name = "Denis Villeneuve", job = "Director"),
        CrewMember(id = "crew-2", personId = "p5", name = "Eric Heisserer", job = "Screenplay")
    )
)

@Composable
internal fun DetailTestScreen(state: TvItemDetailState) {
    TvItemDetailScreen(state, onBack = {}, onRetry = {}, onPlay = { _, _ -> })
}

@Composable
internal fun DetailTestScreen(state: TvShowDetailState) {
    TvShowDetailScreen(state, onBack = {}, onRetry = {}, onOpenSeason = {})
}

@Composable
internal fun DetailTestScreen(state: TvSeasonDetailState) {
    TvSeasonDetailScreen(
        state,
        onBack = {},
        onRetry = {},
        onRetryEpisodes = {},
        onLoadMore = {},
        onOpenEpisode = {}
    )
}

/** Leave composition entirely so returning must recover the saved row identity. */
@Composable
internal fun RestorableDetail(
    visible: Boolean,
    key: String,
    placeholder: String,
    content: @Composable () -> Unit
) {
    val holder = rememberSaveableStateHolder()
    if (visible) {
        holder.SaveableStateProvider(key, content)
    } else {
        Text(placeholder)
    }
}

internal fun ComposeContentTestRule.setDetailShell(
    rtl: Boolean = false,
    remote: Boolean = false,
    content: @Composable () -> Unit
) {
    setContent {
        MarinerTheme {
            val frame = if (remote) Modifier else Modifier.fillMaxSize()
            Box(frame.background(MarinerPalette.Background)) {
                val shell: @Composable () -> Unit = {
                    TvTestDirection(rtl) {
                        TvNavigationShell(
                            selected = TvPrimaryDestination.Home,
                            showRail = true,
                            onSelectTab = {}
                        ) { content() }
                    }
                }
                if (remote) {
                    CompositionLocalProvider(
                        LocalInputModeManager provides TvRemoteInputMode,
                        content = shell
                    )
                } else {
                    shell()
                }
            }
        }
    }
    waitForIdle()
}
