package com.instalock

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

fun AccessibilityNodeInfo.byId(id: String): List<AccessibilityNodeInfo> =
    try {
        findAccessibilityNodeInfosByViewId(id) ?: emptyList()
    } catch (_: Throwable) {
        emptyList()
    }

fun AccessibilityNodeInfo.hasVisible(id: String): Boolean =
    byId(id).any { it.isVisibleToUser }

fun AccessibilityNodeInfo.hasAnyVisible(ids: List<String>): Boolean =
    ids.any { hasVisible(it) }

// Checks the node and direct children because Instagram sometimes puts `selected` on tab_icon.
fun AccessibilityNodeInfo.isSelectedId(id: String): Boolean =
    byId(id).any { node ->
        if (node.isSelected) return@any true
        for (i in 0 until node.childCount) {
            if (node.getChild(i)?.isSelected == true) return@any true
        }
        false
    }

fun AccessibilityNodeInfo.boundsOf(id: String): Rect? =
    byId(id).firstOrNull { it.isVisibleToUser }?.let { n ->
        Rect().also { n.getBoundsInScreen(it) }
    }

// Ignores visibility so chrome covered by our overlay can still be measured.
fun AccessibilityNodeInfo.boundsOfAny(id: String): Rect? =
    (byId(id).firstOrNull { it.isVisibleToUser } ?: byId(id).firstOrNull())?.let { n ->
        Rect().also { n.getBoundsInScreen(it) }
    }

fun AccessibilityNodeInfo.walk(maxDepth: Int = 40, visit: (AccessibilityNodeInfo, Int) -> Unit) {
    fun rec(n: AccessibilityNodeInfo?, d: Int) {
        if (n == null || d > maxDepth) return
        visit(n, d)
        for (i in 0 until n.childCount) rec(n.getChild(i), d + 1)
    }
    rec(this, 0)
}

fun AccessibilityNodeInfo.anyIdContains(
    needles: List<String>,
    visibleOnly: Boolean = true,
): Boolean {
    var found = false
    walk { n, _ ->
        if (found) return@walk
        if (visibleOnly && !n.isVisibleToUser) return@walk
        val vid = n.viewIdResourceName ?: return@walk
        if (needles.any { vid.contains(it) }) found = true
    }
    return found
}

fun AccessibilityNodeInfo.readableLabel(maxDepth: Int = 3): String? {
    val direct = (text ?: contentDescription)?.toString()?.trim()
    if (!direct.isNullOrEmpty()) return direct
    if (maxDepth <= 0) return null
    for (i in 0 until childCount) {
        val child = getChild(i) ?: continue
        val label = child.readableLabel(maxDepth - 1)
        if (!label.isNullOrEmpty()) return label
    }
    return null
}

private val STATIC_CHROME_TOKENS = setOf(
    "like", "liked", "unlike", "comment", "comments", "share", "send", "save",
    "saved", "repost", "more", "more options", "audio", "mute", "unmute",
    "camera", "back", "close", "follow", "following", "reels", "home", "search",
    "explore", "profile", "messages", "direct", "double tap to like",
    "send message", "original audio", "view comments", "add a comment",
)

fun AccessibilityNodeInfo.mediaAuthor(): String {
    for (id in Ig.AUTHOR_IDS) {
        val label = byId(id)
            .firstOrNull { it.isVisibleToUser }
            ?.readableLabel()
            ?.trim()
        if (!label.isNullOrEmpty()) {
            return label.lowercase()
        }
    }
    return ""
}

fun AccessibilityNodeInfo.mediaFingerprint(): String {
    val parts = mutableListOf<String>()
    for (id in Ig.IDENTITY_IDS) {
        byId(id).firstOrNull { it.isVisibleToUser }?.readableLabel()?.let { label ->
            val clean = label.trim()
            if (clean.isNotEmpty() && clean !in parts) parts.add(clean)
        }
    }
    if (parts.isEmpty()) {
        walk(maxDepth = 25) { n, _ ->
            if (parts.size >= 3) return@walk
            if (!n.isVisibleToUser) return@walk
            val raw = (n.contentDescription ?: n.text)?.toString()?.trim() ?: return@walk
            if (raw.length !in 6..180) return@walk
            val lower = raw.lowercase()
            if (lower in STATIC_CHROME_TOKENS) return@walk
            if (STATIC_CHROME_TOKENS.any { lower.startsWith("$it ") && raw.length < 24 }) return@walk
            if (raw !in parts) parts.add(raw)
        }
    }
    return parts.joinToString("|")
}
