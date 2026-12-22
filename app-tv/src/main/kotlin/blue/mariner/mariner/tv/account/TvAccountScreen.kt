package blue.mariner.mariner.tv.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import blue.mariner.mariner.core.design.MarinerMetadataRow
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerSectionHeader
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.TvSignedInProfile
import blue.mariner.mariner.tv.components.TvActionButton
import blue.mariner.mariner.tv.components.TvNoticeBanner
import blue.mariner.mariner.tv.components.TvTopBar

@Composable
fun TvAccountScreen(
    profile: TvSignedInProfile,
    noticeMessage: String?,
    onDismissNotice: () -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var confirmSignOut by rememberSaveable { mutableStateOf(false) }
    val stayFocus = remember { FocusRequester() }
    LaunchedEffect(confirmSignOut) {
        if (confirmSignOut) {
            stayFocus.requestFocus()
        }
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        TvTopBar(
            title = stringResource(R.string.tvAccount_title),
            backText = stringResource(R.string.tvCommon_back),
            onBack = onBack
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(MarinerSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(MarinerSpacing.lg)
        ) {
            noticeMessage?.let { message ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
                ) {
                    TvNoticeBanner(message = message)
                    TvActionButton(
                        text = stringResource(R.string.tvCommon_dismiss),
                        onClick = onDismissNotice,
                        primary = false
                    )
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
            ) {
                MarinerSectionHeader(title = stringResource(R.string.tvAccount_profile))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = profile.displayName,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MarinerPalette.TextFoam
                    )
                    if (profile.isAdmin) {
                        Text(
                            text = stringResource(R.string.tvAccount_adminBadge),
                            style = MaterialTheme.typography.labelMedium,
                            color = MarinerPalette.PortLight
                        )
                    }
                }
                MarinerMetadataRow(
                    label = stringResource(R.string.tvAccount_username),
                    value = profile.username
                )
                MarinerMetadataRow(
                    label = stringResource(R.string.tvAccount_server),
                    value = profile.serverUrl
                )
                MarinerMetadataRow(
                    label = stringResource(R.string.tvAccount_role),
                    value = stringResource(
                        if (profile.isAdmin) {
                            R.string.tvAccount_administrator
                        } else {
                            R.string.tvAccount_viewer
                        }
                    )
                )
                if (profile.personaKind.isNotBlank()) {
                    MarinerMetadataRow(
                        label = stringResource(R.string.tvAccount_persona),
                        value = personaLabel(profile.personaKind)
                    )
                }
                MarinerMetadataRow(
                    label = stringResource(R.string.tvAccount_contentLimit),
                    value = profile.maxContentRating?.trim()?.takeIf(String::isNotEmpty)
                        ?: stringResource(R.string.tvAccount_noLimit)
                )
            }
            if (confirmSignOut) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
                ) {
                    MarinerSectionHeader(title = stringResource(R.string.tvAccount_signOutTitle))
                    Text(
                        text = stringResource(R.string.tvAccount_signOutMessage),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
                    ) {
                        TvActionButton(
                            text = stringResource(R.string.tvAccount_staySignedIn),
                            onClick = { confirmSignOut = false },
                            modifier = Modifier.focusRequester(stayFocus),
                            primary = false
                        )
                        TvActionButton(
                            text = stringResource(R.string.tvCommon_signOut),
                            onClick = onSignOut,
                            onClickLabel = stringResource(R.string.tvCommon_signOut)
                        )
                    }
                }
            } else {
                TvActionButton(
                    text = stringResource(R.string.tvCommon_signOut),
                    onClick = { confirmSignOut = true },
                    primary = false,
                    onClickLabel = stringResource(R.string.tvCommon_signOut)
                )
            }
        }
    }
}

@Composable
private fun personaLabel(kind: String): String = when (kind.trim().lowercase()) {
    "standard" -> stringResource(R.string.tvAccount_kindStandard)
    "kid" -> stringResource(R.string.tvAccount_kindKid)
    "grandparent" -> stringResource(R.string.tvAccount_kindGrandparent)
    else -> stringResource(R.string.tvAccount_kindOther)
}
