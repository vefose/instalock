package com.instalock

import android.view.accessibility.AccessibilityNodeInfo

enum class Surface {
    REELS_TAB,
    HOME_FEED,
    ALT_FEED,
    EXPLORE,
    SEARCH,
    REEL_VIEWER,
    COMMENTS_SHEET,
    STORY_VIEWER,
    DIRECT,
    PROFILE,
    UNKNOWN,
}

object Classifier {

    fun classify(root: AccessibilityNodeInfo?): Surface {
        if (root == null) return Surface.UNKNOWN

        // Stories open on top of the current tab while leaving tab_bar in the tree.
        if (root.hasVisible(Ig.STORY_VIEWER_IDS[0]) ||
            root.hasVisible(Ig.STORY_VIEWER_IDS[1])
        ) {
            return Surface.STORY_VIEWER
        }

        // Comments bottom sheet opens inside MainTabActivity over root_clips_layout.
        if (root.hasAnyVisible(Ig.COMMENT_SHEET_FAST_IDS)) {
            return Surface.COMMENTS_SHEET
        }

        // Use byId().isNotEmpty() because our bottom bar covers tab_bar.
        val hasTabBar = root.byId(Ig.TAB_BAR).isNotEmpty()

        if (hasTabBar) {
            if (root.isActiveSearchScreen()) return Surface.SEARCH

            if (root.hasVisible(Ig.ROOT_CLIPS)) {
                if (root.isSelectedId(Ig.CLIPS_TAB) || root.hasVisible(Ig.CLIPS_ACTION_BAR_TABS)) {
                    return Surface.REELS_TAB
                }
                val ownedByOtherTab = root.isSelectedId(Ig.DIRECT_TAB) ||
                    root.isSelectedId(Ig.PROFILE_TAB) ||
                    root.isSelectedId(Ig.SEARCH_TAB)
                return if (!ownedByOtherTab) Surface.REELS_TAB else Surface.REEL_VIEWER
            }

            if (root.isSelectedId(Ig.DIRECT_TAB)) return Surface.DIRECT

            if (root.hasVisible(Ig.EXPLORE_ACTION_BAR) || root.hasVisible(Ig.EXPLORE_GRID)) {
                return Surface.EXPLORE
            }

            if (root.hasVisible(Ig.PROFILE_FRAGMENT) || root.isSelectedId(Ig.PROFILE_TAB)) {
                return Surface.PROFILE
            }

            if ((root.hasVisible(Ig.FEED_ACTION_BAR) ||
                    root.hasVisible(Ig.REELS_TRAY) ||
                    root.hasVisible(Ig.FEED_LIST)) &&
                !root.isSelectedId(Ig.SEARCH_TAB)
            ) {
                return Surface.HOME_FEED
            }

            if (root.isSelectedId(Ig.SEARCH_TAB)) return Surface.EXPLORE
            if (root.isSelectedId(Ig.CLIPS_TAB)) return Surface.REELS_TAB
            if (root.isSelectedId(Ig.FEED_TAB)) return Surface.HOME_FEED
            return Surface.UNKNOWN
        }

        // Full-screen / modal screens without a bottom tab bar.
        if (root.hasAnyVisible(Ig.STORY_VIEWER_IDS)) return Surface.STORY_VIEWER
        if (root.hasAnyVisible(Ig.COMMENT_SHEET_IDS)) return Surface.COMMENTS_SHEET
        if (root.hasVisible(Ig.ROOT_CLIPS) || root.hasVisible(Ig.CLIPS_VIEWER_CONTAINER)) {
            return Surface.REEL_VIEWER
        }

        if (root.isActiveSearchScreen()) return Surface.SEARCH

        if (root.hasVisible(Ig.EXPLORE_ACTION_BAR) || root.hasVisible(Ig.EXPLORE_GRID)) {
            return Surface.EXPLORE
        }
        if (root.hasVisible(Ig.PROFILE_FRAGMENT) || root.hasVisible(Ig.PROFILE_ACTION_BAR)) {
            return Surface.PROFILE
        }

        if (root.isAlternateFeed()) return Surface.ALT_FEED

        return root.classifyFullScreenWalk()
    }

    private fun AccessibilityNodeInfo.isAlternateFeed(): Boolean {
        if (hasVisible(Ig.PROFILE_FRAGMENT) || hasVisible(Ig.PROFILE_HEADER)) return false
        if (!hasVisible(Ig.ACTION_BAR_BACK)) return false
        val hasFeedShell = hasVisible(Ig.FEED_REFRESH) || hasVisible(Ig.LISTVIEW_PARENT)
        if (!hasFeedShell) return false
        val title = byId(Ig.ACTION_BAR_TITLE)
            .firstOrNull { it.isVisibleToUser }
            ?.let { (it.text ?: it.contentDescription)?.toString()?.trim()?.lowercase() }
        return title != null && title in Ig.ALT_FEED_TITLES
    }

    private fun AccessibilityNodeInfo.isActiveSearchScreen(): Boolean {
        if (hasVisible(Ig.EXPLORE_GRID) || hasVisible(Ig.EXPLORE_ACTION_BAR)) return false
        return hasVisible(Ig.SEARCH_SECTION) ||
            hasVisible(Ig.SEARCH_USER_CONTAINER) ||
            hasVisible(Ig.SEARCH_KEYWORD_TITLE) ||
            (hasVisible(Ig.SEARCH_EDIT_TEXT) && hasVisible(Ig.ACTION_BAR_BACK))
    }

    private fun AccessibilityNodeInfo.classifyFullScreenWalk(): Surface {
        var foundComment = false
        var foundClips = false
        var foundDirect = false

        walk(maxDepth = 30) { n, _ ->
            if (foundComment) return@walk
            if (!n.isVisibleToUser) return@walk
            val vid = n.viewIdResourceName ?: return@walk

            if (Ig.COMMENT_SHEET_MARKERS.any { vid.contains(it) }) {
                foundComment = true
                return@walk
            }
            if (!foundClips && Ig.CLIPS_MARKERS.any { vid.contains(it) }) {
                foundClips = true
            }
            if (!foundDirect && isDirectThreadViewId(vid)) {
                foundDirect = true
            }
        }

        return when {
            foundComment -> Surface.COMMENTS_SHEET
            foundClips -> Surface.REEL_VIEWER
            foundDirect -> Surface.DIRECT
            else -> Surface.UNKNOWN
        }
    }

    private fun isDirectThreadViewId(vid: String): Boolean {
        if (Ig.DIRECT_MARKERS.any { vid.contains(it) }) return true
        if (!vid.startsWith("${Ig.PKG}:id/")) return false
        val name = vid.removePrefix("${Ig.PKG}:id/")
        if (name == "direct_tab" || name.startsWith("direct_share")) return false
        return name.startsWith("direct_") ||
            name.startsWith("message_") ||
            name.startsWith("thread_") ||
            name.startsWith("row_thread") ||
            name.startsWith("inbox_")
    }
}
