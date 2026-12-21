package blue.mariner.mariner.downloads

import android.content.Context
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h2400dp")
class DownloadOptionsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val optionsMapper = DownloadOptionsMapper(context)
    private val contentMapper = DownloadsContentMapper(context)

    @Test
    fun `loading state exposes localized text and progress`() {
        composeRule.setContent {
            MarinerTheme {
                DownloadOptionsScreen(
                    state = DownloadOptionsUiState(
                        itemId = "item-1",
                        title = "Arrival",
                        state = DownloadOptionsState.Loading
                    ),
                    onBack = {},
                    onRetry = {},
                    onOpenDownloads = {},
                    onSelectTier = {},
                    onSelectCodec = {},
                    onSubmit = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.downloads_optionsTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_optionsLoading))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.downloads_optionsLoadingAccessibility)
        ).assertIsDisplayed()
    }

    @Test
    fun `error state exposes localized text and retry`() {
        var retries = 0
        composeRule.setContent {
            MarinerTheme {
                DownloadOptionsScreen(
                    state = DownloadOptionsUiState(
                        itemId = "item-1",
                        title = "Arrival",
                        state = DownloadOptionsState.Error(
                            context.getString(R.string.downloads_errorFailed)
                        )
                    ),
                    onBack = {},
                    onRetry = { retries += 1 },
                    onOpenDownloads = {},
                    onSelectTier = {},
                    onSelectCodec = {},
                    onSubmit = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.downloads_optionsCouldNotLoad))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, retries)
    }

    @Test
    fun `loaded options render tiers codecs original info selection and submit`() {
        val options = optionsMapper.map(sampleDownloadOptions())
        var selectedTier: String? = null
        var selectedCodec: String? = null
        var submits = 0
        composeRule.setContent {
            MarinerTheme {
                DownloadOptionsScreen(
                    state = DownloadOptionsUiState(
                        itemId = "item-1",
                        title = "Arrival",
                        state = DownloadOptionsState.Loaded(options)
                    ),
                    onBack = {},
                    onRetry = {},
                    onOpenDownloads = {},
                    onSelectTier = { selectedTier = it },
                    onSelectCodec = { selectedCodec = it },
                    onSubmit = { submits += 1 }
                )
            }
        }

        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_optionsTiers))
            .assertIsDisplayed()
        composeRule.onNodeWithText("1080p").assertIsDisplayed()
        composeRule.onNodeWithText("720p").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_optionsCodecs))
            .assertIsDisplayed()
        composeRule.onNodeWithText("H.264").assertIsDisplayed()
        composeRule.onNodeWithText("HEVC").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_optionsOriginal))
            .assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.downloads_optionsOriginalFilename, "arrival.mkv")
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_optionsOriginalNote))
            .assertIsDisplayed()

        composeRule.onNodeWithContentDescription(
            context.getString(R.string.downloads_optionsSelectTier, "1080p")
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget).performClick()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.downloads_optionsSelectCodec, "HEVC")
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget).performClick()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.downloads_optionsSubmitDescription, "Arrival")
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget).performClick()
        assertEquals("1080p", selectedTier)
        assertEquals("hevc", selectedCodec)
        assertEquals(1, submits)
    }

    @Test
    fun `submitting state disables controls and shows progress label`() {
        val options = optionsMapper.map(sampleDownloadOptions())
        composeRule.setContent {
            MarinerTheme {
                DownloadOptionsScreen(
                    state = DownloadOptionsUiState(
                        itemId = "item-1",
                        title = "Arrival",
                        state = DownloadOptionsState.Loaded(options),
                        isSubmitting = true
                    ),
                    onBack = {},
                    onRetry = {},
                    onOpenDownloads = {},
                    onSelectTier = {},
                    onSelectCodec = {},
                    onSubmit = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.downloads_optionsSubmit))
            .assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.downloads_optionsSelectTier, "1080p")
        ).assertIsNotEnabled()
    }

    @Test
    fun `submit error shows inline retry`() {
        val options = optionsMapper.map(sampleDownloadOptions())
        var submits = 0
        composeRule.setContent {
            MarinerTheme {
                DownloadOptionsScreen(
                    state = DownloadOptionsUiState(
                        itemId = "item-1",
                        title = "Arrival",
                        state = DownloadOptionsState.Loaded(options),
                        submitError = context.getString(R.string.downloads_errorFailed)
                    ),
                    onBack = {},
                    onRetry = {},
                    onOpenDownloads = {},
                    onSelectTier = {},
                    onSelectCodec = {},
                    onSubmit = { submits += 1 }
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.downloads_errorFailed))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain)).performClick()
        assertEquals(1, submits)
    }

    @Test
    fun `queued state offers open downloads and hides form`() {
        val options = optionsMapper.map(sampleDownloadOptions())
        var opens = 0
        val queued = contentMapper.map(sampleDownloadEntity(itemId = "item-1"))
        composeRule.setContent {
            MarinerTheme {
                DownloadOptionsScreen(
                    state = DownloadOptionsUiState(
                        itemId = "item-1",
                        title = "Arrival",
                        state = DownloadOptionsState.Loaded(options),
                        queued = queued.copy(
                            statusLabel = context.getString(R.string.downloads_statusQueued)
                        ),
                        existing = queued
                    ),
                    onBack = {},
                    onRetry = {},
                    onOpenDownloads = { opens += 1 },
                    onSelectTier = {},
                    onSelectCodec = {},
                    onSubmit = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.downloads_optionsQueuedTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.downloads_optionsQueuedMessage, "Arrival")
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.downloads_optionsOpenDownloadsDescription)
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget).performClick()
        assertEquals(1, opens)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.downloads_optionsSubmitDescription, "Arrival")
        ).assertDoesNotExist()
    }

    @Test
    fun `existing active download shows status and offers open downloads`() {
        val options = optionsMapper.map(sampleDownloadOptions())
        val existing = contentMapper.map(sampleDownloadEntity(itemId = "item-1"))
        var opens = 0
        composeRule.setContent {
            MarinerTheme {
                DownloadOptionsScreen(
                    state = DownloadOptionsUiState(
                        itemId = "item-1",
                        title = "Arrival",
                        state = DownloadOptionsState.Loaded(options),
                        existing = existing
                    ),
                    onBack = {},
                    onRetry = {},
                    onOpenDownloads = { opens += 1 },
                    onSelectTier = {},
                    onSelectCodec = {},
                    onSubmit = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.downloads_optionsExistingTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_optionsExistingActive))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_statusReady))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_optionsOpenDownloads))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, opens)
        composeRule.onNodeWithText(context.getString(R.string.downloads_optionsSubmit))
            .assertDoesNotExist()
    }

    @Test
    fun `no options hides submit and explains unavailable without fake controls`() {
        val options = optionsMapper.map(
            sampleDownloadOptions(tiers = emptyList(), codecs = emptyList(), original = null)
        )
        composeRule.setContent {
            MarinerTheme {
                DownloadOptionsScreen(
                    state = DownloadOptionsUiState(
                        itemId = "item-1",
                        title = "Arrival",
                        state = DownloadOptionsState.Loaded(options)
                    ),
                    onBack = {},
                    onRetry = {},
                    onOpenDownloads = {},
                    onSelectTier = {},
                    onSelectCodec = {},
                    onSubmit = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.downloads_optionsNoOptions))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_optionsSubmit))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.downloads_optionsTiers))
            .assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.downloads_optionsCodecs))
            .assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h2400dp", fontScale = 1.3f)
    fun `arabic rtl large font renders localized options strings`() {
        val options = optionsMapper.map(sampleDownloadOptions())
        composeRule.setContent {
            MarinerTheme {
                DownloadOptionsScreen(
                    state = DownloadOptionsUiState(
                        itemId = "item-1",
                        title = "Arrival",
                        state = DownloadOptionsState.Loaded(options)
                    ),
                    onBack = {},
                    onRetry = {},
                    onOpenDownloads = {},
                    onSelectTier = {},
                    onSelectCodec = {},
                    onSubmit = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.downloads_optionsTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_optionsTiers))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_optionsSubmit))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Download options").assertDoesNotExist()
    }
}
