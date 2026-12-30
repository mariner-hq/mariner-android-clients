package blue.mariner.mariner.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerPrimaryButton
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSecondaryButton
import blue.mariner.mariner.core.design.MarinerSpacing
import blue.mariner.mariner.core.design.PortLightHorizon

/** Modal full-screen host that hides and blocks the underlying screen while the tour is open. */
@Composable
internal fun WelcomeTourHost(
    showTour: Boolean,
    isSaving: Boolean,
    saveFailed: Boolean,
    onFinish: () -> Unit,
    onRetrySave: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (showTour) {
                        Modifier.clearAndSetSemantics {}
                    } else {
                        Modifier
                    }
                )
        ) {
            content()
        }
        if (showTour) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(showTour) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent().changes.forEach { it.consume() }
                            }
                        }
                    }
            )
            WelcomeTour(
                isSaving = isSaving,
                saveFailed = saveFailed,
                onFinish = onFinish,
                onRetrySave = onRetrySave
            )
        }
    }
}

/** Full-screen modal five-step welcome tour with calm transitions and accessible controls. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WelcomeTour(
    isSaving: Boolean,
    saveFailed: Boolean,
    onFinish: () -> Unit,
    onRetrySave: () -> Unit,
    modifier: Modifier = Modifier
) {
    var progress by remember { mutableStateOf(WelcomeTourProgress()) }
    val layoutDirection = LocalLayoutDirection.current
    val focusRequester = remember { FocusRequester() }
    val steps = listOf(
        TourStep(
            stringResource(R.string.onboarding_step1Title),
            stringResource(R.string.onboarding_step1Body)
        ),
        TourStep(
            stringResource(R.string.onboarding_step2Title),
            stringResource(R.string.onboarding_step2Body)
        ),
        TourStep(
            stringResource(R.string.onboarding_step3Title),
            stringResource(R.string.onboarding_step3Body)
        ),
        TourStep(
            stringResource(R.string.onboarding_step4Title),
            stringResource(R.string.onboarding_step4Body)
        ),
        TourStep(
            stringResource(R.string.onboarding_step5Title),
            stringResource(R.string.onboarding_step5Body)
        )
    )
    val current = steps[progress.stepIndex.coerceIn(0, steps.lastIndex)]
    val stepDescription = stringResource(
        R.string.onboarding_stepOf,
        progress.stepNumber,
        progress.stepCount
    )

    fun back() {
        if (isSaving) return
        val next = progress.snapshot()
        next.back()
        progress = next
    }

    fun handleBackOrFinish() {
        if (isSaving) return
        if (progress.stepIndex > 0) {
            back()
        } else {
            onFinish()
        }
    }

    fun advance() {
        if (isSaving) return
        val next = progress.snapshot()
        if (next.next()) {
            onFinish()
        } else {
            progress = next
        }
    }

    fun handleCommand(command: WelcomeTourProgress.Command) {
        when (command) {
            WelcomeTourProgress.Command.Next -> advance()
            WelcomeTourProgress.Command.Back -> back()
            WelcomeTourProgress.Command.Finish -> if (!isSaving) onFinish()
        }
    }

    LaunchedEffect(focusRequester) {
        focusRequester.requestFocus()
    }

    val tourTitle = stringResource(R.string.onboarding_title)
    Dialog(
        onDismissRequest = { handleBackOrFinish() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        )
    ) {
        BackHandler { handleBackOrFinish() }
        val scroll = key(progress.stepIndex) { rememberScrollState() }
        val height = LocalWindowInfo.current.containerDpSize.height
        val markSize = (height / 9).coerceIn(
            MarinerSpacing.authMarkMinSize,
            MarinerSpacing.minTouchTarget * 2
        )
        Surface(
            modifier = modifier
                .fillMaxSize()
                .semantics { paneTitle = tourTitle },
            color = MarinerPalette.Background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .focusRequester(focusRequester)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        val key = when (event.key) {
                            Key.DirectionLeft -> WelcomeTourProgress.Key.LeftArrow
                            Key.DirectionRight -> WelcomeTourProgress.Key.RightArrow
                            Key.Escape -> WelcomeTourProgress.Key.Escape
                            else -> return@onPreviewKeyEvent false
                        }
                        if (isSaving) return@onPreviewKeyEvent false
                        handleCommand(
                            progress.command(
                                key,
                                layoutDirection == LayoutDirection.Rtl
                            )
                        )
                        true
                    }
                    .verticalScroll(scroll),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(
                    MarinerSpacing.lg,
                    Alignment.CenterVertically
                )
            ) {
                PortLightHorizon(
                    modifier = Modifier.height(
                        (height / 3).coerceIn(markSize, MarinerSpacing.authBrandMaxWidth)
                    ),
                    markSize = markSize,
                    contentDescription = stringResource(R.string.app_name)
                )
                Column(
                    modifier = Modifier.widthIn(max = MarinerSpacing.authFormMaxWidth)
                        .fillMaxWidth()
                        .padding(horizontal = MarinerSpacing.xl)
                        .padding(bottom = MarinerSpacing.xl),
                    verticalArrangement = Arrangement.spacedBy(MarinerSpacing.md)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
                    ) {
                        Text(
                            text = tourTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = MarinerPalette.OnSurfaceVariant,
                            modifier = Modifier.weight(1f).semantics { heading() }
                        )
                        Text(
                            text = stepDescription,
                            style = MaterialTheme.typography.labelLarge,
                            color = MarinerPalette.TextMuted,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                        )
                    }
                    Row(
                        modifier = Modifier.clearAndSetSemantics {},
                        horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        repeat(progress.stepCount) { index ->
                            val active = index == progress.stepIndex
                            Box(
                                modifier = Modifier
                                    .height(MarinerSpacing.xs)
                                    .weight(if (active) 2f else 1f)
                                    .clip(RoundedCornerShape(MarinerRadius.xs))
                                    .background(
                                        if (active) {
                                            MarinerPalette.Accent
                                        } else {
                                            MarinerPalette.OutlineVariant
                                        }
                                    )
                            )
                        }
                    }
                    Text(
                        text = current.title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MarinerPalette.TextFoam,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(
                        text = current.body,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MarinerPalette.OnSurfaceVariant
                    )
                    if (saveFailed) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { liveRegion = LiveRegionMode.Polite },
                            shape = RoundedCornerShape(MarinerRadius.medium),
                            color = MarinerPalette.SurfaceContainerLow,
                            border = BorderStroke(
                                width = MarinerSpacing.xs / 2,
                                color = MarinerPalette.Error
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(MarinerSpacing.md),
                                verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
                            ) {
                                Text(
                                    text = stringResource(R.string.onboarding_saveError),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MarinerPalette.Error
                                )
                                MarinerSecondaryButton(
                                    text = stringResource(R.string.common_tryAgain),
                                    onClick = onRetrySave,
                                    enabled = !isSaving
                                )
                            }
                        }
                    }
                    MarinerPrimaryButton(
                        text = stringResource(
                            if (progress.isLastStep) {
                                R.string.onboarding_done
                            } else {
                                R.string.onboarding_next
                            }
                        ),
                        onClick = ::advance,
                        enabled = !isSaving,
                        loading = isSaving,
                        modifier = Modifier.fillMaxWidth()
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(
                            MarinerSpacing.sm,
                            Alignment.CenterHorizontally
                        ),
                        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
                    ) {
                        if (progress.stepIndex > 0) {
                            MarinerSecondaryButton(
                                text = stringResource(R.string.onboarding_back),
                                onClick = ::back,
                                enabled = !isSaving
                            )
                        }
                        MarinerSecondaryButton(
                            text = stringResource(R.string.onboarding_skip),
                            onClick = onFinish,
                            enabled = !isSaving
                        )
                    }
                }
            }
        }
    }
}

private data class TourStep(val title: String, val body: String)
