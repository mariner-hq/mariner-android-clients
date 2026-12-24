package blue.mariner.mariner.tv

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.tv.account.TvAccountScreen
import blue.mariner.mariner.tv.browse.TvBrowseScreen
import blue.mariner.mariner.tv.browse.TvBrowseUiState
import blue.mariner.mariner.tv.browse.TvLibrariesState
import blue.mariner.mariner.tv.browse.TvLibraryUi
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.discovery.TvSearchResultState
import blue.mariner.mariner.tv.discovery.TvSearchScreen
import blue.mariner.mariner.tv.discovery.TvSearchUiState
import blue.mariner.mariner.tv.discovery.TvSeasonDetailScreen
import blue.mariner.mariner.tv.discovery.TvSeasonDetailState
import blue.mariner.mariner.tv.discovery.TvShowDetailScreen
import blue.mariner.mariner.tv.discovery.TvShowDetailState
import blue.mariner.mariner.tv.home.TV_HOME_SIGNED_IN_TEST_TAG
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
        assertTrue(english.containsKey("tvPlayback_playDescription"))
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
            english.getValue("tvPlayback_playDescription") ==
                strings("de").getValue("tvPlayback_playDescription")
        )
        for (locale in listOf("en", "ar", "de", "es", "fr", "pt")) {
            val values = strings(locale)
            assertFalse(
                "$locale empty message is not distinct",
                values.getValue("tvHome_emptyNoItems") ==
                    values.getValue("tvHome_emptyMessage")
            )
        }
        val german = strings("de")
        assertTrue(german.getValue("tvAccount_signOutMessage").contains("Deine"))
        val formalAddress = Regex("\\b(Ihre|Ihren|Ihrem|Ihrer|Ihres|Ihnen)\\b")
        for ((key, value) in german) {
            assertFalse("$key uses formal address: $value", formalAddress.containsMatchIn(value))
        }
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
                        onOpenItem = { opened += 1 },
                        onOpenShow = { opened += 1 }
                    )
                }
            }
        }
        composeRule.onNodeWithTag(TV_HOME_SIGNED_IN_TEST_TAG)
            .assertIsDisplayed()
            .assertContentDescriptionEquals(context.getString(R.string.tvShell_signedInAs, "Alex"))
        composeRule.onNodeWithText("Alex", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("The Show").assertIsDisplayed().performClick()
        assertEquals(1, opened)
    }

    @Test
    fun `playback controls expose semantic descriptions focus and progress`() {
        var toggles = 0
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
                    onTogglePlayPause = { toggles += 1 },
                    onSeek = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("0:20").assertIsDisplayed()
        composeRule.onNodeWithText("1:40").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_pauseDescription)
        )
            .assertIsDisplayed()
            .assertIsFocused()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_pauseDescription)
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_seekForward)
        )
            .assertIsDisplayed()
        val seekDescription = context.getString(
            R.string.tvPlayback_seekBarDescription,
            "0:20",
            "1:40"
        )
        composeRule.onNodeWithContentDescription(seekDescription)
            .assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
    }

    @Test
    fun `browse renders rtl large font and activates with remote center`() {
        val opened = mutableListOf<String>()
        composeRule.setContent {
            RtlLargeFont {
                TvBrowseScreen(
                    state = TvBrowseUiState(
                        libraries = TvLibrariesState.Loaded(
                            listOf(TvLibraryUi("lib-1", "Movies", "movie", "Movies", "Items: 4"))
                        )
                    ),
                    onBack = {},
                    onRetryLibraries = {},
                    onRefreshLibraries = {},
                    onOpenLibrary = { opened += it.id },
                    onRetryEntries = {},
                    onRefreshEntries = {},
                    onLoadMore = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_back))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Movies")
            .assertIsDisplayed()
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertEquals(listOf("lib-1"), opened)
    }

    @Test
    fun `show detail renders rtl large font and activates season with remote center`() {
        val mapper = TvDiscoveryMapper(context)
        val opened = mutableListOf<String>()
        composeRule.setContent {
            RtlLargeFont {
                TvShowDetailScreen(
                    state = TvShowDetailState.Loaded(mapper.showDetail(sampleTvShowDetail())),
                    onBack = {},
                    onRetry = {},
                    onOpenSeason = { opened += it }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("The Show").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Season 1")
            .performScrollTo()
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertEquals(listOf("season-1"), opened)
    }

    @Test
    fun `season detail renders rtl large font with focused episode`() {
        val mapper = TvDiscoveryMapper(context)
        composeRule.setContent {
            RtlLargeFont {
                TvSeasonDetailScreen(
                    state = TvSeasonDetailState.Loaded(
                        detail = mapper.seasonDetail(sampleTvSeasonDetail()),
                        episodes = listOf(mapper.episode(sampleTvEpisode())),
                        total = 1
                    ),
                    onBack = {},
                    onRetry = {},
                    onRetryEpisodes = {},
                    onLoadMore = {},
                    onOpenEpisode = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Pilot").performScrollTo().assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun `search renders rtl large font and activates suggestion with remote center`() {
        val mapper = TvDiscoveryMapper(context)
        val suggested = mutableListOf<String>()
        val success = TvSearchResultState.Success(
            query = "Arr",
            items = listOf(mapper.libraryEntry(sampleTvMediaEntry())!!),
            suggestion = "Arrival",
            total = 1
        )
        composeRule.setContent {
            RtlLargeFont {
                TvSearchScreen(
                    state = TvSearchUiState(query = "Arr", result = success),
                    onQueryChange = {},
                    onSubmit = {},
                    onRetry = {},
                    onLoadMore = {},
                    onSuggestionClick = { suggested += it },
                    onBack = {},
                    onOpenItem = {},
                    onOpenShow = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvSearch_suggestion, "Arrival"))
            .assertIsDisplayed()
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertEquals(listOf("Arrival"), suggested)
    }

    @Test
    fun `account renders rtl large font and remote center toggles confirmation`() {
        composeRule.setContent {
            RtlLargeFont {
                TvAccountScreen(
                    profile = TvSignedInProfile(
                        displayName = "Alex",
                        username = "alex",
                        serverUrl = "https://media.example.com",
                        isAdmin = false,
                        personaKind = "standard",
                        maxContentRating = null
                    ),
                    onSignOut = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_avatarChange))
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithText(context.getString(R.string.tvCommon_signOut))
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_signOutTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.tvAccount_staySignedIn))
            .assertIsFocused()
    }

    @Test
    fun `playback renders rtl large font and remote center toggles playback`() {
        var toggles = 0
        composeRule.setContent {
            RtlLargeFont {
                blue.mariner.mariner.tv.playback.TvPlaybackScreen(
                    state = blue.mariner.mariner.tv.playback.TvPlaybackUiState(
                        title = "A long title in Arabic layout that still wraps",
                        phase = blue.mariner.mariner.tv.playback.TvPlaybackUiPhase.Ready,
                        durationMs = 100_000L,
                        positionMs = 20_000L,
                        isPlaying = true,
                        mode = blue.mariner.mariner.core.playback.PlaybackMode.Direct
                    ),
                    onClose = {},
                    onRetry = {},
                    onReplay = {},
                    onTogglePlayPause = { toggles += 1 },
                    onSeek = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_pauseDescription)
        )
            .assertIsDisplayed()
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertEquals(1, toggles)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.tvPlayback_seekBarDescription, "0:20", "1:40")
        ).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
    }

    @androidx.compose.runtime.Composable
    private fun RtlLargeFont(content: @androidx.compose.runtime.Composable () -> Unit) {
        CompositionLocalProvider(
            LocalLayoutDirection provides LayoutDirection.Rtl,
            LocalDensity provides Density(density = 1f, fontScale = 2f)
        ) {
            MarinerTheme { content() }
        }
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
