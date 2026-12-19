package com.instalock

import android.content.Context

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("instalock", Context.MODE_PRIVATE)

    // Core blocking rules are always enabled.
    val blockReelsTab: Boolean get() = true
    val blockHomeFeed: Boolean get() = true
    val pinSharedMedia: Boolean get() = true
    val blockExplore: Boolean get() = true
    val blockWebInstagram: Boolean get() = true
    val tamperLock: Boolean get() = true

    fun isTamperLockedNow(): Boolean = tamperLock

    var muteBlocked: Boolean
        get() = sp.getBoolean(K_MUTE, true)
        set(v) = sp.edit().putBoolean(K_MUTE, v).apply()

    var allowSharedComments: Boolean
        get() = sp.getBoolean(K_COMMENTS, true)
        set(v) = sp.edit().putBoolean(K_COMMENTS, v).apply()

    var screenRect: android.graphics.Rect?
        get() = readRect(K_SCREEN)
        set(r) = writeRect(K_SCREEN, r)

    var lastCoverRect: android.graphics.Rect?
        get() = readRect(K_RECT)
        set(r) = writeRect(K_RECT, r)

    var lastTabBarTop: Int
        get() = sp.getInt(K_TAB_TOP, -1)
        set(v) = sp.edit().putInt(K_TAB_TOP, v).apply()

    private fun readRect(key: String): android.graphics.Rect? {
        val v = sp.getString(key, null) ?: return null
        val p = v.split(',').mapNotNull(String::toIntOrNull)
        return if (p.size == 4) android.graphics.Rect(p[0], p[1], p[2], p[3]) else null
    }

    private fun writeRect(key: String, r: android.graphics.Rect?) {
        if (r == null) return
        sp.edit().putString(key, "${r.left},${r.top},${r.right},${r.bottom}").apply()
    }

    val learnMode: Boolean
        get() = sp.getBoolean(K_LEARN, false)

    private companion object {
        const val K_COMMENTS = "allow_shared_comments"
        const val K_MUTE = "mute_blocked"
        const val K_RECT = "last_cover_rect"
        const val K_SCREEN = "screen_rect"
        const val K_TAB_TOP = "last_tab_bar_top"
        const val K_LEARN = "learn_mode"
    }
}
