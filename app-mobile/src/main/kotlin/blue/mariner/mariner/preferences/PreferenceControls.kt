package blue.mariner.mariner.preferences

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import blue.mariner.mariner.R
import blue.mariner.mariner.core.design.MarinerIcon
import blue.mariner.mariner.core.design.MarinerIconGlyph
import blue.mariner.mariner.core.design.MarinerPalette
import blue.mariner.mariner.core.design.MarinerRadius
import blue.mariner.mariner.core.design.MarinerSpacing
import kotlin.math.roundToLong

private const val LARGE_TEXT_SCALE = 1.3f

@Composable
internal fun PreferenceRowCard(
    row: PreferenceRowUi,
    onBooleanChange: (Boolean) -> Unit,
    onNumberChange: (Long) -> Unit,
    onStringChange: (String) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = MarinerSpacing.md, bottom = MarinerSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
    ) {
        val stacked = LocalDensity.current.fontScale >= LARGE_TEXT_SCALE
        val toggle = row.isKnown && row.kind == "bool"
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
        ) {
            Text(
                text = row.label,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                color = MarinerPalette.TextFoam
            )
            if (toggle && !stacked) PreferenceSwitch(row, onBooleanChange)
        }
        when {
            !row.isKnown -> row.displayValue?.let { value ->
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
            toggle -> if (stacked) PreferenceSwitch(row, onBooleanChange)
            row.kind == "percent" || row.kind == "int" -> PreferenceSlider(
                row = row,
                onCommit = onNumberChange
            )
            (row.kind == "language" || row.kind == "oneof") && row.hasOptions ->
                PreferencePicker(
                    row = row,
                    onSelect = onStringChange
                )
            else -> row.displayValue?.let { value ->
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MarinerPalette.OnSurfaceVariant
                )
            }
        }
        row.hint?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.OnSurfaceVariant
            )
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically,
            maxItemsInEachRow = if (stacked) 1 else 2
        ) {
            Text(
                text = row.sourceLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.TextMuted
            )
            PreferenceReset(row, onReset)
        }
        if (row.isBusy) {
            Text(
                text = stringResource(R.string.preferences_saving),
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.TextMuted,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        row.error?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MarinerPalette.Error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
    }
}

@Composable
private fun PreferenceReset(row: PreferenceRowUi, onReset: () -> Unit) {
    TextButton(
        onClick = onReset,
        enabled = !row.isBusy && !row.isDisabled,
        colors = ButtonDefaults.textButtonColors(
            contentColor = MarinerPalette.accessibleContentFor(
                MarinerPalette.SurfaceContainer,
                MarinerPalette.OnSurface
            ),
            disabledContentColor = MarinerPalette.TextMuted
        ),
        modifier = Modifier.heightIn(min = MarinerSpacing.minTouchTarget)
            .semantics { contentDescription = row.resetDescription }
    ) {
        Text(
            stringResource(R.string.preferences_reset),
            style = MaterialTheme.typography.labelLarge
        )
    }
}

@Composable
private fun PreferenceSwitch(row: PreferenceRowUi, onCheckedChange: (Boolean) -> Unit) {
    val checked = row.boolValue ?: false
    val enabled = !row.isBusy && !row.isDisabled
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        modifier = Modifier
            .heightIn(min = MarinerSpacing.minTouchTarget)
            .semantics { contentDescription = row.label },
        colors = SwitchDefaults.colors(
            checkedThumbColor = MarinerPalette.OnPrimary,
            checkedTrackColor = MarinerPalette.Primary,
            uncheckedThumbColor = MarinerPalette.OnSurfaceVariant,
            uncheckedTrackColor = MarinerPalette.SurfaceContainerHigh,
            uncheckedBorderColor = MarinerPalette.Outline
        )
    )
}

@Composable
private fun PreferenceSlider(row: PreferenceRowUi, onCommit: (Long) -> Unit) {
    val lower = row.min ?: 0L
    val upper = maxOf(row.max ?: 100L, lower)
    val initial = (row.intValue ?: row.min ?: 0L).coerceIn(lower, upper)
    if (upper <= lower) {
        val staticText = if (row.kind == "percent") {
            stringResource(R.string.preferences_percentFormat, initial)
        } else {
            stringResource(R.string.preferences_secondsFormat, initial)
        }
        Text(
            text = staticText,
            style = MaterialTheme.typography.bodyMedium,
            color = MarinerPalette.OnSurfaceVariant
        )
        return
    }
    val currentValue = (row.intValue ?: initial).coerceIn(lower, upper)
    var draft by remember(row.key, lower, upper) { mutableFloatStateOf(currentValue.toFloat()) }
    var dragging by remember(row.key, lower, upper) { mutableStateOf(false) }
    val enabled = !row.isBusy && !row.isDisabled
    LaunchedEffect(row.intValue, row.key, lower, upper) {
        if (!dragging) {
            draft = currentValue.toFloat()
        }
    }
    val rounded = draft.roundToLong().coerceIn(lower, upper)
    val valueText = if (row.kind == "percent") {
        stringResource(R.string.preferences_percentFormat, rounded)
    } else {
        stringResource(R.string.preferences_secondsFormat, rounded)
    }
    val range = lower.toFloat()..upper.toFloat()
    val fraction = if (upper > lower) {
        ((draft - lower.toFloat()) / (upper - lower).toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    Column(verticalArrangement = Arrangement.spacedBy(MarinerSpacing.xs)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = MarinerSpacing.minTouchTarget)
                .semantics {
                    contentDescription = row.label
                    stateDescription = valueText
                    if (!enabled) disabled()
                    progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                    setProgress { value ->
                        if (!enabled) {
                            false
                        } else {
                            val clamped = value.coerceIn(0f, 1f)
                            val commitValue = (lower + (upper - lower) * clamped)
                                .roundToLong()
                                .coerceIn(lower, upper)
                            draft = commitValue.toFloat()
                            if (commitValue != currentValue) onCommit(commitValue)
                            true
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Slider(
                value = draft.coerceIn(range.start, range.endInclusive),
                onValueChange = { value ->
                    dragging = true
                    draft = value.coerceIn(range.start, range.endInclusive)
                },
                onValueChangeFinished = {
                    dragging = false
                    val committed = draft.roundToLong().coerceIn(lower, upper)
                    if (committed != currentValue) {
                        onCommit(committed)
                    } else {
                        draft = currentValue.toFloat()
                    }
                },
                enabled = enabled,
                valueRange = range,
                steps = 0,
                modifier = Modifier
                    .fillMaxWidth()
                    .clearAndSetSemantics {},
                colors = SliderDefaults.colors(
                    thumbColor = MarinerPalette.PortLight,
                    activeTrackColor = MarinerPalette.Primary,
                    inactiveTrackColor = MarinerPalette.SurfaceContainerHigh,
                    disabledThumbColor = MarinerPalette.TextMuted,
                    disabledActiveTrackColor = MarinerPalette.OutlineVariant,
                    disabledInactiveTrackColor = MarinerPalette.SurfaceContainerLowest
                )
            )
        }
        Text(
            text = valueText,
            style = MaterialTheme.typography.titleMedium,
            color = MarinerPalette.OnSurface
        )
    }
}

@Composable
private fun PreferencePicker(row: PreferenceRowUi, onSelect: (String) -> Unit) {
    var expanded by remember(row.key) { mutableStateOf(false) }
    val enabled = !row.isBusy && !row.isDisabled
    val current = row.displayValue
        ?: row.options.firstOrNull { it.value == row.stringValue }?.label
        ?: row.stringValue.orEmpty()
    Box(modifier = Modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = MarinerSpacing.minTouchTarget)
                .clip(RoundedCornerShape(MarinerRadius.medium))
                .clickable(
                    enabled = enabled,
                    role = Role.DropdownList,
                    onClick = { expanded = true }
                )
                .semantics {
                    contentDescription = row.label
                    stateDescription = current
                },
            shape = RoundedCornerShape(MarinerRadius.medium),
            color = MarinerPalette.SurfaceContainerHigh
        ) {
            Row(
                modifier = Modifier.padding(
                    horizontal = MarinerSpacing.md,
                    vertical = MarinerSpacing.sm
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MarinerSpacing.sm)
            ) {
                val ink = MarinerPalette.accessibleContentFor(
                    MarinerPalette.SurfaceContainerHigh,
                    if (enabled) MarinerPalette.OnSurface else MarinerPalette.TextMuted
                )
                Text(
                    text = current,
                    style = MaterialTheme.typography.bodyLarge,
                    color = ink,
                    modifier = Modifier.weight(1f)
                )
                Canvas(Modifier.size(MarinerSpacing.lg)) {
                    val tip = Offset(center.x, size.height * 0.7f)
                    for (x in listOf(0.15f, 0.85f)) {
                        drawLine(
                            ink,
                            Offset(size.width * x, size.height * 0.35f),
                            tip,
                            strokeWidth = MarinerSpacing.xs.toPx() / 2,
                            cap = StrokeCap.Round
                        )
                    }
                }
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            row.options.forEach { option ->
                val selected = option.value == row.stringValue
                DropdownMenuItem(
                    text = {
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (selected) {
                                MarinerPalette.PortLightForeground
                            } else {
                                MarinerPalette.OnSurface
                            },
                            textAlign = TextAlign.Start
                        )
                    },
                    trailingIcon = if (selected) {
                        {
                            MarinerIconGlyph(
                                icon = MarinerIcon.Check,
                                tint = MarinerPalette.PortLightForeground,
                                modifier = Modifier.size(MarinerSpacing.xl)
                            )
                        }
                    } else {
                        null
                    },
                    onClick = {
                        expanded = false
                        if (!selected) onSelect(option.value)
                    },
                    modifier = Modifier
                        .heightIn(min = MarinerSpacing.minTouchTarget)
                        .semantics {
                            this.selected = selected
                            role = Role.RadioButton
                        }
                )
            }
        }
    }
}
