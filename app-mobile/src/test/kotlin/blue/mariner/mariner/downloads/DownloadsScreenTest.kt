package blue.mariner.mariner.downloads

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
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
import blue.mariner.mariner.core.offline.DownloadLocalState
import blue.mariner.mariner.core.offline.DownloadServerStatus
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h1800dp")
class DownloadsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val mapper = DownloadsContentMapper(context)

    @Test
    fun `loading state shows title loading and accessible progress`() {
        var backs = 0
        composeRule.setContent {
            MarinerTheme {
                DownloadsScreen(
                    state = DownloadsUiState(content = DownloadsContentState.Loading),
                    onBack = { backs += 1 },
                    onRefresh = {},
                    onRetry = {},
                    onCancel = {},
                    onRetryItem = {},
                    onDelete = {},
                    onConfirmDelete = {},
                    onDismissDelete = {},
                    onPlayLocal = {},
                    onDismissActionError = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.downloads_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_loading))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.downloads_loadingAccessibility)
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_back))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, backs)
        composeRule.onNodeWithText(context.getString(R.string.downloads_refresh))
            .assertDoesNotExist()
    }

    @Test
    fun `error state shows localized message and retry`() {
        var retries = 0
        val message = context.getString(R.string.downloads_errorFailed)
        composeRule.setContent {
            MarinerTheme {
                DownloadsScreen(
                    state = DownloadsUiState(
                        content = DownloadsContentState.Error(message),
                        isRefreshing = false
                    ),
                    onBack = {},
                    onRefresh = {},
                    onRetry = { retries += 1 },
                    onCancel = {},
                    onRetryItem = {},
                    onDelete = {},
                    onConfirmDelete = {},
                    onDismissDelete = {},
                    onPlayLocal = {},
                    onDismissActionError = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.downloads_couldNotLoad))
            .assertIsDisplayed()
        composeRule.onNodeWithText(message).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, retries)
    }

    @Test
    fun `empty state explains how to add downloads and refreshes`() {
        var refreshes = 0
        composeRule.setContent {
            MarinerTheme {
                DownloadsScreen(
                    state = DownloadsUiState(content = DownloadsContentState.Empty),
                    onBack = {},
                    onRefresh = { refreshes += 1 },
                    onRetry = {},
                    onCancel = {},
                    onRetryItem = {},
                    onDelete = {},
                    onConfirmDelete = {},
                    onDismissDelete = {},
                    onPlayLocal = {},
                    onDismissActionError = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.downloads_emptyTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_emptyMessage))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_refresh))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, refreshes)
    }

    @Test
    fun `loaded state renders metadata progress and wires actions`() {
        val active = mapper.map(
            sampleDownloadEntity(
                itemId = "item-1",
                title = "Arrival",
                downloadId = "download-1",
                localState = DownloadLocalState.QUEUED,
                serverStatus = DownloadServerStatus.PREPARING,
                progressDone = 5,
                progressTotal = 10,
                progressPercent = 50.0,
                tierName = "1080p",
                container = "mkv",
                videoCodec = "hevc",
                audioCodec = "opus"
            )
        )
        val failed = mapper.map(
            sampleDownloadEntity(
                itemId = "item-2",
                title = "Dune",
                downloadId = "download-2",
                localState = DownloadLocalState.FAILED,
                serverStatus = DownloadServerStatus.FAILED,
                error = "network"
            )
        )
        val ready = mapper.map(
            sampleDownloadEntity(itemId = "item-3", title = "Heat", downloadId = "download-3")
        )
        var cancels = 0
        var retries = 0
        var deletes = 0
        var plays = 0
        var refreshes = 0
        composeRule.setContent {
            MarinerTheme {
                DownloadsScreen(
                    state = DownloadsUiState(
                        content = DownloadsContentState.Loaded(listOf(active, failed, ready))
                    ),
                    onBack = {},
                    onRefresh = { refreshes += 1 },
                    onRetry = {},
                    onCancel = { if (it == "item-1") cancels += 1 },
                    onRetryItem = { if (it == "item-2") retries += 1 },
                    onDelete = { deletes += 1 },
                    onConfirmDelete = {},
                    onDismissDelete = {},
                    onPlayLocal = { if (it == "item-3") plays += 1 },
                    onDismissActionError = {}
                )
            }
        }

        composeRule.onNodeWithText("Arrival").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_statusPreparing))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.downloads_progressAccessibility, 50)
        ).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
        composeRule.onNodeWithText(context.getString(R.string.downloads_metaTier, "1080p"))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_metaContainer, "mkv"))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_metaVideoCodec, "hevc"))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_metaAudioCodec, "opus"))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_metaProgress, 50))
            .assertIsDisplayed()

        composeRule.onNodeWithText("Dune").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.errors_offline)).assertIsDisplayed()
        composeRule.onNodeWithText("Heat").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_statusReady))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_metaNeverExpires))
            .assertIsDisplayed()

        composeRule.onNodeWithContentDescription(
            context.getString(R.string.downloads_actionCancelDescription, "Arrival")
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget).performClick()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.downloads_actionRetryDescription, "Dune")
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget).performClick()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.downloads_actionPlayDescription, "Heat")
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget).performClick()
        composeRule.onNodeWithText(context.getString(R.string.downloads_refresh))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, cancels)
        assertEquals(1, retries)
        assertEquals(1, plays)
        assertEquals(1, refreshes)
        assertEquals(0, deletes)

        composeRule.onNodeWithContentDescription(
            context.getString(R.string.downloads_actionDeleteDescription, "Heat")
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget).performClick()
        assertEquals(1, deletes)
    }

    @Test
    fun `local save rows use honest retry save and cancel save labels`() {
        val failed = mapper.map(
            sampleDownloadEntity(
                itemId = "item-1",
                title = "Local Failure",
                localState = DownloadLocalState.FAILED,
                serverStatus = DownloadServerStatus.READY,
                error = "network"
            )
        )
        val downloading = mapper.map(
            sampleDownloadEntity(
                itemId = "item-2",
                title = "Local Save",
                localState = DownloadLocalState.DOWNLOADING,
                serverStatus = DownloadServerStatus.READY
            )
        )
        composeRule.setContent {
            MarinerTheme {
                DownloadsScreen(
                    state = DownloadsUiState(
                        content = DownloadsContentState.Loaded(listOf(failed, downloading))
                    ),
                    onBack = {},
                    onRefresh = {},
                    onRetry = {},
                    onCancel = {},
                    onRetryItem = {},
                    onDelete = {},
                    onConfirmDelete = {},
                    onDismissDelete = {},
                    onPlayLocal = {},
                    onDismissActionError = {}
                )
            }
        }

        composeRule.onNodeWithContentDescription(
            context.getString(
                R.string.downloads_actionRetrySaveDescription,
                "Local Failure"
            )
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_actionRetrySave))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(
                R.string.downloads_actionCancelSaveDescription,
                "Local Save"
            )
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_actionCancelSave))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_metaNeverExpires))
            .assertDoesNotExist()
    }

    @Test
    fun `pending deletion state explains cleanup and retries`() {
        var retries = 0
        composeRule.setContent {
            MarinerTheme {
                DownloadsScreen(
                    state = DownloadsUiState(
                        content = DownloadsContentState.PendingDeletion
                    ),
                    onBack = {},
                    onRefresh = {},
                    onRetry = { retries += 1 },
                    onCancel = {},
                    onRetryItem = {},
                    onDelete = {},
                    onConfirmDelete = {},
                    onDismissDelete = {},
                    onPlayLocal = {},
                    onDismissActionError = {}
                )
            }
        }

        composeRule.onNodeWithText(
            context.getString(R.string.downloads_pendingDeletionTitle)
        ).assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.downloads_pendingDeletionMessage)
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, retries)
    }

    @Test
    fun `busy item disables actions and shows updating copy`() {
        val ready = mapper.map(sampleDownloadEntity(itemId = "item-1", title = "Heat"))
        composeRule.setContent {
            MarinerTheme {
                DownloadsScreen(
                    state = DownloadsUiState(
                        content = DownloadsContentState.Loaded(listOf(ready)),
                        busyItemIds = setOf("item-1")
                    ),
                    onBack = {},
                    onRefresh = {},
                    onRetry = {},
                    onCancel = {},
                    onRetryItem = {},
                    onDelete = {},
                    onConfirmDelete = {},
                    onDismissDelete = {},
                    onPlayLocal = {},
                    onDismissActionError = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.downloads_busy)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.downloads_actionPlayDescription, "Heat")
        ).assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.downloads_actionDeleteDescription, "Heat")
        ).assertIsNotEnabled()
    }

    @Test
    fun `delete shows confirmation dialog and cancel and confirm callbacks`() {
        var confirms = 0
        var dismisses = 0
        val ready = mapper.map(sampleDownloadEntity(itemId = "item-1", title = "Heat"))
        composeRule.setContent {
            MarinerTheme {
                DownloadsScreen(
                    state = DownloadsUiState(
                        content = DownloadsContentState.Loaded(listOf(ready)),
                        pendingDelete = DownloadDeleteConfirmation("item-1", "Heat")
                    ),
                    onBack = {},
                    onRefresh = {},
                    onRetry = {},
                    onCancel = {},
                    onRetryItem = {},
                    onDelete = {},
                    onConfirmDelete = { confirms += 1 },
                    onDismissDelete = { dismisses += 1 },
                    onPlayLocal = {},
                    onDismissActionError = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.downloads_deleteTitle))
            .assertIsDisplayed()
        composeRule.onNodeWithText(
            context.getString(R.string.downloads_deleteMessage, "Heat")
        ).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_cancel))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, dismisses)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.downloads_deleteConfirm)
        ).assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, confirms)
    }

    @Test
    fun `refresh error and action error render inline with retry and dismiss`() {
        var refreshes = 0
        var dismisses = 0
        val refreshError = context.getString(R.string.errors_offline)
        val actionError = context.getString(R.string.downloads_errorNotFound)
        val ready = mapper.map(sampleDownloadEntity(itemId = "item-1", title = "Heat"))
        composeRule.setContent {
            MarinerTheme {
                DownloadsScreen(
                    state = DownloadsUiState(
                        content = DownloadsContentState.Loaded(listOf(ready)),
                        refreshError = refreshError,
                        actionError = actionError
                    ),
                    onBack = {},
                    onRefresh = { refreshes += 1 },
                    onRetry = {},
                    onCancel = {},
                    onRetryItem = {},
                    onDelete = {},
                    onConfirmDelete = {},
                    onDismissDelete = {},
                    onPlayLocal = {},
                    onDismissActionError = { dismisses += 1 }
                )
            }
        }

        composeRule.onNodeWithText(refreshError).assertIsDisplayed()
        composeRule.onNodeWithText(actionError).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_dismiss))
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
            .performClick()
        assertEquals(1, dismisses)
        composeRule.onNodeWithText(context.getString(R.string.common_tryAgain))
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, refreshes)
    }

    @Test
    fun `expired and deleting statuses show honest labels and no fake controls`() {
        val expired = mapper.map(
            sampleDownloadEntity(
                itemId = "item-1",
                title = "Expired Film",
                expiresAt = 1L,
                localState = DownloadLocalState.READY
            )
        )
        val deleting = mapper.map(
            sampleDownloadEntity(
                itemId = "item-2",
                title = "Removing Film",
                localState = DownloadLocalState.DELETING,
                deletionRequestedAt = 2L
            )
        )
        composeRule.setContent {
            MarinerTheme {
                DownloadsScreen(
                    state = DownloadsUiState(
                        content = DownloadsContentState.Loaded(listOf(expired, deleting))
                    ),
                    onBack = {},
                    onRefresh = {},
                    onRetry = {},
                    onCancel = {},
                    onRetryItem = {},
                    onDelete = {},
                    onConfirmDelete = {},
                    onDismissDelete = {},
                    onPlayLocal = {},
                    onDismissActionError = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.downloads_statusExpired))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_errorExpired))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_statusDeleting))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_errorDeletePending))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.downloads_actionPlayDescription, "Expired Film")
        ).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.downloads_actionDeleteDescription, "Removing Film")
        ).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "ar-w600dp-h1800dp", fontScale = 1.3f)
    fun `arabic rtl large font renders localized downloads strings`() {
        val ready = mapper.map(sampleDownloadEntity(itemId = "item-1", title = "Arrival"))
        composeRule.setContent {
            MarinerTheme {
                DownloadsScreen(
                    state = DownloadsUiState(content = DownloadsContentState.Loaded(listOf(ready))),
                    onBack = {},
                    onRefresh = {},
                    onRetry = {},
                    onCancel = {},
                    onRetryItem = {},
                    onDelete = {},
                    onConfirmDelete = {},
                    onDismissDelete = {},
                    onPlayLocal = {},
                    onDismissActionError = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.downloads_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_statusReady))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.downloads_actionPlay))
            .assertIsDisplayed()
            .assertHeightIsAtLeast(MarinerSpacing.minTouchTarget)
        composeRule.onNodeWithText("Downloads").assertDoesNotExist()
    }
}
