package blue.mariner.mariner.playback

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.IntSize

/**
 * Observes pointer cancellation without consuming events so active gestures
 * can tell a real release apart from a canceled one.
 */
internal fun Modifier.onPointerCancel(onCancel: () -> Unit): Modifier =
    then(CancelElement(onCancel))

private data class CancelElement(val onCancel: () -> Unit) : ModifierNodeElement<CancelNode>() {
    override fun create(): CancelNode = CancelNode(onCancel)

    override fun update(node: CancelNode) {
        node.onCancel = onCancel
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "onPointerCancel"
    }
}

private class CancelNode(var onCancel: () -> Unit) :
    Modifier.Node(),
    PointerInputModifierNode {
    override fun onPointerEvent(
        pointerEvent: PointerEvent,
        pass: PointerEventPass,
        bounds: IntSize
    ) = Unit

    override fun onCancelPointerInput() {
        onCancel()
    }
}
