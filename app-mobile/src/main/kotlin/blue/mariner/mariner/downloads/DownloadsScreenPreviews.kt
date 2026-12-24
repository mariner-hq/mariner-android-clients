package blue.mariner.mariner.downloads

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.core.offline.DownloadLocalState
import blue.mariner.mariner.core.offline.DownloadServerStatus
import blue.mariner.mariner.core.offline.OfflineDownloadEntity
import blue.mariner.mariner.navigation.DiscoveryNavigationState
import blue.mariner.mariner.navigation.DiscoveryShell
import blue.mariner.mariner.navigation.PrimaryDestination

/** Full-shell preview surface matching the production Downloads tab. */
@Composable
internal fun DownloadsPreviewShell(
    state: DownloadsUiState,
    rtl: Boolean = false,
    initialDetailsItemId: String? = null
) {
    MarinerTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MarinerPalette.Background)
        ) {
            val content: @Composable () -> Unit = {
                DiscoveryShell(
                    state = DiscoveryNavigationState(selected = PrimaryDestination.Downloads),
                    onSelectTab = {}
                ) {
                    DownloadsScreen(
                        state = state,
                        onBack = null,
                        onRefresh = {},
                        onRetry = {},
                        onCancel = {},
                        onRetryItem = {},
                        onDelete = {},
                        onConfirmDelete = {},
                        onDismissDelete = {},
                        onPlayLocal = {},
                        onDismissActionError = {},
                        initialDetailsItemId = initialDetailsItemId
                    )
                }
            }
            if (rtl) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Rtl
                ) {
                    content()
                }
            } else {
                content()
            }
        }
    }
}

@Composable
internal fun previewDownloadsPopulatedState(arabic: Boolean = false): DownloadsUiState {
    val mapper = previewMapper()
    val titles = if (arabic) {
        listOf("أفلام الميناء", "مسلسلات الليل", "رحلة إلى البحر", "أوراق الخريف")
    } else {
        listOf("Harbor Lights", "Night Ferry", "Paper Moon", "The Long Tide")
    }
    val items = titles.mapIndexed { index, title ->
        val high = index % 2 == 0
        mapper.map(
            previewDownloadEntity(
                itemId = "ready-$index",
                title = title,
                downloadId = "download-ready-$index",
                tierName = if (high) "1080p" else "720p",
                container = if (high) "mkv" else "mp4",
                videoCodec = if (high) "hevc" else "h264",
                audioCodec = if (high) "opus" else "aac",
                finalSizeBytes = if (high) 4_200_000_000L else 1_800_000_000L,
                expectedSizeBytes = if (high) 4_200_000_000L else 1_800_000_000L,
                expiresAt = if (index == 1) PREVIEW_FUTURE_EXPIRY else null,
                deviceLabel = "Pixel 9",
                hdr = index == 0,
                deliveredMode = if (index == 0) "hdr10" else "",
                subtitleTrackId = if (index == 0) "eng-full" else ""
            )
        )
    }
    return DownloadsUiState(content = DownloadsContentState.Loaded(items))
}

@Composable
internal fun previewDownloadsMixedState(arabic: Boolean = false): DownloadsUiState {
    val mapper = previewMapper()
    val downloading = if (arabic) {
        "أفلام الميناء القديمة والقصص الطويلة جداً لعائلة البحارة"
    } else {
        "Night Ferry Across the Harbor"
    }
    val ready = if (arabic) "مسلسلات الليل" else "Harbor Lights"
    val preparing = if (arabic) "رحلة إلى البحر" else "The Long Tide"
    val waiting = if (arabic) "أوراق الخريف" else "Paper Moon"
    val failed = if (arabic) "الفيلم المفقود" else "Desert Crossing"
    val expired = if (arabic) "الأرشيف القديم" else "Old Archive"
    val items = listOf(
        mapper.map(
            previewDownloadEntity(
                itemId = "downloading-1",
                title = downloading,
                downloadId = "download-downloading-1",
                localState = DownloadLocalState.DOWNLOADING,
                serverStatus = DownloadServerStatus.READY,
                tierName = "1080p",
                container = "mkv",
                videoCodec = "hevc",
                audioCodec = "opus",
                finalSizeBytes = 0L,
                expectedSizeBytes = 4_200_000_000L,
                progressPercent = 62.0,
                deviceLabel = "Pixel 9"
            )
        ),
        mapper.map(
            previewDownloadEntity(
                itemId = "ready-2",
                title = ready,
                downloadId = "download-ready-2",
                tierName = "1080p",
                container = "mp4",
                videoCodec = "h264",
                audioCodec = "aac",
                finalSizeBytes = 2_100_000_000L,
                expectedSizeBytes = 2_100_000_000L,
                deviceLabel = "Pixel 9"
            )
        ),
        mapper.map(
            previewDownloadEntity(
                itemId = "preparing-3",
                title = preparing,
                downloadId = "download-preparing-3",
                localState = DownloadLocalState.QUEUED,
                serverStatus = DownloadServerStatus.PREPARING,
                tierName = "720p",
                container = "mp4",
                videoCodec = "h264",
                audioCodec = "aac",
                finalSizeBytes = 0L,
                expectedSizeBytes = 1_400_000_000L,
                deviceLabel = "Pixel 9"
            )
        ),
        mapper.map(
            previewDownloadEntity(
                itemId = "waiting-4",
                title = waiting,
                downloadId = "download-waiting-4",
                localState = DownloadLocalState.QUEUED,
                serverStatus = DownloadServerStatus.WAITING,
                tierName = "1080p",
                container = "mkv",
                videoCodec = "hevc",
                audioCodec = "opus",
                finalSizeBytes = 0L,
                expectedSizeBytes = 3_000_000_000L,
                waitingReason = "playback_active",
                deviceLabel = "Pixel 9"
            )
        ),
        mapper.map(
            previewDownloadEntity(
                itemId = "failed-5",
                title = failed,
                downloadId = "download-failed-5",
                localState = DownloadLocalState.FAILED,
                serverStatus = DownloadServerStatus.FAILED,
                tierName = "720p",
                container = "mp4",
                videoCodec = "h264",
                audioCodec = "aac",
                finalSizeBytes = 0L,
                expectedSizeBytes = 1_100_000_000L,
                error = "network",
                deviceLabel = "Pixel 9"
            )
        ),
        mapper.map(
            previewDownloadEntity(
                itemId = "expired-6",
                title = expired,
                downloadId = "download-expired-6",
                tierName = "720p",
                container = "mp4",
                videoCodec = "h264",
                audioCodec = "aac",
                finalSizeBytes = 0L,
                expectedSizeBytes = 900_000_000L,
                expiresAt = PREVIEW_PAST_EXPIRY,
                deviceLabel = "Pixel 9"
            )
        )
    )
    return DownloadsUiState(content = DownloadsContentState.Loaded(items))
}

@Composable
internal fun previewDownloadsErrorState(): DownloadsUiState = DownloadsUiState(
    content = DownloadsContentState.Error(stringResource(R.string.errors_offline))
)

@Composable
internal fun previewDownloadsPendingDeletionState(): DownloadsUiState = DownloadsUiState(
    content = DownloadsContentState.PendingDeletion
)

@Composable
private fun previewMapper(): DownloadsContentMapper {
    val context = LocalContext.current
    return remember(context) { DownloadsContentMapper(context.applicationContext) }
}

private fun previewDownloadEntity(
    itemId: String,
    title: String,
    downloadId: String,
    localState: DownloadLocalState = DownloadLocalState.READY,
    serverStatus: DownloadServerStatus = DownloadServerStatus.READY,
    tierName: String = "1080p",
    container: String = "mkv",
    videoCodec: String = "hevc",
    audioCodec: String = "opus",
    finalSizeBytes: Long = 2_000_000_000L,
    expectedSizeBytes: Long = finalSizeBytes,
    progressPercent: Double? = null,
    waitingReason: String = "",
    error: String = "",
    expiresAt: Long? = null,
    deviceLabel: String = "Pixel 9",
    hdr: Boolean = false,
    deliveredMode: String = "",
    subtitleTrackId: String = ""
): OfflineDownloadEntity = OfflineDownloadEntity(
    serverKey = "preview-server",
    accountId = "preview-account",
    itemId = itemId,
    title = title,
    filePath = "",
    sizeBytes = finalSizeBytes,
    state = localState.wire,
    createdAt = 0L,
    updatedAt = 0L,
    downloadId = downloadId,
    container = container,
    videoCodec = videoCodec,
    audioCodec = audioCodec,
    tierName = tierName,
    expectedSizeBytes = expectedSizeBytes,
    finalSizeBytes = finalSizeBytes,
    serverStatus = serverStatus,
    progressDone = 0L,
    progressTotal = null,
    progressPercent = progressPercent,
    progressRate = null,
    progressUnit = "bytes",
    waitingReason = waitingReason,
    error = error,
    expiresAt = expiresAt,
    readyAt = null,
    deviceLabel = deviceLabel,
    relativePath = "item-$itemId.mkv",
    localState = localState,
    deletionRequestedAt = null,
    hdr = hdr,
    deliveredMode = deliveredMode,
    subtitleTrackId = subtitleTrackId
)

private const val PREVIEW_FUTURE_EXPIRY = 4_102_444_800_000L
private const val PREVIEW_PAST_EXPIRY = 1_704_067_200_000L

@Preview(name = "Downloads phone populated", widthDp = 411, heightDp = 891)
@Composable
private fun DownloadsPhonePopulatedPreview() {
    DownloadsPreviewShell(previewDownloadsPopulatedState())
}

@Preview(name = "Downloads phone mixed progress", widthDp = 411, heightDp = 891)
@Composable
private fun DownloadsPhoneMixedProgressPreview() {
    DownloadsPreviewShell(previewDownloadsMixedState())
}

@Preview(name = "Downloads phone details", widthDp = 411, heightDp = 891)
@Composable
private fun DownloadsPhoneDetailsPreview() {
    DownloadsPreviewShell(
        state = previewDownloadsPopulatedState(),
        initialDetailsItemId = "ready-0"
    )
}

@Preview(name = "Downloads phone empty", widthDp = 411, heightDp = 891)
@Composable
private fun DownloadsPhoneEmptyPreview() {
    DownloadsPreviewShell(DownloadsUiState(content = DownloadsContentState.Empty))
}

@Preview(name = "Downloads phone error", widthDp = 411, heightDp = 891)
@Composable
private fun DownloadsPhoneErrorPreview() {
    DownloadsPreviewShell(previewDownloadsErrorState())
}

@Preview(name = "Downloads compact landscape", widthDp = 640, heightDp = 360)
@Composable
private fun DownloadsCompactLandscapePreview() {
    DownloadsPreviewShell(previewDownloadsMixedState())
}

@Preview(name = "Downloads tablet portrait", widthDp = 600, heightDp = 960)
@Composable
private fun DownloadsTabletPortraitPreview() {
    DownloadsPreviewShell(previewDownloadsPopulatedState())
}

@Preview(name = "Downloads wide tablet", widthDp = 960, heightDp = 600)
@Composable
private fun DownloadsWideTabletPreview() {
    DownloadsPreviewShell(previewDownloadsPopulatedState())
}

@Preview(
    name = "Downloads Arabic RTL 200 percent",
    widthDp = 411,
    heightDp = 891,
    fontScale = 2f,
    locale = "ar"
)
@Composable
private fun DownloadsArabicRtlLargeTypePreview() {
    DownloadsPreviewShell(
        state = previewDownloadsMixedState(arabic = true),
        rtl = true
    )
}
