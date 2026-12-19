package com.instalock

import android.accessibilityservice.AccessibilityService
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kotlin.math.abs

class InstalockService : AccessibilityService() {

    private lateinit var prefs: Prefs
    private lateinit var policy: Policy
    private lateinit var overlay: Overlay
    private lateinit var audio: AudioGuard
    private lateinit var powerManager: PowerManager
    private lateinit var dpm: DevicePolicyManager
    private lateinit var adminComponent: ComponentName

    private val main = Handler(Looper.getMainLooper())
    private val reusableBounds = Rect()
    private var lastBounceAt = 0L
    private var lastHomeSnapAt = 0L
    private var lastCoverAt = 0L
    private var evaluateQueued = false
    private var lastShape = ""
    private var igForeground = false
    private var leftInstagram = true
    private var webBlocked = false
    private var enteredAt = 0L
    private var sawKnownSurface = false
    private var receiverRegistered = false
    private var currentSurface: Surface = Surface.UNKNOWN
    private var pendingOpenSearchUntil = 0L

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                main.removeCallbacks(watchdog)
                releaseAll()
                igForeground = false
                leftInstagram = true
                webBlocked = false
                pendingOpenSearchUntil = 0L
                policy.reset()
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        prefs = Prefs(this)
        policy = Policy(prefs)
        overlay = Overlay(this, ::onOverlayNavClick)
        audio = AudioGuard(this)
        powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        adminComponent = ComponentName(this, InstalockAdminReceiver::class.java)

        if (!receiverRegistered) {
            val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(screenReceiver, filter)
            }
            receiverRegistered = true
        }

        Log.i(TAG, "connected")
        lastCoverAt = SystemClock.uptimeMillis()
        startWatchdog()
    }

    private fun onOverlayNavClick(tab: NavTab) {
        val root = findInstagramRoot(rootInActiveWindow)
        val pill = optimisticPillRect()

        when (tab) {
            NavTab.HOME -> {
                pendingOpenSearchUntil = 0L
                if (root != null) clickNodeById(root, Ig.FEED_TAB)
                if (pill != null) overlay.showPill(pill, NavTab.HOME)
                optimisticHomeCoverRect(pill)?.let {
                    overlay.showCover(it)
                    lastCoverAt = SystemClock.uptimeMillis()
                }
                if (prefs.muteBlocked) audio.setBlocked(true)
                scheduleFollowUps()
            }

            NavTab.MESSAGES -> {
                pendingOpenSearchUntil = 0L
                if (root != null) clickNodeById(root, Ig.DIRECT_TAB)
                overlay.hideCover()
                if (pill != null) overlay.showPill(pill, NavTab.MESSAGES)
                audio.setBlocked(false)
                scheduleFollowUps()
            }

            NavTab.PROFILE -> {
                pendingOpenSearchUntil = 0L
                if (root != null) clickNodeById(root, Ig.PROFILE_TAB)
                overlay.hideCover()
                if (pill != null) overlay.showPill(pill, NavTab.PROFILE)
                audio.setBlocked(false)
                scheduleFollowUps()
            }

            NavTab.SEARCH -> {
                if (currentSurface == Surface.EXPLORE && root != null) {
                    pendingOpenSearchUntil = 0L
                    openSearchInput(root)
                    releaseAll()
                    scheduleFollowUps()
                } else {
                    pendingOpenSearchUntil = SystemClock.uptimeMillis() + 2_500L
                    if (root != null) clickNodeById(root, Ig.SEARCH_TAB)
                    if (pill != null) overlay.showPill(pill, NavTab.SEARCH)
                    optimisticExploreCoverRect(pill)?.let {
                        overlay.showCover(it)
                        lastCoverAt = SystemClock.uptimeMillis()
                    }
                    scheduleFollowUps()
                }
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val e = event ?: return
        val pkg = e.packageName?.toString() ?: return

        if (pkg == packageName) return

        if (pkg == Ig.PKG) {
            if (prefs.learnMode) Learn.log(e) { rootInActiveWindow }

            when (e.eventType) {
                AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                    val srcId = runCatching { e.source?.viewIdResourceName }.getOrNull()
                    if (currentSurface == Surface.HOME_FEED) {
                        val isTray = srcId?.contains("reels_tray") == true
                        val isVerticalDown = !isTray && (
                            (e.scrollDeltaY > 0 && abs(e.scrollDeltaY) > abs(e.scrollDeltaX)) ||
                                (srcId == "android:id/list" && e.fromIndex > 0)
                        )
                        if (isVerticalDown) {
                            findInstagramRoot(rootInActiveWindow)?.let { snapHomeToTop(it) }
                            runEvaluate()
                        } else {
                            scheduleEvaluate()
                        }
                    } else if (currentSurface == Surface.REEL_VIEWER) {
                        val activeRoot = rootInActiveWindow
                        val inCommentsNow = activeRoot != null &&
                            activeRoot.hasAnyVisible(Ig.COMMENT_SHEET_FAST_IDS)
                        if (inCommentsNow) {
                            runEvaluate()
                        } else {
                            policy.onScroll(
                                toIndex = e.toIndex,
                                itemCount = e.itemCount,
                                scrollDeltaX = e.scrollDeltaX,
                                scrollDeltaY = e.scrollDeltaY,
                                sourceViewId = srcId,
                                fromIndex = e.fromIndex,
                            )
                            runEvaluate()
                        }
                    } else {
                        policy.onScroll(
                            toIndex = e.toIndex,
                            itemCount = e.itemCount,
                            scrollDeltaX = e.scrollDeltaX,
                            scrollDeltaY = e.scrollDeltaY,
                            sourceViewId = srcId,
                            fromIndex = e.fromIndex,
                        )
                        scheduleEvaluate()
                    }
                }

                AccessibilityEvent.TYPE_VIEW_CLICKED,
                AccessibilityEvent.TYPE_VIEW_SELECTED,
                -> {
                    val srcId = runCatching { resolveClickedId(e.source) }.getOrNull()
                    onInstagramInteraction(srcId)
                }

                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                    primeCover()
                    runEvaluate()
                    scheduleFollowUps()
                }

                else -> scheduleEvaluate()
            }
            return
        }

        if (prefs.blockWebInstagram && WebGuard.isWatchedBrowser(pkg)) {
            leftInstagram = true
            if (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                runEvaluate()
            } else {
                scheduleEvaluate()
            }
            return
        }

        if (prefs.isTamperLockedNow() && TamperGuard.isWatchedPackage(pkg)) {
            if (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                runEvaluate()
            } else {
                scheduleEvaluate()
            }
            return
        }

        if (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val isIme = pkg.contains("inputmethod") || pkg.contains("honeyboard") || pkg.contains("gboard")
            if (!isIme && (igForeground || webBlocked || overlay.isShowing())) {
                runEvaluate()
            }
        }
    }

    private fun resolveClickedId(node: AccessibilityNodeInfo?): String? {
        var n = node
        var hops = 0
        while (n != null && hops++ < 4) {
            val id = n.viewIdResourceName
            if (id == Ig.DIRECT_TAB ||
                id == Ig.PROFILE_TAB ||
                id == Ig.FEED_TAB ||
                id == Ig.SEARCH_TAB ||
                id == Ig.CLIPS_TAB ||
                id == Ig.TITLE_LOGO ||
                id == Ig.TITLE_LOGO_CHEVRON ||
                id == Ig.SEARCH_EDIT_TEXT ||
                id == Ig.EXPLORE_ACTION_BAR_CONTAINER
            ) {
                return id
            }
            n = n.parent
        }
        return node?.viewIdResourceName
    }

    private fun onInstagramInteraction(srcId: String?) {
        val pill = optimisticPillRect()
        when (srcId) {
            Ig.DIRECT_TAB -> {
                pendingOpenSearchUntil = 0L
                overlay.hideCover()
                if (pill != null) overlay.showPill(pill, NavTab.MESSAGES)
                audio.setBlocked(false)
                scheduleFollowUps()
            }

            Ig.PROFILE_TAB -> {
                pendingOpenSearchUntil = 0L
                overlay.hideCover()
                if (pill != null) overlay.showPill(pill, NavTab.PROFILE)
                audio.setBlocked(false)
                scheduleFollowUps()
            }

            Ig.SEARCH_EDIT_TEXT, Ig.EXPLORE_ACTION_BAR_CONTAINER -> {
                pendingOpenSearchUntil = 0L
                releaseAll()
                scheduleFollowUps()
            }

            Ig.FEED_TAB -> {
                pendingOpenSearchUntil = 0L
                if (pill != null) overlay.showPill(pill, NavTab.HOME)
                optimisticHomeCoverRect(pill)?.let {
                    overlay.showCover(it)
                    lastCoverAt = SystemClock.uptimeMillis()
                }
                if (prefs.muteBlocked) audio.setBlocked(true)
                runEvaluate()
                scheduleFollowUps()
            }

            Ig.SEARCH_TAB -> {
                if (pill != null) overlay.showPill(pill, NavTab.SEARCH)
                optimisticExploreCoverRect(pill)?.let {
                    overlay.showCover(it)
                    lastCoverAt = SystemClock.uptimeMillis()
                }
                if (prefs.muteBlocked) audio.setBlocked(true)
                runEvaluate()
                scheduleFollowUps()
            }

            Ig.CLIPS_TAB -> {
                pendingOpenSearchUntil = 0L
                overlay.hidePill()
                prefs.screenRect?.let {
                    overlay.showCover(it)
                    lastCoverAt = SystemClock.uptimeMillis()
                }
                if (prefs.muteBlocked) audio.setBlocked(true)
                runEvaluate()
                scheduleFollowUps()
            }

            Ig.TITLE_LOGO, Ig.TITLE_LOGO_CHEVRON -> {
                runEvaluate()
                main.postDelayed({ runEvaluate() }, 40L)
                main.postDelayed({ runEvaluate() }, 120L)
                main.postDelayed({ runEvaluate() }, 260L)
            }

            else -> {
                runEvaluate()
                main.postDelayed({ runEvaluate() }, 90L)
            }
        }
    }

    private fun optimisticHomeCoverRect(pill: Rect?): Rect? {
        val last = prefs.lastCoverRect ?: return null
        val bottom = pill?.top ?: last.bottom
        return if (bottom > last.top) Rect(last.left, last.top, last.right, bottom) else last
    }

    private fun optimisticExploreCoverRect(pill: Rect?): Rect? {
        val screen = prefs.screenRect ?: return prefs.lastCoverRect
        val bottom = pill?.top ?: screen.bottom
        return Rect(screen.left, minOf(247, screen.height() / 5), screen.right, bottom)
    }

    private fun optimisticPillRect(): Rect? {
        val screen = prefs.screenRect ?: return null
        val cachedTop = prefs.lastTabBarTop
        val minTop = screen.bottom - dp(80)
        val top = if (cachedTop in (screen.bottom - 360)..minTop) cachedTop else minTop
        return Rect(screen.left, top, screen.right, screen.bottom)
    }

    private fun scheduleFollowUps() {
        main.postDelayed({ runEvaluate() }, 80L)
        main.postDelayed({ runEvaluate() }, 210L)
    }

    private fun primeCover() {
        if (!leftInstagram) return
        if (overlay.isCoverShowing()) return

        val rect = prefs.screenRect ?: prefs.lastCoverRect ?: return
        overlay.hidePill()
        overlay.showCover(rect)
        if (prefs.muteBlocked) audio.setBlocked(true)
        Log.i(TAG, "primed entry blackout $rect")
        enteredAt = SystemClock.uptimeMillis()
        lastCoverAt = enteredAt
        sawKnownSurface = false
        leftInstagram = false
        startWatchdog()
    }

    private fun scheduleEvaluate() {
        if (evaluateQueued) return
        evaluateQueued = true
        main.postDelayed({
            evaluateQueued = false
            runEvaluate()
        }, DEBOUNCE_MS)
    }

    private fun runEvaluate() {
        try {
            evaluate()
        } catch (t: Throwable) {
            Log.w(TAG, "evaluate failed: ${t.message}")
        }
    }

    private fun evaluate() {
        if (::powerManager.isInitialized && !powerManager.isInteractive) {
            releaseAll()
            igForeground = false
            leftInstagram = true
            webBlocked = false
            return
        }

        val active: AccessibilityNodeInfo? = rootInActiveWindow
        val activePkg = active?.packageName?.toString()

        if (prefs.isTamperLockedNow() &&
            active != null &&
            TamperGuard.isWatchedPackage(activePkg)
        ) {
            val adminActive = runCatching { dpm.isAdminActive(adminComponent) }.getOrDefault(false)
            if (TamperGuard.shouldBounce(active, adminActive)) {
                releaseAll()
                igForeground = false
                leftInstagram = true
                webBlocked = false
                bounceRaw("tamper lock")
                return
            }
        }

        val igRoot = findInstagramRoot(active)
        if (igRoot != null) {
            webBlocked = false
            leftInstagram = false
            val popupRoot = active?.takeIf { it != igRoot && activePkg == Ig.PKG }
            evaluateInstagram(igRoot, popupRoot)
            return
        }

        if (igForeground) {
            igForeground = false
            currentSurface = Surface.UNKNOWN
            pendingOpenSearchUntil = 0L
            policy.reset()
        }

        if (prefs.blockWebInstagram &&
            active != null &&
            activePkg != null &&
            WebGuard.isWatchedBrowser(activePkg)
        ) {
            leftInstagram = true
            val web = WebGuard.evaluate(activePkg, active)
            if (web.blocked && web.coverRect != null) {
                webBlocked = true
                overlay.hidePill()
                overlay.showCover(web.coverRect)
                audio.setBlocked(prefs.muteBlocked)
                lastCoverAt = SystemClock.uptimeMillis()
                val shape = "WEB/${web.reason}"
                if (shape != lastShape) {
                    lastShape = shape
                    Log.i(TAG, "blocked (${web.reason}) in $activePkg")
                }
                startWatchdog()
                return
            }
        }

        if (active == null) return

        val isIme = activePkg != null &&
            (activePkg.contains("inputmethod") || activePkg.contains("honeyboard") || activePkg.contains("gboard"))
        if (!isIme) leftInstagram = true

        webBlocked = false
        releaseAll()
    }

    private fun findInstagramRoot(active: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        val screenH = prefs.screenRect?.height() ?: 2000

        var activeIgFallback: AccessibilityNodeInfo? = null
        if (active != null && active.packageName?.toString() == Ig.PKG) {
            active.getBoundsInScreen(reusableBounds)
            val isSmallPopup = reusableBounds.height() < (screenH * 0.65f).toInt() &&
                !active.hasAnyVisible(Ig.COMMENT_SHEET_FAST_IDS)
            if (!isSmallPopup) return active
            activeIgFallback = active
        }

        val allWindows = try {
            windows
        } catch (_: Throwable) {
            null
        } ?: return activeIgFallback

        var igCandidate: AccessibilityNodeInfo? = null
        var bestArea = 0L

        for (w in allWindows) {
            if (w.type == AccessibilityWindowInfo.TYPE_SYSTEM) {
                w.getBoundsInScreen(reusableBounds)
                val pkg = runCatching { w.root?.packageName?.toString() }.getOrNull()
                if (pkg == "com.android.systemui" && reusableBounds.height() > (screenH * 0.75f).toInt()) {
                    return null
                }
                continue
            }

            if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val root = runCatching { w.root }.getOrNull() ?: continue
            if (root.packageName?.toString() == Ig.PKG) {
                w.getBoundsInScreen(reusableBounds)
                if (reusableBounds.width() > 100 && reusableBounds.height() > 100) {
                    val area = reusableBounds.width().toLong() * reusableBounds.height().toLong()
                    if (area >= bestArea) {
                        bestArea = area
                        igCandidate = root
                    }
                }
            }
        }

        return igCandidate ?: activeIgFallback
    }

    private fun evaluateInstagram(
        root: AccessibilityNodeInfo,
        popupRoot: AccessibilityNodeInfo? = null,
    ) {
        igForeground = true
        startWatchdog()

        val winBounds = Rect().also { root.getBoundsInScreen(it) }
        if (winBounds.width() > 0 && winBounds.height() > 0) {
            val prev = prefs.screenRect
            if (prev == null || (winBounds.width() >= prev.width() && winBounds.height() >= prev.height())) {
                prefs.screenRect = winBounds
            }
        }

        val surface = Classifier.classify(root)
        currentSurface = surface
        policy.onSurfaceChanged(surface)
        val action = policy.decide(surface, root)

        if (surface != Surface.UNKNOWN) sawKnownSurface = true

        // Dismiss the Home logo dropdown (Following / Favorites) before it can open a sub-feed.
        if (surface == Surface.HOME_FEED &&
            popupRoot != null &&
            (popupRoot.hasVisible(Ig.CONTEXT_MENU_LIST) || popupRoot.hasVisible(Ig.CONTEXT_MENU))
        ) {
            bounceRaw("home feed menu")
        }

        // Keep Home pinned at top so vertical swipes never scroll the stories rail away.
        val homeScrolledDown = surface == Surface.HOME_FEED && isHomeScrolledDown(root)
        if (homeScrolledDown) {
            snapHomeToTop(root)
        }

        if (surface == Surface.EXPLORE &&
            SystemClock.uptimeMillis() < pendingOpenSearchUntil
        ) {
            if (openSearchInput(root)) {
                pendingOpenSearchUntil = 0L
                main.postDelayed({ runEvaluate() }, 100L)
            }
        } else if (surface == Surface.SEARCH) {
            pendingOpenSearchUntil = 0L
        }

        val shape = "$surface/${action.javaClass.simpleName}"
        if (shape != lastShape) {
            lastShape = shape
            Log.i(TAG, "surface=$surface -> ${action.javaClass.simpleName}")
        }

        val holdingEntryBlackout = action is Action.Release &&
            surface == Surface.UNKNOWN &&
            !sawKnownSurface &&
            overlay.isCoverShowing() &&
            SystemClock.uptimeMillis() - enteredAt < ENTRY_GRACE_MS

        audio.setBlocked(prefs.muteBlocked && (policy.blocks(action) || holdingEntryBlackout))

        val pillRect = pillOverlayRect(root, winBounds)

        when (action) {
            is Action.Release -> {
                if (holdingEntryBlackout) {
                    startWatchdog()
                } else {
                    overlay.hideCover()
                    val pillTab = clonedPillTabFor(surface)
                    if (pillTab != null && pillRect != null) {
                        overlay.showPill(pillRect, pillTab)
                    } else {
                        overlay.hidePill()
                    }
                }
            }

            is Action.Cover -> {
                val navTab = when (surface) {
                    Surface.HOME_FEED -> NavTab.HOME
                    Surface.EXPLORE -> NavTab.SEARCH
                    else -> null
                }
                if (navTab != null && pillRect != null) {
                    val flushCover = Rect(
                        action.rect.left,
                        action.rect.top,
                        action.rect.right,
                        minOf(action.rect.bottom, pillRect.top),
                    )
                    overlay.showPill(pillRect, navTab)
                    if (flushCover.height() > 0) overlay.showCover(flushCover) else overlay.hideCover()
                    if (surface == Surface.HOME_FEED && !homeScrolledDown) {
                        prefs.lastCoverRect = flushCover
                    }
                } else {
                    overlay.hidePill()
                    overlay.showCover(action.rect)
                    if (surface == Surface.HOME_FEED && !homeScrolledDown) {
                        prefs.lastCoverRect = action.rect
                    }
                }
                lastCoverAt = SystemClock.uptimeMillis()
                startWatchdog()
            }

            is Action.Bounce -> {
                overlay.hidePill()
                val coverRect = winBounds.takeIf { it.width() > 0 && it.height() > 0 }
                    ?: prefs.screenRect
                if (action.coverWhileLeaving && coverRect != null) {
                    overlay.showCover(coverRect)
                    lastCoverAt = SystemClock.uptimeMillis()
                    startWatchdog()
                } else {
                    overlay.hideCover()
                }
                bounce(action, root)
            }
        }
    }

    private fun clonedPillTabFor(surface: Surface): NavTab? = when (surface) {
        Surface.DIRECT -> NavTab.MESSAGES
        Surface.PROFILE -> NavTab.PROFILE
        else -> null
    }

    private fun pillOverlayRect(root: AccessibilityNodeInfo, winBounds: Rect): Rect? {
        if (winBounds.width() <= 0 || winBounds.height() <= 0) return null
        if (root.hasAnyVisible(Ig.DIRECT_COMPOSER_IDS)) return null

        val tabBounds = root.boundsOfAny(Ig.TAB_BAR) ?: return null
        val onScreen = tabBounds.left >= -20 &&
            tabBounds.right <= winBounds.right + 20 &&
            tabBounds.height() >= 60 &&
            tabBounds.top > winBounds.bottom - 360 &&
            tabBounds.bottom <= winBounds.bottom + 20
        if (!onScreen) return null

        val minTop = winBounds.bottom - dp(80)
        val top = minOf(tabBounds.top, minTop)
        prefs.lastTabBarTop = top
        return Rect(winBounds.left, top, winBounds.right, winBounds.bottom)
    }

    private fun isHomeScrolledDown(root: AccessibilityNodeInfo): Boolean {
        val tray = root.boundsOfAny(Ig.REELS_TRAY) ?: return true
        val actBar = root.boundsOfAny(Ig.ACTION_BAR)
        val feedBar = root.boundsOfAny(Ig.FEED_ACTION_BAR)
        val slack = dp(8)
        if (actBar != null) {
            if (tray.top < actBar.bottom - slack) return true
            if (feedBar != null && feedBar.bottom < actBar.bottom - slack) return true
            return false
        }
        if (feedBar != null && feedBar.height() < dp(40)) return true
        val barBottom = feedBar?.bottom ?: dp(84)
        return tray.top < barBottom - slack
    }

    private fun snapHomeToTop(root: AccessibilityNodeInfo) {
        val now = SystemClock.uptimeMillis()
        if (now - lastHomeSnapAt < HOME_SNAP_COOLDOWN_MS) return
        lastHomeSnapAt = now
        val scrolled = scrollNodeBackward(root, "android:id/list") ||
            scrollNodeBackward(root, Ig.FEED_LIST)
        val clicked = clickNodeById(root, Ig.FEED_TAB)
        Log.i(TAG, "snapped home feed to top scroll=$scrolled tab=$clicked")
        main.postDelayed({ runEvaluate() }, 150L)
        main.postDelayed({ runEvaluate() }, 350L)
        main.postDelayed({ runEvaluate() }, 600L)
    }

    private fun scrollNodeBackward(root: AccessibilityNodeInfo, id: String): Boolean {
        val nodes = runCatching { root.findAccessibilityNodeInfosByViewId(id) }.getOrNull().orEmpty()
        val ordered = nodes.sortedByDescending { it.isVisibleToUser }
        for (n in ordered) {
            if (n.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) return true
        }
        return false
    }

    private fun openSearchInput(root: AccessibilityNodeInfo): Boolean =
        clickNodeById(root, Ig.SEARCH_EDIT_TEXT) ||
            clickNodeById(root, Ig.EXPLORE_ACTION_BAR_CONTAINER) ||
            clickNodeById(root, Ig.EXPLORE_ACTION_BAR)

    private fun releaseAll() {
        overlay.hideAll()
        audio.setBlocked(false)
    }

    private fun bounceRaw(reason: String) {
        val now = SystemClock.uptimeMillis()
        if (now - lastBounceAt < BOUNCE_COOLDOWN_MS) return
        lastBounceAt = now
        val done = performGlobalAction(GLOBAL_ACTION_BACK)
        Log.i(TAG, "bounced ($reason) via BACK ok=$done")
    }

    private fun bounce(action: Action.Bounce, root: AccessibilityNodeInfo?) {
        val now = SystemClock.uptimeMillis()
        if (now - lastBounceAt < BOUNCE_COOLDOWN_MS) return
        lastBounceAt = now

        val done = when (action.target) {
            BounceTarget.FEED_TAB -> {
                val tree = root ?: rootInActiveWindow
                (tree != null && clickNodeById(tree, Ig.FEED_TAB)) ||
                    performGlobalAction(GLOBAL_ACTION_BACK)
            }
            BounceTarget.BACK -> performGlobalAction(GLOBAL_ACTION_BACK)
        }
        Log.i(TAG, "bounced (${action.reason}) via ${action.target} ok=$done")
    }

    private fun clickNodeById(root: AccessibilityNodeInfo, viewId: String): Boolean {
        val target = root.byId(viewId).firstOrNull() ?: return false
        var n: AccessibilityNodeInfo? = target
        var hops = 0
        while (n != null && hops++ < 5) {
            if (n.isClickable && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            n = n.parent
        }
        return target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private fun startWatchdog() {
        main.removeCallbacks(watchdog)
        val blocking = currentSurface == Surface.HOME_FEED ||
            currentSurface == Surface.EXPLORE ||
            currentSurface == Surface.REELS_TAB ||
            webBlocked
        val delay = if (blocking) WATCHDOG_MS else HEARTBEAT_MS
        main.postDelayed(watchdog, delay)
    }

    private val watchdog = Runnable {
        runEvaluate()
        if (igForeground ||
            webBlocked ||
            overlay.isShowing() ||
            SystemClock.uptimeMillis() - lastCoverAt < WATCHDOG_LINGER_MS
        ) {
            startWatchdog()
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onInterrupt() {
        if (::overlay.isInitialized) releaseAll()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        main.removeCallbacksAndMessages(null)
        if (receiverRegistered) {
            runCatching { unregisterReceiver(screenReceiver) }
            receiverRegistered = false
        }
        if (::overlay.isInitialized) overlay.hideAll()
        if (::audio.isInitialized) audio.destroy()
        if (::policy.isInitialized) policy.reset()
        Log.i(TAG, "unbound")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        if (receiverRegistered) {
            runCatching { unregisterReceiver(screenReceiver) }
            receiverRegistered = false
        }
        if (::overlay.isInitialized) overlay.hideAll()
        if (::audio.isInitialized) audio.destroy()
        super.onDestroy()
    }

    private companion object {
        const val TAG = "Instalock"

        const val DEBOUNCE_MS = 25L
        const val BOUNCE_COOLDOWN_MS = 650L
        const val HOME_SNAP_COOLDOWN_MS = 250L
        const val WATCHDOG_MS = 200L
        const val WATCHDOG_LINGER_MS = 3_000L
        const val HEARTBEAT_MS = 350L
        const val ENTRY_GRACE_MS = 1_200L
    }
}
