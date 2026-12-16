package dev.rideguard.detection.accessibility

import android.view.accessibility.AccessibilityNodeInfo
import java.util.ArrayDeque

internal object AccessibilityTextReader {
    private const val MAX_NODES = 350
    private const val MAX_VALUE_CHARS = 180
    private const val MAX_TOTAL_CHARS = 16_000

    @Suppress("DEPRECATION")
    fun read(root: AccessibilityNodeInfo): String {
        val pending = ArrayDeque<AccessibilityNodeInfo>()
        val values = LinkedHashSet<String>()
        pending.add(root)
        var visited = 0
        var totalChars = 0

        fun collect(value: CharSequence?) {
            val normalized = value?.trim()?.take(MAX_VALUE_CHARS)?.toString().orEmpty()
            if (normalized.isEmpty() || totalChars + normalized.length > MAX_TOTAL_CHARS) return
            if (values.add(normalized)) totalChars += normalized.length
        }

        try {
            while (pending.isNotEmpty() && totalChars < MAX_TOTAL_CHARS) {
                val node = pending.removeFirst()
                visited++
                try {
                    collect(node.text)
                    collect(node.contentDescription)
                    // Bound queued nodes too, even for a very wide accessibility tree.
                    val remaining = MAX_NODES - visited - pending.size
                    for (index in 0 until minOf(node.childCount, remaining)) {
                        node.getChild(index)?.let(pending::addLast)
                    }
                } finally {
                    if (node !== root) node.recycle()
                }
            }
        } finally {
            pending.forEach { it.recycle() }
        }
        return values.joinToString("\n")
    }
}
