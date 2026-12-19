package com.instalock

import android.view.accessibility.AccessibilityNodeInfo

// Bounces Settings / installer screens that try to disable or remove Instalock,
// while allowing the initial Device Admin activation prompt.
object TamperGuard {

    private val REMOVAL_KEYWORDS = listOf(
        "uninstall",
        "force stop",
        "disable",
        "deactivate",
        "remove",
        "clear data",
        "clear storage",
        "accessibility",
        "installed apps",
        "downloaded apps",
        "appear on top",
        "draw over",
        "display over",
        "app info",
        "permissions",
        "turn off",
        "desinstalar",
        "forzar detención",
        "detener",
        "desactivar",
        "eliminar",
        "borrar datos",
        "accesibilidad",
        "información de la aplicación",
        "permisos",
    )

    private val ACTIVATE_ADMIN_KEYWORDS = listOf(
        "activate",
        "activate this device admin",
        "activar",
        "activar esta aplicación de administración",
        "activar este administrador",
    )

    fun isWatchedPackage(pkg: String?): Boolean =
        pkg != null && pkg in Ig.SETTINGS_PACKAGES

    fun shouldBounce(root: AccessibilityNodeInfo, deviceAdminAlreadyActive: Boolean): Boolean {
        var mentionsInstalock = false
        var hasRemovalControl = false
        var isActivationPrompt = false

        root.walk(maxDepth = 24) { n, _ ->
            if (!n.isVisibleToUser) return@walk

            val text = n.text?.toString()?.lowercase()
            val desc = n.contentDescription?.toString()?.lowercase()

            if (!mentionsInstalock) {
                if ((text != null && (text.contains("instalock") || text.contains("com.instalock"))) ||
                    (desc != null && (desc.contains("instalock") || desc.contains("com.instalock")))
                ) {
                    mentionsInstalock = true
                }
            }
            if (!isActivationPrompt) {
                if ((text != null && ACTIVATE_ADMIN_KEYWORDS.any { text == it || text.startsWith("$it ") }) ||
                    (desc != null && ACTIVATE_ADMIN_KEYWORDS.any { desc == it || desc.startsWith("$it ") })
                ) {
                    isActivationPrompt = true
                }
            }
            if (!hasRemovalControl) {
                if (matchesAny(text, REMOVAL_KEYWORDS) || matchesAny(desc, REMOVAL_KEYWORDS)) {
                    hasRemovalControl = true
                }
            }
        }

        if (isActivationPrompt && !deviceAdminAlreadyActive) return false

        return mentionsInstalock && hasRemovalControl
    }

    private fun matchesAny(s: String?, keywords: List<String>): Boolean {
        if (s.isNullOrEmpty()) return false
        return keywords.any { s.contains(it) }
    }
}
