package com.instalock

import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

// Debug helper for inspecting Instagram view IDs via `adb logcat -s InstalockLearn:I`.
object Learn {

    private const val TAG = "InstalockLearn"
    private const val WALK_INTERVAL_MS = 700L
    private var lastSignature = ""
    private var lastWalkAt = 0L

    fun log(e: AccessibilityEvent, rootProvider: () -> AccessibilityNodeInfo?) {
        if (e.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED) {
            Log.i(
                TAG,
                "scroll from=${e.fromIndex} to=${e.toIndex} count=${e.itemCount} " +
                    "dx=${e.scrollDeltaX} dy=${e.scrollDeltaY}",
            )
        }

        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastWalkAt < WALK_INTERVAL_MS) return
        lastWalkAt = now

        val root = rootProvider() ?: return
        Log.i(TAG, "evt=${AccessibilityEvent.eventTypeToString(e.eventType)}")

        val ids = linkedSetOf<String>()
        val descs = linkedSetOf<String>()
        root.walk(maxDepth = 30) { n, _ ->
            if (!n.isVisibleToUser) return@walk
            n.viewIdResourceName?.let { id ->
                ids.add(id.removePrefix("${Ig.PKG}:id/") + if (n.isSelected) "*SEL" else "")
            }
            n.contentDescription?.toString()?.takeIf { it.length in 3..90 }?.let(descs::add)
        }

        val signature = ids.joinToString(",")
        if (signature == lastSignature) return
        lastSignature = signature

        val surface = Classifier.classify(root)
        Log.i(TAG, "  surface=$surface")
        Log.i(TAG, "  ids: ${ids.joinToString(" ")}")

        if (surface == Surface.DIRECT ||
            surface == Surface.REEL_VIEWER ||
            surface == Surface.STORY_VIEWER ||
            surface == Surface.COMMENTS_SHEET
        ) {
            Log.i(TAG, "  desc: <redacted: ${descs.size}>")
        } else {
            Log.i(TAG, "  desc: ${descs.take(18).joinToString(" | ")}")
        }
    }
}
