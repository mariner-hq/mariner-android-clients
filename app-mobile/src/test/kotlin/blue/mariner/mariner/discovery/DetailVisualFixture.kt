package blue.mariner.mariner.discovery

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.design.MarinerImageRendition
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.navigation.DiscoveryDestination
import blue.mariner.mariner.navigation.DiscoveryNavigationState
import blue.mariner.mariner.navigation.DiscoveryShell
import blue.mariner.mariner.navigation.PrimaryDestination
import blue.mariner.mariner.visual.applyInsets
import blue.mariner.mariner.visual.captureArtwork
import blue.mariner.mariner.visual.recordArtwork
import blue.mariner.mariner.visual.waitForArtwork
import java.io.File
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule

internal fun detailStack(vararg destinations: DiscoveryDestination) = DiscoveryNavigationState(
    selected = PrimaryDestination.Home,
    tabStacks = mapOf(PrimaryDestination.Home to listOf(DiscoveryDestination.Home, *destinations))
)

internal abstract class DetailVisualFixture {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    protected val context: Context = ApplicationProvider.getApplicationContext()
    protected val mapper = DiscoveryContentMapper(context)
    protected val density = context.resources.displayMetrics.density

    protected fun rootBounds() = composeRule.onRoot().fetchSemanticsNode().boundsInRoot

    protected fun SemanticsNodeInteraction.visibleBounds() =
        assertIsDisplayed().fetchSemanticsNode().boundsInRoot

    protected fun SemanticsNodeInteraction.targetBounds() = assertIsDisplayed()
        .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        .fetchSemanticsNode().boundsInRoot

    protected fun renderDetail(
        fontScale: Float,
        rtl: Boolean,
        shell: DiscoveryNavigationState? = null,
        preview: Boolean = false,
        screen: @Composable () -> Unit
    ) {
        composeRule.setContent {
            val current = LocalDensity.current
            val scaled = if (fontScale == 1f) current else Density(current.density, fontScale)
            CompositionLocalProvider(LocalDensity provides scaled) {
                MarinerTheme {
                    val direction = if (rtl) LayoutDirection.Rtl else LocalLayoutDirection.current
                    CompositionLocalProvider(LocalLayoutDirection provides direction) {
                        if (shell == null) {
                            screen()
                        } else {
                            val box = Modifier.fillMaxSize()
                            Box(if (preview) box.background(MarinerPalette.Background) else box) {
                                DiscoveryShell(state = shell, onSelectTab = {}) { screen() }
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        if (shell != null) composeRule.applyInsets()
    }

    @Composable
    protected fun ItemWithActions(
        detail: ItemDetailUi,
        onBack: () -> Unit = {},
        onPlay: (String, String) -> Unit = { _, _ -> }
    ) {
        ItemDetailScreen(
            state = ItemDetailUiState(ItemDetailState.Loaded(detail)),
            onBack = onBack,
            onRetry = {},
            onPlay = onPlay,
            onDownload = { _, _ -> },
            onSubtitles = { _, _ -> },
            onStartParty = { _, _ -> },
            onJoinParty = { _, _ -> },
            onToggleFavorite = {},
            onAddToCollection = { _, _ -> }
        )
    }
}

internal abstract class DetailPreviewFixture(
    private val namespace: String,
    private val shell: DiscoveryNavigationState
) : DetailVisualFixture() {
    protected val sharedLoader = MarinerImageLoader.Shared

    @After
    fun reset() {
        sharedLoader.setFetcher(null)
        sharedLoader.setNamespace(null)
        sharedLoader.clear()
        MarinerThemeRuntime.reset()
    }

    protected fun preview(fontScale: Float, rtl: Boolean, screen: @Composable () -> Unit) =
        renderDetail(fontScale, rtl, shell, preview = true, screen = screen)

    protected fun configureArtwork() = sharedLoader.recordArtwork(namespace)

    protected fun waitForHero(requested: List<String>, poster: String? = null) {
        composeRule.waitForArtwork(
            requested,
            buildList {
                add("/preview/backdrop-aurora.png" to MarinerImageRendition.Backdrop)
                if (poster != null) add(poster to MarinerImageRendition.Card)
            }
        )
    }

    protected fun assertCompactRow(tag: String, title: String, artworkTag: String) {
        val root = rootBounds()
        val statusBottom = root.top + 24f * density
        val navigationTop = root.bottom - 24f * density
        val row = composeRule.onAllNodesWithTag(tag)[0].targetBounds()
        assertTrue(
            "$tag must fit the safe initial viewport: $row",
            row.top >= statusBottom - 1f &&
                row.bottom <= navigationTop + 1f &&
                row.height >= MarinerSpacing.minTouchTarget.value * density - 1f
        )
        val bounds = composeRule.onNodeWithText(title).visibleBounds()
        assertTrue(
            "$tag title must be readable: $bounds",
            bounds.top >= statusBottom - 1f && bounds.bottom <= navigationTop + 1f
        )
        composeRule.onAllNodesWithTag(artworkTag, useUnmergedTree = true)[0].assertIsDisplayed()
    }

    protected fun capturePreview(name: String, minDistinctColors: Int = 10) =
        composeRule.captureArtwork(File("build/outputs/${namespace}s", name), minDistinctColors)
}
