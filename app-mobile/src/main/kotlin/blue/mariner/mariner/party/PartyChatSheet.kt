package blue.mariner.mariner.party

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.MarinerTopBar
import blue.mariner.mariner.core.playback.party.PartyChatPolicy

@Composable
internal fun PartyChatSheet(
    chat: PartyChatUiState,
    viewerId: String,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onReaction: (String) -> Unit,
    onClose: () -> Unit,
    enabled: Boolean = true
) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MarinerPalette.Background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                MarinerTopBar(
                    title = stringResource(R.string.party_chatTitle),
                    actionText = stringResource(R.string.playback_close),
                    onAction = onClose
                )
                ChatMessageList(
                    chat = chat,
                    viewerId = viewerId,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
                ReactionStrip(
                    pending = chat.pendingCount > 0,
                    enabled = enabled,
                    onReaction = onReaction
                )
                if (chat.sendFailed) {
                    Text(
                        text = stringResource(R.string.party_chatSendFailed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MarinerPalette.Error,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = MarinerSpacing.md)
                            .semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
                ChatComposer(
                    chat = chat,
                    enabled = enabled,
                    onDraftChange = onDraftChange,
                    onSend = onSend
                )
            }
        }
    }
}

@Composable
private fun ChatMessageList(
    chat: PartyChatUiState,
    viewerId: String,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    LaunchedEffect(chat.messages.lastOrNull()?.id) {
        if (chat.messages.isNotEmpty()) {
            listState.scrollToItem(chat.messages.lastIndex)
        }
    }
    if (chat.messages.isEmpty()) {
        Box(
            modifier = modifier.padding(MarinerSpacing.lg),
            contentAlignment = Alignment.TopStart
        ) {
            Text(
                text = stringResource(R.string.party_chatEmptyRoom),
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.TextMuted
            )
        }
    } else {
        LazyColumn(
            state = listState,
            modifier = modifier,
            contentPadding = PaddingValues(MarinerSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            items(chat.messages, key = { it.id }) { message ->
                PartyChatMessageRow(message = message, viewerId = viewerId)
            }
        }
    }
}

@Composable
private fun ReactionStrip(pending: Boolean, enabled: Boolean, onReaction: (String) -> Unit) {
    val emojis = PartyChatPolicy.REACTION_EMOJIS
    val blocked = pending || !enabled
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MarinerSpacing.md, vertical = MarinerSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)
    ) {
        emojis.chunked(5).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                row.forEach { emoji ->
                    val label = stringResource(R.string.party_chatReactWithFormat, emoji)
                    Box(
                        modifier = Modifier
                            .size(MarinerSpacing.minTouchTarget)
                            .clip(RoundedCornerShape(MarinerRadius.medium))
                            .clickable(
                                enabled = !blocked,
                                role = Role.Button,
                                onClick = { onReaction(emoji) }
                            )
                            .semantics {
                                contentDescription = label
                                if (blocked) disabled()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = emoji,
                            style = MaterialTheme.typography.titleLarge,
                            color = MarinerPalette.TextFoam
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatComposer(
    chat: PartyChatUiState,
    enabled: Boolean,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit
) {
    val canSend = enabled &&
        PartyChatPolicy.normalizedText(chat.draft) != null &&
        chat.pendingCount == 0
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(MarinerSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedTextField(
            value = chat.draft,
            onValueChange = onDraftChange,
            enabled = enabled,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = MarinerSpacing.minTouchTarget),
            placeholder = {
                Text(
                    text = stringResource(R.string.party_chatPlaceholder),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            textStyle = MaterialTheme.typography.bodyLarge,
            maxLines = 4,
            shape = RoundedCornerShape(MarinerRadius.medium),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { if (canSend) onSend() }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = MarinerPalette.OnSurface,
                unfocusedTextColor = MarinerPalette.OnSurface,
                focusedContainerColor = MarinerPalette.SurfaceContainerLow,
                unfocusedContainerColor = MarinerPalette.SurfaceContainerLow,
                cursorColor = MarinerPalette.PortLight,
                focusedBorderColor = MarinerPalette.PortLight,
                unfocusedBorderColor = MarinerPalette.Outline,
                focusedPlaceholderColor = MarinerPalette.TextMuted,
                unfocusedPlaceholderColor = MarinerPalette.TextMuted
            )
        )
        val sendDescription = stringResource(R.string.party_send)
        val sendText = if (chat.pendingCount > 0) {
            stringResource(R.string.party_chatPending, chat.pendingCount)
        } else {
            sendDescription
        }
        MarinerPrimaryButton(
            text = sendText,
            onClick = onSend,
            enabled = canSend,
            modifier = Modifier.semantics { contentDescription = sendDescription }
        )
    }
}
