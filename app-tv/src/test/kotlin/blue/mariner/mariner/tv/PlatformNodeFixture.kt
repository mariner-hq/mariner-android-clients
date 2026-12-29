package blue.mariner.mariner.tv

import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import androidx.core.view.ViewCompat

internal data class PlatformNodeFixture(
    val text: String?,
    val contentDescription: String?,
    val bounds: Rect,
    val className: String?,
    val clickable: Boolean,
    val enabled: Boolean,
    val focusable: Boolean,
    val focused: Boolean
)

internal fun platformNodes(root: View): List<PlatformNodeFixture> {
    val composeView = findAndroidComposeView(root)
    val delegate = requireNotNull(ViewCompat.getAccessibilityDelegate(composeView))
    val provider = requireNotNull(delegate.getAccessibilityNodeProvider(composeView))
    val nodes = mutableListOf<PlatformNodeFixture>()
    val visited = mutableSetOf<Int>()
    fun visit(id: Int) {
        if (!visited.add(id)) return
        val info = provider.createAccessibilityNodeInfo(id)?.unwrap() ?: return
        val bounds = Rect().also(info::getBoundsInScreen)
        nodes += PlatformNodeFixture(
            text = info.text?.toString(),
            contentDescription = info.contentDescription?.toString(),
            bounds = bounds,
            className = info.className?.toString(),
            clickable = info.isClickable,
            enabled = info.isEnabled,
            focusable = info.isFocusable,
            focused = info.isFocused
        )
        for (childId in childVirtualIds(info)) visit(childId)
    }
    visit(AccessibilityNodeProvider.HOST_VIEW_ID)
    return nodes
}

private fun findAndroidComposeView(root: View): View {
    if (root.javaClass.name.contains("AndroidComposeView")) return root
    if (root is ViewGroup) {
        for (index in 0 until root.childCount) {
            val found = findAndroidComposeView(root.getChildAt(index))
            if (found.javaClass.name.contains("AndroidComposeView")) return found
        }
    }
    return root
}
private fun childVirtualIds(node: AccessibilityNodeInfo): List<Int> {
    val field = AccessibilityNodeInfo::class.java.getDeclaredField("mChildNodeIds")
    field.isAccessible = true
    val array = field.get(node) ?: return emptyList()
    val size = array.javaClass.getMethod("size").invoke(array) as Int
    val get = array.javaClass.getMethod("get", Int::class.javaPrimitiveType)
    return (0 until size).map { index ->
        ((get.invoke(array, index) as Long) ushr 32).toInt()
    }
}
