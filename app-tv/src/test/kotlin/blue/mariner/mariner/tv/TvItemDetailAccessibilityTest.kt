package blue.mariner.mariner.tv

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.core.view.ViewCompat
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.discovery.TvItemDetailScreen
import blue.mariner.mariner.tv.discovery.TvItemDetailState
import blue.mariner.mariner.tv.discovery.TvMetadataUi
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp")
class TvItemDetailAccessibilityTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun enableAccessibility() {
        shadowOf(context.packageManager)
            .setSystemFeature(PackageManager.FEATURE_LEANBACK, true)
        val manager = context.getSystemService(AccessibilityManager::class.java)
        val shadow = shadowOf(manager)
        shadow.setEnabled(true)
        shadow.setEnabledAccessibilityServiceList(listOf(AccessibilityServiceInfo()))
    }

    @After
    fun reset() {
        val manager = context.getSystemService(AccessibilityManager::class.java)
        val shadow = shadowOf(manager)
        shadow.setEnabledAccessibilityServiceList(emptyList())
        shadow.setEnabled(false)
        shadowOf(context.packageManager)
            .setSystemFeature(PackageManager.FEATURE_LEANBACK, false)
        MarinerThemeRuntime.reset()
    }

    private fun loadedState(
        missing: Boolean = false,
        title: String = "Arrival",
        overview: String? = "A linguist meets visitors.",
        metadata: List<TvMetadataUi>? = null
    ): TvItemDetailState.Loaded {
        val mapper = TvDiscoveryMapper(context)
        val detail = sampleTvItemDetail(missing = missing).copy(
            title = title,
            overview = overview
        )
        val mapped = mapper.itemDetail(detail)
        return TvItemDetailState.Loaded(
            mapped.copy(metadata = metadata ?: mapped.metadata)
        )
    }

    private fun setDetail(state: TvItemDetailState) {
        composeRule.setContent {
            MarinerTheme {
                TvItemDetailScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onPlay = { _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun platformNodes(): List<PlatformNode> {
        val composeView = findAndroidComposeView(composeRule.activity.window.decorView)
        val delegate = requireNotNull(ViewCompat.getAccessibilityDelegate(composeView))
        val provider = requireNotNull(delegate.getAccessibilityNodeProvider(composeView))
        val nodes = mutableListOf<PlatformNode>()
        val visited = mutableSetOf<Int>()
        fun visit(id: Int) {
            if (!visited.add(id)) return
            val info = provider.createAccessibilityNodeInfo(id)?.unwrap() ?: return
            val bounds = Rect().also(info::getBoundsInScreen)
            nodes += PlatformNode(
                text = info.text?.toString(),
                contentDescription = info.contentDescription?.toString(),
                bounds = bounds,
                className = info.className?.toString(),
                clickable = info.isClickable,
                enabled = info.isEnabled,
                focusable = info.isFocusable,
                focused = info.isFocused
            )
            for (childId in childVirtualIds(info)) visit(childId)
        }
        visit(AccessibilityNodeProvider.HOST_VIEW_ID)
        return nodes
    }

    private fun findAndroidComposeView(root: View): View {
        if (root.javaClass.name.contains("AndroidComposeView")) return root
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) {
                val found = findAndroidComposeView(root.getChildAt(index))
                if (found.javaClass.name.contains("AndroidComposeView")) return found
            }
        }
        return root
    }

    private fun childVirtualIds(node: AccessibilityNodeInfo): List<Int> {
        val field = AccessibilityNodeInfo::class.java.getDeclaredField("mChildNodeIds")
        field.isAccessible = true
        val array = field.get(node) ?: return emptyList()
        val size = array.javaClass.getMethod("size").invoke(array) as Int
        val get = array.javaClass.getMethod("get", Int::class.javaPrimitiveType)
        return (0 until size).map { index ->
            ((get.invoke(array, index) as Long) ushr 32).toInt()
        }
    }

    private fun Rect.containsCenterOf(other: Rect): Boolean {
        val centerX = (other.left + other.right) / 2
        val centerY = (other.top + other.bottom) / 2
        return centerX in left until right && centerY in top until bottom
    }

    private fun assertContentDiscoverable(
        nodes: List<PlatformNode>,
        state: TvItemDetailState.Loaded
    ) {
        val detail = state.detail
        val readingLabel = context.getString(R.string.tvDetail_readingArea)
        val readingNodes = nodes.filter { it.contentDescription == readingLabel }
        assertTrue(readingNodes.isNotEmpty())
        assertTrue(readingNodes.all { it.focusable && !it.clickable })

        assertTrue(nodes.any { it.text == detail.title })
        detail.overview?.let { overview ->
            assertTrue(nodes.any { it.text == context.getString(R.string.tvDetail_overview) })
            assertTrue(nodes.any { it.text == overview })
        }
        for (row in detail.metadata) {
            assertTrue(nodes.any { it.text == row.label })
            assertTrue(nodes.any { it.text == row.value })
        }
        assertTrue(nodes.any { it.text == context.getString(R.string.tvDetail_genres) })
        for (credit in detail.cast + detail.crew) {
            assertTrue(nodes.any { it.text == credit.name })
            credit.role?.let { role -> assertTrue(nodes.any { it.text == role }) }
        }
    }

    @Test
    @Config(qualifiers = "w960dp-h1600dp")
    fun `loaded detail exposes content and actionable play to accessibility`() {
        val state = loadedState()
        setDetail(state)

        val nodes = platformNodes()
        assertContentDiscoverable(nodes, state)

        val playLabel = context.getString(R.string.tvDetail_play)
        val playText = nodes.first { it.text == playLabel }
        val playAction = nodes.first {
            it.clickable &&
                it.enabled &&
                it.focusable &&
                it.bounds.containsCenterOf(playText.bounds)
        }
        assertTrue(
            nodes.any {
                it.className == "android.widget.Button" &&
                    it.bounds.containsCenterOf(playText.bounds)
            }
        )
        assertTrue(playAction.bounds.containsCenterOf(playText.bounds))
    }

    @Test
    @Config(qualifiers = "w960dp-h1600dp")
    fun `missing detail exposes content and focused back while disabling play`() {
        val state = loadedState(missing = true)
        setDetail(state)

        val nodes = platformNodes()
        assertContentDiscoverable(nodes, state)
        val backLabel = context.getString(R.string.tvCommon_back)
        val backText = nodes.first { it.text == backLabel }
        assertTrue(
            nodes.any {
                it.focusable &&
                    it.clickable &&
                    it.focused &&
                    it.bounds.containsCenterOf(backText.bounds)
            }
        )
        val playText = nodes.first { it.text == context.getString(R.string.tvDetail_play) }
        assertTrue(nodes.any { !it.enabled && it.bounds.containsCenterOf(playText.bounds) })
    }

    @Test
    fun `reading focus stays a non action platform node while paging keeps content discoverable`() {
        val state = loadedState(
            overview = "A long overview sentence that wraps across several lines. ".repeat(25)
        )
        setDetail(state)

        composeRule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()

        val nodes = platformNodes()
        val readingLabel = context.getString(R.string.tvDetail_readingArea)
        val reading = nodes.single { it.contentDescription == readingLabel }
        assertTrue(reading.focusable)
        assertTrue(reading.focused)
        assertFalse(reading.clickable)
        assertTrue(nodes.any { it.text == state.detail.overview })

        composeRule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitForIdle()
        val restoredNodes = platformNodes()
        assertTrue(restoredNodes.any { it.text == state.detail.title })
        val playText = restoredNodes.first { it.text == context.getString(R.string.tvDetail_play) }
        assertTrue(
            restoredNodes.any {
                it.clickable &&
                    it.enabled &&
                    it.focusable &&
                    it.bounds.containsCenterOf(playText.bounds)
            }
        )
        assertFalse(
            restoredNodes.single { it.contentDescription == readingLabel }.focused
        )
    }

    private data class PlatformNode(
        val text: String?,
        val contentDescription: String?,
        val bounds: Rect,
        val className: String?,
        val clickable: Boolean,
        val enabled: Boolean,
        val focusable: Boolean,
        val focused: Boolean
    )
}
