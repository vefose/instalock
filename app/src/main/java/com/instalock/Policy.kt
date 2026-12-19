package com.instalock

import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import kotlin.math.abs

sealed class Action {
    object Release : Action()
    data class Cover(val rect: Rect) : Action()
    data class Bounce(
        val reason: String,
        val target: BounceTarget,
        val coverWhileLeaving: Boolean = true,
    ) : Action()
}

enum class BounceTarget {
    BACK,
    FEED_TAB,
}

interface PolicyConfig {
    val blockReelsTab: Boolean
    val blockHomeFeed: Boolean
    val pinSharedMedia: Boolean
    val allowSharedComments: Boolean
    val blockExplore: Boolean
}

class PrefsPolicyConfig(private val prefs: Prefs) : PolicyConfig {
    override val blockReelsTab: Boolean get() = prefs.blockReelsTab
    override val blockHomeFeed: Boolean get() = prefs.blockHomeFeed
    override val pinSharedMedia: Boolean get() = prefs.pinSharedMedia
    override val allowSharedComments: Boolean get() = prefs.allowSharedComments
    override val blockExplore: Boolean get() = prefs.blockExplore
}

class Policy(
    private val config: PolicyConfig,
    private val clock: () -> Long = { SystemClock.uptimeMillis() },
) {
    constructor(prefs: Prefs) : this(PrefsPolicyConfig(prefs))

    var viewerFrom: Surface = Surface.UNKNOWN
        private set

    private var inViewerSession = false
    private var viewerEnteredAt = 0L
    private var anchor: String? = null
    private var anchorAuthor: String? = null
    private var anchorIndex: Int? = null
    private var anchorFromIndex: Int? = null
    private var advanced = false
    private var changedReads = 0
    private var current: Surface = Surface.UNKNOWN
    private var lastKnown: Surface = Surface.UNKNOWN
    private var lastKnownAt = 0L
    private var underlyingSurface: Surface = Surface.UNKNOWN

    fun onSurfaceChanged(now: Surface) {
        if (now != Surface.REEL_VIEWER &&
            now != Surface.COMMENTS_SHEET &&
            now != Surface.UNKNOWN
        ) {
            lastKnown = now
            lastKnownAt = clock()
        }

        if (now != Surface.COMMENTS_SHEET && now != Surface.UNKNOWN) {
            underlyingSurface = now
        }

        if (now == current) return

        when (now) {
            Surface.REEL_VIEWER -> {
                if (!inViewerSession) {
                    inViewerSession = true
                    viewerEnteredAt = clock()
                    viewerFrom = if (clock() - lastKnownAt < PROVENANCE_WINDOW_MS) {
                        lastKnown
                    } else {
                        Surface.UNKNOWN
                    }
                    clearPin()
                }
            }

            // Keep viewer state intact across comments sheets and transient frames.
            Surface.COMMENTS_SHEET, Surface.UNKNOWN -> Unit

            else -> {
                inViewerSession = false
                viewerFrom = Surface.UNKNOWN
                clearPin()
            }
        }

        current = now
    }

    fun onScroll(
        toIndex: Int,
        itemCount: Int,
        scrollDeltaX: Int = 0,
        scrollDeltaY: Int = 0,
        sourceViewId: String? = null,
        fromIndex: Int = -1,
    ) {
        if (!inViewerSession || advanced) return
        if (current == Surface.COMMENTS_SHEET) return
        if (viewerFrom != Surface.DIRECT && viewerFrom != Surface.UNKNOWN) return

        // Ignore horizontal swipes (photo carousels).
        if (scrollDeltaX != 0 && abs(scrollDeltaX) >= abs(scrollDeltaY)) return

        if (sourceViewId != null) {
            val lower = sourceViewId.lowercase()
            if (lower.contains("comment") ||
                lower.contains("carousel") ||
                lower.contains("direct") ||
                lower.contains("thread") ||
                lower.contains("message") ||
                lower.contains("reaction") ||
                lower.contains("emoji") ||
                lower.contains("tray")
            ) {
                return
            }
        }

        if (clock() - viewerEnteredAt < VIEWER_SETTLE_MS) {
            if (toIndex >= 0 && itemCount > 1) anchorIndex = toIndex
            if (fromIndex >= 0 && itemCount > 1) anchorFromIndex = fromIndex
            return
        }

        // Catch vertical pager drags even when ViewPager2 reports toIndex == -1.
        if (abs(scrollDeltaY) >= MIN_VERTICAL_SCROLL_PX) {
            advanced = true
            return
        }

        if (itemCount > 1) {
            if (toIndex >= 0) {
                val a = anchorIndex
                if (a == null) {
                    anchorIndex = toIndex
                } else if (toIndex != a) {
                    advanced = true
                    return
                }
            }
            if (fromIndex >= 0) {
                val af = anchorFromIndex
                if (af == null) {
                    anchorFromIndex = fromIndex
                } else if (fromIndex != af) {
                    advanced = true
                    return
                }
            }
        }
    }

    fun decide(surface: Surface, root: AccessibilityNodeInfo?): Action {
        if (root == null) return Action.Release
        return decideWithSignals(
            surface = surface,
            fingerprint = { root.mediaFingerprint() },
            author = { root.mediaAuthor() },
            coverRect = { keepRail -> computeCoverRect(root, keepRail) },
        )
    }

    internal fun decideWithSignals(
        surface: Surface,
        fingerprint: () -> String,
        author: () -> String,
        coverRect: (keepStoriesRail: Boolean) -> Rect?,
    ): Action = when (surface) {
        Surface.REELS_TAB ->
            if (config.blockReelsTab) Action.Bounce("Reels tab", BounceTarget.FEED_TAB)
            else Action.Release

        Surface.HOME_FEED ->
            if (config.blockHomeFeed) coverRect(true)?.let { Action.Cover(it) } ?: Action.Release
            else Action.Release

        Surface.ALT_FEED ->
            if (config.blockHomeFeed) Action.Bounce("alternate feed", BounceTarget.BACK)
            else Action.Release

        Surface.EXPLORE ->
            if (config.blockExplore) coverRect(false)?.let { Action.Cover(it) } ?: Action.Release
            else Action.Release

        Surface.REEL_VIEWER -> viewer(fingerprint, author)

        Surface.COMMENTS_SHEET -> comments()

        Surface.STORY_VIEWER, Surface.DIRECT, Surface.PROFILE, Surface.SEARCH, Surface.UNKNOWN ->
            Action.Release
    }

    fun blocks(action: Action): Boolean = action !is Action.Release

    private fun comments(): Action {
        if (underlyingSurface == Surface.REELS_TAB && config.blockReelsTab) {
            return Action.Bounce("comments on Reels tab", BounceTarget.BACK)
        }
        if ((underlyingSurface == Surface.HOME_FEED || underlyingSurface == Surface.ALT_FEED) &&
            config.blockHomeFeed
        ) {
            return Action.Bounce("comments on home feed", BounceTarget.BACK)
        }
        if (underlyingSurface == Surface.EXPLORE && config.blockExplore) {
            return Action.Bounce("comments on Explore", BounceTarget.BACK)
        }

        if (inViewerSession || underlyingSurface == Surface.REEL_VIEWER) {
            return if (config.allowSharedComments) {
                Action.Release
            } else {
                Action.Bounce("comments disabled on shared reels", BounceTarget.BACK)
            }
        }

        if (underlyingSurface == Surface.PROFILE && !config.allowSharedComments) {
            return Action.Bounce("comments disabled", BounceTarget.BACK)
        }

        return Action.Release
    }

    private fun viewer(fingerprint: () -> String, author: () -> String): Action = when (viewerFrom) {
        Surface.DIRECT ->
            if (config.pinSharedMedia) pinned(fingerprint, author) else Action.Release

        Surface.PROFILE ->
            if (config.pinSharedMedia) pinnedToAuthor(author, fingerprint) else Action.Release

        Surface.EXPLORE ->
            if (config.blockExplore) Action.Bounce("reel from Explore", BounceTarget.BACK)
            else Action.Release

        Surface.HOME_FEED, Surface.REELS_TAB ->
            Action.Bounce("reel from a blocked surface", BounceTarget.BACK)

        else ->
            if (config.pinSharedMedia || config.blockReelsTab) pinned(fingerprint, author)
            else Action.Release
    }

    private fun pinned(fingerprint: () -> String, author: () -> String): Action {
        if (advanced) {
            return Action.Bounce("scrolled past shared media", BounceTarget.BACK)
        }

        val who = author().trim().lowercase()
        if (who.isNotEmpty()) {
            val lockedWho = anchorAuthor
            if (lockedWho == null) {
                anchorAuthor = who
            } else if (who != lockedWho) {
                advanced = true
                return Action.Bounce("advanced past shared media ($who != $lockedWho)", BounceTarget.BACK)
            }
        }

        val fp = fingerprint()
        if (fp.isBlank()) return Action.Release

        val a = anchor
        if (a == null) {
            anchor = fp
            changedReads = 0
            return Action.Release
        }
        if (fp == a) {
            changedReads = 0
            return Action.Release
        }
        return if (++changedReads >= CONFIRM_READS) {
            advanced = true
            Action.Bounce("advanced past shared media", BounceTarget.BACK)
        } else {
            Action.Release
        }
    }

    private fun pinnedToAuthor(author: () -> String, fingerprint: () -> String): Action {
        val who = author().trim().lowercase()
        if (who.isEmpty()) return pinned(fingerprint, author)

        val lockedAuthor = anchorAuthor
        if (lockedAuthor == null) {
            anchorAuthor = who
            changedReads = 0
            return Action.Release
        }
        if (who == lockedAuthor) {
            changedReads = 0
            return Action.Release
        }
        return if (++changedReads >= CONFIRM_READS) {
            Action.Bounce("drifted to suggested reel ($who != $lockedAuthor)", BounceTarget.BACK)
        } else {
            Action.Release
        }
    }

    private fun computeCoverRect(root: AccessibilityNodeInfo, keepStoriesRail: Boolean): Rect? {
        val screen = Rect().also { root.getBoundsInScreen(it) }
        if (screen.width() <= 0 || screen.height() <= 0) return null

        val rect = Rect(screen)

        if (keepStoriesRail) {
            (root.boundsOfAny(Ig.FEED_ACTION_BAR) ?: root.boundsOfAny(Ig.ACTION_BAR))?.let { bar ->
                if (bar.bottom < rect.bottom) rect.top = maxOf(rect.top, bar.bottom)
            }
            root.boundsOfAny(Ig.REELS_TRAY)?.let { tray ->
                val nearTop = tray.top <= rect.top + TRAY_SLACK_PX
                val adjustedBottom = (tray.bottom - STORY_LIP_PX).coerceAtLeast(rect.top)
                if (nearTop && adjustedBottom in (rect.top + 1) until rect.bottom) {
                    rect.top = adjustedBottom
                }
            }
        } else {
            val searchBar = root.boundsOfAny(Ig.EXPLORE_ACTION_BAR)
                ?: root.boundsOfAny(Ig.EXPLORE_ACTION_BAR_CONTAINER)
                ?: root.boundsOfAny(Ig.SEARCH_EDIT_TEXT)
            if (searchBar != null && searchBar.bottom in (rect.top + 1) until (rect.bottom - MIN_COVER_PX)) {
                rect.top = searchBar.bottom
            }
        }

        if (rect.height() < MIN_COVER_PX) return null
        return rect
    }

    private fun clearPin() {
        anchor = null
        anchorAuthor = null
        anchorIndex = null
        anchorFromIndex = null
        advanced = false
        changedReads = 0
    }

    fun reset() {
        inViewerSession = false
        viewerFrom = Surface.UNKNOWN
        clearPin()
        current = Surface.UNKNOWN
        lastKnown = Surface.UNKNOWN
        lastKnownAt = 0L
        underlyingSurface = Surface.UNKNOWN
    }

    private companion object {
        const val MIN_COVER_PX = 200
        const val TRAY_SLACK_PX = 120
        const val STORY_LIP_PX = 12
        const val PROVENANCE_WINDOW_MS = 4_000L
        const val VIEWER_SETTLE_MS = 650L
        const val MIN_VERTICAL_SCROLL_PX = 40
        const val CONFIRM_READS = 2
    }
}
