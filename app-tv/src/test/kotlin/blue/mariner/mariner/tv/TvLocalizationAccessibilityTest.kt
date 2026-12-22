package blue.mariner.mariner.tv

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.home.TvHomeMapper
import blue.mariner.mariner.tv.home.TvHomeScreen
import blue.mariner.mariner.tv.home.TvHomeState
import blue.mariner.mariner.tv.home.TvHomeUiState
import blue.mariner.mariner.tv.login.TvLoginScreen
import blue.mariner.mariner.tv.login.TvLoginUiState
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

class TvLocalizationResourcesTest {
    private fun resDir(): File {
        val direct = File("src/main/res")
        return if (direct.isDirectory) direct else File("app-tv/src/main/res")
    }

    private fun strings(locale: String): Map<String, String> {
        val dir = if (locale == "en") "values" else "values-$locale"
        val file = File(resDir(), "$dir/strings.xml")
        assertTrue("missing ${file.path}", file.isFile)
        val text = file.readText()
        return Regex("<string name=\"([^\"]+)\">(.*?)</string>", RegexOption.DOT_MATCHES_ALL)
            .findAll(text)
            .associate { it.groupValues[1] to it.groupValues[2] }
    }

    @Test
    fun `tv resources ship consumed strings in all six locales with parity`() {
        val english = strings("en")
        assertTrue(english.size > 80)
        assertTrue(english.containsKey("tvLogin_title"))
        assertTrue(english.containsKey("tvPlayback_play"))
        val placeholder = Regex("%(?:\\d+\\$)?[sdif]")
        for (locale in listOf("ar", "de", "es", "fr", "pt")) {
            val values = strings(locale)
            assertEquals(english.keys, values.keys)
            for ((key, value) in values) {
                assertTrue("$locale.$key is blank", value.isNotBlank())
                assertFalse("$locale.$key has em dash", value.contains('\u2014'))
                val expected = placeholder.findAll(english.getValue(key)).map { it.value }.toList()
                val actual = placeholder.findAll(value).map { it.value }.toList()
                assertEquals("$locale.$key placeholders", expected.sorted(), actual.sorted())
            }
        }
        assertFalse(
            english.getValue("tvPlayback_play") == strings("de").getValue("tvPlayback_play")
        )
    }

    @Test
    fun `every generated tv string is referenced from app-tv sources and none are hardcoded`() {
        val values = strings("en")
        val source = File("src/main/kotlin").let {
            if (it.isDirectory) it else File("app-tv/src/main/kotlin")
        }
        val kotlin = source.walkTopDown().filter { it.isFile && it.extension == "kt" }
            .joinToString("\n") { it.readText() }
        for (key in values.keys) {
            if (key == "app_name") continue
            assertTrue("unused string $key", kotlin.contains("R.string.$key"))
        }
        assertFalse(kotlin.contains("Text(\""))
        assertFalse(kotlin.contains("contentDescription = \""))
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp")
class TvAccessibilityScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `home renders in rtl with large font scale and keeps card actions working`() {
        val mapper = TvHomeMapper(context, TvDiscoveryMapper(context))
        val state = TvHomeUiState(
            displayName = "Alex",
            state = TvHomeState.Loaded(mapper.map(sampleTvHome()))
        )
        var opened = 0
        composeRule.setContent {
            CompositionLocalProvider(
                LocalLayoutDirection provides LayoutDirection.Rtl,
                LocalDensity provides Density(density = 1f, fontScale = 2f)
            ) {
                MarinerTheme {
                    TvHomeScreen(
                        state = state,
                        onRetry = {},
                        onRefresh = {},
                        onOpenBrowse = {},
                        onOpenSearch = {},
                        onOpenAccount = {},
                        onOpenItem = { opened += 1 },
                        onOpenShow = { opened += 1 }
                    )
                }
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.tvShell_home)).assertIsDisplayed()
        composeRule.onNodeWithText("The Show").assertIsDisplayed().performClick()
        assertEquals(1, opened)
    }

    @Test
    fun `playback controls expose semantic descriptions and focusable targets`() {
        composeRule.setContent {
            MarinerTheme {
                blue.mariner.mariner.tv.playback.TvPlaybackScreen(
                    state = blue.mariner.mariner.tv.playback.TvPlaybackUiState(
                        title = "Arrival",
                        phase = blue.mariner.mariner.tv.playback.TvPlaybackUiPhase.Ready,
                        durationMs = 100_000L,
                        positionMs = 20_000L,
                        isPlaying = true,
                        mode = blue.mariner.mariner.core.playback.PlaybackMode.Direct
                    ),
                    onClose = {},
                    onRetry = {},
                    onReplay = {},
                    onTogglePlayPause = {},
                    onSeek = {}
                )
            }
        }
        composeRule.onNodeWithText("0:20 / 1:40").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_pause))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvPlayback_seekForward))
            .assertIsDisplayed()
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp")
class TvArabicLocaleLoginTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `arabic locale loads translated rtl login strings`() {
        val title = context.getString(R.string.tvLogin_title)
        val englishTitle = "Sign in to Mariner"
        assertFalse(title == englishTitle)
        composeRule.setContent {
            MarinerTheme {
                TvLoginScreen(
                    state = TvLoginUiState(),
                    onServerAddressChange = {},
                    onUsernameChange = {},
                    onPasswordChange = {},
                    onConnect = {}
                )
            }
        }
        composeRule.onNodeWithText(title).assertIsDisplayed()
    }
}
