package blue.mariner.mariner.discovery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.LocalMarinerThemeSnapshot
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerSpacing

@Composable
internal fun ItemDetailHero(
    detail: ItemDetailUi,
    state: ItemDetailUiState,
    onWatched: ((ItemWatched) -> Unit)?,
    onPlay: ((String, String) -> Unit)?,
    onDownload: ((String, String) -> Unit)?,
    onSubtitles: ((String, String) -> Unit)?,
    onStartParty: ((String, String) -> Unit)?,
    onJoinParty: ((String, String) -> Unit)?,
    onToggleFavorite: (() -> Unit)?,
    onAddToCollection: ((String, String) -> Unit)?,
    viewportWidth: Dp,
    viewportHeight: Dp,
    fontScale: Float
) {
    val displayTitle = detail.title.ifBlank {
        stringResource(R.string.detail_untitled)
    }
    val showRatingText = LocalMarinerThemeSnapshot.current.capabilities.showRatingText
    val separator = stringResource(R.string.common_listSeparator)
    val metadataLine = DetailLayoutMetrics.heroMetadataLine(
        rows = detail.metadata,
        showRatingText = showRatingText,
        separator = separator
    )
    val hasItemAction = onPlay != null ||
        (state.watched != null && onWatched != null) ||
        onDownload != null ||
        onSubtitles != null ||
        onStartParty != null ||
        onJoinParty != null ||
        onToggleFavorite != null ||
        onAddToCollection != null
    val hasActions = detail.id.isNotBlank() && hasItemAction
    val heroBackdrop = detail.backdropPath?.takeIf { it.isNotBlank() } ?: detail.posterPath
    DetailHeroStage(
        backdropPath = heroBackdrop,
        viewportWidth = viewportWidth,
        viewportHeight = viewportHeight,
        testTagPrefix = "item-detail"
    ) {
        DetailHeroLayout(
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            fontScale = fontScale,
            identity = { sideBySide, stackedIdentity ->
                DetailHeroIdentity(
                    title = displayTitle,
                    eyebrow = detail.episodeLabel,
                    metadataLine = metadataLine.takeIf { it.isNotEmpty() },
                    posterPath = detail.posterPath,
                    backdropPath = heroBackdrop,
                    hasArtwork = detail.hasArtwork,
                    viewportWidth = viewportWidth,
                    stacked = stackedIdentity,
                    sideBySide = sideBySide,
                    modifier = Modifier.fillMaxWidth(),
                    testTagPrefix = "item-detail"
                )
            },
            actions = if (hasActions) {
                { columns ->
                    ItemDetailActions(
                        detail = detail,
                        state = state,
                        onWatched = onWatched,
                        onPlay = onPlay,
                        onDownload = onDownload,
                        onSubtitles = onSubtitles,
                        onStartParty = onStartParty,
                        onJoinParty = onJoinParty,
                        onToggleFavorite = onToggleFavorite,
                        onAddToCollection = onAddToCollection,
                        columns = columns,
                        displayTitle = displayTitle,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                null
            }
        )
    }
}

@Composable
internal fun ItemDetailActions(
    detail: ItemDetailUi,
    state: ItemDetailUiState,
    onWatched: ((ItemWatched) -> Unit)?,
    onPlay: ((String, String) -> Unit)?,
    onDownload: ((String, String) -> Unit)?,
    onSubtitles: ((String, String) -> Unit)?,
    onStartParty: ((String, String) -> Unit)?,
    onJoinParty: ((String, String) -> Unit)?,
    onToggleFavorite: (() -> Unit)?,
    onAddToCollection: ((String, String) -> Unit)?,
    columns: Int,
    displayTitle: String,
    modifier: Modifier = Modifier
) {
    val party = state.party
    val favorite = state.favorite
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
    ) {
        if (onPlay != null) {
            val (label, description) = when (state.playAction) {
                DetailPlayAction.Play -> R.string.playback_play to R.string.playback_playItem
                DetailPlayAction.Resume -> R.string.home_resume to R.string.home_resumeItem
                DetailPlayAction.PlayAgain -> R.string.detail_again to R.string.detail_againItem
            }
            val playDescription = stringResource(description, displayTitle)
            MarinerPrimaryButton(
                text = stringResource(label),
                onClick = { onPlay(detail.id, detail.title) },
                leadingIcon = MarinerIcon.Play,
                useBrandAccent = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("item-detail-play")
                    .semantics { contentDescription = playDescription }
            )
        }
        val actionSpecs = mutableListOf<DetailActionSpec>()
        if (state.watched != null && onWatched != null) {
            actionSpecs += watchedAction(state.watched, displayTitle, onWatched)
        }
        if (onDownload != null) {
            actionSpecs += DetailActionSpec(
                text = stringResource(R.string.detail_download),
                contentDescription = stringResource(
                    R.string.detail_downloadItem,
                    displayTitle
                ),
                icon = MarinerIcon.Downloads,
                onClick = { onDownload(detail.id, detail.title) }
            )
        }
        if (onSubtitles != null) {
            actionSpecs += DetailActionSpec(
                text = stringResource(R.string.subtitles_title),
                contentDescription = stringResource(
                    R.string.subtitles_manageDescription,
                    displayTitle
                ),
                icon = MarinerIcon.Subtitles,
                onClick = { onSubtitles(detail.id, detail.title) }
            )
        }
        if (onToggleFavorite != null) {
            actionSpecs += DetailActionSpec(
                text = stringResource(
                    if (detail.favorited) {
                        R.string.detail_unfavorite
                    } else {
                        R.string.detail_favorite
                    }
                ),
                contentDescription = stringResource(
                    if (detail.favorited) {
                        R.string.detail_unfavoriteDescription
                    } else {
                        R.string.detail_favoriteDescription
                    },
                    displayTitle
                ),
                icon = if (detail.favorited) {
                    MarinerIcon.FavoriteFilled
                } else {
                    MarinerIcon.Favorites
                },
                onClick = onToggleFavorite,
                enabled = !favorite.isBusy,
                busy = favorite.isBusy,
                errorMessage = favorite.errorMessage
            )
        }
        if (onAddToCollection != null) {
            actionSpecs += DetailActionSpec(
                text = stringResource(R.string.detail_addToCollection),
                contentDescription = stringResource(
                    R.string.detail_addToCollectionDescription,
                    displayTitle
                ),
                icon = MarinerIcon.Collections,
                onClick = { onAddToCollection(detail.id, detail.title) }
            )
        }
        val hasPartyAction = if (party.existingPartyId != null && onJoinParty != null) {
            actionSpecs += DetailActionSpec(
                text = stringResource(R.string.party_joinParty),
                contentDescription = stringResource(
                    R.string.party_joinPartyFor,
                    displayTitle
                ),
                icon = MarinerIcon.Together,
                onClick = { onJoinParty(detail.id, detail.title) },
                enabled = !party.isBusy,
                busy = party.isBusy,
                errorMessage = party.errorMessage
            )
            true
        } else if (detail.canStartParty && onStartParty != null) {
            actionSpecs += DetailActionSpec(
                text = stringResource(R.string.party_startParty),
                contentDescription = stringResource(
                    R.string.party_startPartyFor,
                    displayTitle
                ),
                icon = MarinerIcon.Together,
                onClick = { onStartParty(detail.id, detail.title) },
                enabled = !party.isBusy,
                busy = party.isBusy,
                errorMessage = party.errorMessage
            )
            true
        } else {
            false
        }
        if (actionSpecs.isNotEmpty()) {
            DetailActionGrid(
                actions = actionSpecs,
                columns = columns
            )
        }
        if (!hasPartyAction) {
            party.errorMessage?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MarinerPalette.Error,
                    modifier = Modifier.semantics {
                        liveRegion = LiveRegionMode.Polite
                    }
                )
            }
        }
    }
}

@Composable
private fun watchedAction(
    status: ItemWatched,
    title: String,
    onWatched: (ItemWatched) -> Unit
): DetailActionSpec {
    val (label, icon) = when {
        status.needsRead -> R.string.detail_checkStatus to MarinerIcon.Refresh
        status.completed -> R.string.detail_markUnwatched to MarinerIcon.Retry
        else -> R.string.detail_markWatched to MarinerIcon.Check
    }
    val text = stringResource(label)
    return DetailActionSpec(
        text = text,
        contentDescription = stringResource(R.string.detail_watchAction, text, title),
        icon = icon,
        onClick = { onWatched(status) },
        enabled = !status.busy,
        busy = status.busy,
        errorMessage = when {
            status.busy -> null
            status.conflict -> stringResource(R.string.detail_statusChanged)
            status.needsRead || status.pending != null ->
                stringResource(R.string.detail_watchFailed)
            else -> null
        }
    )
}
