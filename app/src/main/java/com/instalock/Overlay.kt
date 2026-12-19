package com.instalock

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout

enum class NavTab { HOME, MESSAGES, SEARCH, PROFILE }

// Uses two separate windows: a flat cover panel and a fixed-position bottom bar
// so switching tabs doesn't resize or animate the bottom bar.
class Overlay(
    private val context: Context,
    private val onNavClick: (NavTab) -> Unit = {},
) {

    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val isAccessibilityContext = context is AccessibilityService

    private var coverView: View? = null
    private var coverShownRect: Rect? = null
    private var coverType: Int? = null

    private var pillView: FrameLayout? = null
    private var pillShownRect: Rect? = null
    private var pillShownTab: NavTab? = null
    private var pillType: Int? = null
    private val tabViews = mutableMapOf<NavTab, TabItemViews>()

    private data class TabItemViews(
        val activeBg: View,
        val icon: ImageView,
    )

    fun canDraw(): Boolean = isAccessibilityContext || Settings.canDrawOverlays(context)

    fun isShowing(): Boolean = coverView != null || pillView != null

    fun isCoverShowing(): Boolean = coverView != null

    fun showCover(rect: Rect) {
        if (!canDraw()) return
        if (rect.width() <= 0 || rect.height() <= 0) return

        val copy = Rect(rect)
        val existing = coverView
        if (existing != null) {
            if (coverShownRect != copy) {
                try {
                    wm.updateViewLayout(existing, params(copy, coverType ?: preferredType()))
                    coverShownRect = copy
                    return
                } catch (t: Throwable) {
                    Log.w(TAG, "cover updateViewLayout failed: ${t.message}")
                    hideCover()
                }
            } else {
                return
            }
        }

        val v = buildCoverView()
        if (tryAdd(v, copy, preferredType())) {
            coverView = v
            coverShownRect = copy
            coverType = preferredType()
            return
        }
        val fb = fallbackType()
        if (fb != null && Settings.canDrawOverlays(context)) {
            if (tryAdd(v, copy, fb)) {
                coverView = v
                coverShownRect = copy
                coverType = fb
            }
        }
    }

    fun hideCover() {
        val v = coverView ?: return
        runCatching { wm.removeViewImmediate(v) }
        coverView = null
        coverShownRect = null
        coverType = null
    }

    fun showPill(rect: Rect, activeTab: NavTab) {
        if (!canDraw()) return
        if (rect.width() <= 0 || rect.height() <= 0) return

        val copy = Rect(rect)
        val existing = pillView
        if (existing != null) {
            if (pillShownTab != activeTab) {
                updatePillHighlight(activeTab)
                pillShownTab = activeTab
            }
            if (pillShownRect != copy) {
                try {
                    wm.updateViewLayout(existing, params(copy, pillType ?: preferredType()))
                    pillShownRect = copy
                    return
                } catch (t: Throwable) {
                    Log.w(TAG, "pill updateViewLayout failed: ${t.message}")
                    hidePill()
                }
            } else {
                return
            }
        }

        val v = buildPillView(activeTab)
        if (tryAdd(v, copy, preferredType())) {
            pillView = v
            pillShownRect = copy
            pillShownTab = activeTab
            pillType = preferredType()
            return
        }
        val fb = fallbackType()
        if (fb != null && Settings.canDrawOverlays(context)) {
            if (tryAdd(v, copy, fb)) {
                pillView = v
                pillShownRect = copy
                pillShownTab = activeTab
                pillType = fb
                return
            }
        }
        tabViews.clear()
    }

    fun hidePill() {
        val v = pillView ?: return
        runCatching { wm.removeViewImmediate(v) }
        pillView = null
        pillShownRect = null
        pillShownTab = null
        pillType = null
        tabViews.clear()
    }

    fun hideAll() {
        hideCover()
        hidePill()
    }

    private fun tryAdd(v: View, rect: Rect, windowType: Int): Boolean =
        try {
            wm.addView(v, params(rect, windowType))
            true
        } catch (t: Throwable) {
            Log.w(TAG, "addView(type=$windowType) failed: ${t.message}")
            false
        }

    private fun preferredType(): Int =
        if (isAccessibilityContext && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun fallbackType(): Int? =
        if (preferredType() == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }
        } else {
            null
        }

    private fun params(rect: Rect, windowType: Int) = WindowManager.LayoutParams().apply {
        type = windowType

        flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            fitInsetsTypes = 0
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        format = android.graphics.PixelFormat.OPAQUE
        windowAnimations = 0
        runCatching {
            val field = WindowManager.LayoutParams::class.java.getField("privateFlags")
            val cur = field.getInt(this)
            field.setInt(this, cur or 0x00000040)
        }
        gravity = Gravity.TOP or Gravity.START
        x = rect.left
        y = rect.top
        width = rect.width()
        height = rect.height()
    }

    private fun buildCoverView(): View = View(context).apply {
        setBackgroundColor(Color.parseColor(PANEL_COLOR))
        isClickable = true
        isLongClickable = true
        setOnTouchListener { _, _ -> true }
    }

    private fun buildPillView(activeTab: NavTab): FrameLayout {
        tabViews.clear()

        val root = FrameLayout(context).apply {
            setBackgroundColor(Color.parseColor(PANEL_COLOR))
            isClickable = true
            isLongClickable = true
        }

        val guard = View(context).apply {
            isClickable = true
            isLongClickable = true
            setOnTouchListener { _, _ -> true }
        }
        root.addView(
            guard,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )

        val pillBg = GradientDrawable().apply {
            setColor(Color.parseColor(PILL_BG_COLOR))
            cornerRadius = dp(28).toFloat()
            setStroke(dp(1), Color.parseColor(PILL_BORDER_COLOR))
        }

        val pill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = pillBg
            setPadding(dp(8), dp(6), dp(8), dp(6))
            elevation = dp(4).toFloat()
        }

        val specs = listOf(
            Triple(NavTab.HOME, "Home", R.drawable.ic_nav_home),
            Triple(NavTab.MESSAGES, "Messages", R.drawable.ic_nav_messages),
            Triple(NavTab.SEARCH, "Search", R.drawable.ic_nav_search),
            Triple(NavTab.PROFILE, "Profile", R.drawable.ic_nav_profile),
        )

        for ((tab, title, iconRes) in specs) {
            pill.addView(
                buildTabSlot(tab, title, iconRes),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f),
            )
        }

        root.addView(
            pill,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dp(56),
                Gravity.BOTTOM,
            ).apply {
                leftMargin = dp(22)
                rightMargin = dp(22)
                bottomMargin = dp(14)
            },
        )

        updatePillHighlight(activeTab)
        return root
    }

    private fun buildTabSlot(tab: NavTab, title: String, iconRes: Int): FrameLayout {
        val activeBg = View(context).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor(ACTIVE_SLOT_BG))
                cornerRadius = dp(22).toFloat()
            }
        }

        val icon = ImageView(context).apply {
            setImageResource(iconRes)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }

        val slot = FrameLayout(context).apply {
            isClickable = true
            contentDescription = title
            addView(
                activeBg,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                ).apply {
                    leftMargin = dp(4)
                    rightMargin = dp(4)
                },
            )
            addView(
                icon,
                FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER),
            )
            setOnClickListener { onNavClick(tab) }
        }

        tabViews[tab] = TabItemViews(activeBg = activeBg, icon = icon)
        return slot
    }

    private fun updatePillHighlight(activeTab: NavTab) {
        val activeColor = Color.parseColor(ACTIVE_ICON_COLOR)
        val inactiveColor = Color.parseColor(INACTIVE_ICON_COLOR)
        for ((tab, views) in tabViews) {
            val selected = tab == activeTab
            views.icon.imageTintList = ColorStateList.valueOf(if (selected) activeColor else inactiveColor)
            views.activeBg.visibility = if (selected) View.VISIBLE else View.INVISIBLE
        }
    }

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).toInt()

    private companion object {
        const val TAG = "Instalock"

        const val PANEL_COLOR = "#0D1014"
        const val PILL_BG_COLOR = "#191E24"
        const val PILL_BORDER_COLOR = "#2B333D"
        const val ACTIVE_SLOT_BG = "#28313C"
        const val ACTIVE_ICON_COLOR = "#F5F7FA"
        const val INACTIVE_ICON_COLOR = "#7E8B98"
    }
}
