package com.instalock

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

// Blocks instagram.com home feed, /reels, /reel, and /explore in mobile browsers
// while leaving /direct, /accounts, /stories, /p/, and profile pages usable.
object WebGuard {

    data class Decision(
        val blocked: Boolean,
        val reason: String = "",
        val coverRect: Rect? = null,
    )

    fun isWatchedBrowser(pkg: String?): Boolean =
        pkg != null && pkg in Ig.BROWSER_URL_BARS

    fun evaluate(pkg: String, root: AccessibilityNodeInfo): Decision {
        val barIds = Ig.BROWSER_URL_BARS[pkg] ?: return Decision(false)
        var urlBar: AccessibilityNodeInfo? = null
        var rawUrl: String? = null

        for (id in barIds) {
            val node = root.byId(id).firstOrNull { it.isVisibleToUser } ?: continue
            val text = (node.text ?: node.contentDescription)?.toString()?.trim()
            if (!text.isNullOrEmpty()) {
                urlBar = node
                rawUrl = text
                break
            }
        }
        val url = rawUrl ?: return Decision(false)
        val reason = classifyBlockedUrl(url) ?: return Decision(false)

        val screen = Rect().also { root.getBoundsInScreen(it) }
        val barRect = Rect().also { urlBar?.getBoundsInScreen(it) }
        val top = if (barRect.bottom in (screen.top + 1) until (screen.bottom - 200)) {
            barRect.bottom
        } else {
            screen.top
        }
        val cover = Rect(screen.left, top, screen.right, screen.bottom)
        return Decision(blocked = true, reason = reason, coverRect = cover)
    }

    internal fun classifyBlockedUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim().lowercase()
        if (!trimmed.contains("instagram.com")) return null
        if (trimmed.contains(' ')) return null

        val withoutScheme = trimmed
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("www.")
            .removePrefix("m.")

        if (withoutScheme != "instagram.com" &&
            !withoutScheme.startsWith("instagram.com/") &&
            !withoutScheme.startsWith("instagram.com?") &&
            !withoutScheme.startsWith("instagram.com#")
        ) {
            return null
        }

        val afterHost = withoutScheme.removePrefix("instagram.com")
        val pathOnly = afterHost
            .substringBefore('?')
            .substringBefore('#')
            .trimEnd('/')

        if (pathOnly.startsWith("/direct") ||
            pathOnly.startsWith("/accounts") ||
            pathOnly.startsWith("/stories") ||
            pathOnly.startsWith("/challenge") ||
            pathOnly.startsWith("/consent") ||
            pathOnly.startsWith("/p/")
        ) {
            return null
        }

        return when {
            pathOnly.isEmpty() -> "web Instagram home feed"
            pathOnly == "/reels" || pathOnly.startsWith("/reels/") -> "web Instagram Reels"
            pathOnly == "/reel" || pathOnly.startsWith("/reel/") -> "web Instagram Reel"
            pathOnly == "/explore" || pathOnly.startsWith("/explore/") -> "web Instagram Explore"
            pathOnly.endsWith("/reels") -> "web profile Reels"
            else -> null
        }
    }
}
