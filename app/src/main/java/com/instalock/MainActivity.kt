package com.instalock

import android.annotation.SuppressLint
import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var status: TextView
    private lateinit var accessibilityBtn: Button
    private lateinit var batteryBtn: Button
    private lateinit var adminBtn: Button

    private val adminComponent by lazy {
        ComponentName(this, InstalockAdminReceiver::class.java)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        setContentView(buildUi())
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    @SuppressLint("BatteryLife")
    private fun buildUi(): View {
        val pad = dp(20)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, dp(42), pad, dp(40))
        }

        col.addView(heading("Instalock"))
        col.addView(
            body(
                "Blocks Reels, the home feed, Explore, and instagram.com feeds in browsers. " +
                    "Messages, Search, Stories, Profiles, and single DM reels stay usable.",
            ),
        )

        status = body("").apply { setPadding(0, dp(16), 0, dp(4)) }
        col.addView(status)

        accessibilityBtn = button("Enable Accessibility Service") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        col.addView(accessibilityBtn)

        batteryBtn = button("Disable battery optimization") {
            val intent = Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:$packageName"),
            )
            runCatching { startActivity(intent) }.onFailure {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }
        col.addView(batteryBtn)

        adminBtn = button("Enable uninstall protection") {
            requestDeviceAdmin()
        }
        col.addView(adminBtn)

        col.addView(sectionLabel("Active rules"))
        col.addView(
            body(
                "- Reels tab hidden and blocked\n" +
                    "- Home feed posts covered (stories kept)\n" +
                    "- Explore grid covered (search kept)\n" +
                    "- Sent DM reels locked to one item\n" +
                    "- Browser instagram.com feeds blocked\n" +
                    "- Settings removal guard active",
            ),
        )

        col.addView(sectionLabel("Options"))
        col.addView(
            toggle("Mute blocked content", prefs.muteBlocked) { prefs.muteBlocked = it },
        )
        col.addView(
            body(
                "Mutes audio only while a blocked screen is visible. " +
                    "Messages, profiles, stories, search, and sent DM reels keep normal audio.",
            ),
        )
        col.addView(
            toggle("Allow comments on shared reels", prefs.allowSharedComments) {
                prefs.allowSharedComments = it
            },
        )
        col.addView(
            body(
                "Allows opening and scrolling comments on reels sent in DMs.",
            ),
        )

        return ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0D1014"))
            addView(col)
        }
    }

    private fun requestDeviceAdmin() {
        val dpm = getSystemService(DEVICE_POLICY_SERVICE) as DevicePolicyManager
        if (dpm.isAdminActive(adminComponent)) return
        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                getString(R.string.admin_description),
            )
        }
        runCatching { startActivity(intent) }
    }

    private fun refreshStatus() {
        val svcOn = isServiceEnabled()
        val batOk = isIgnoringBatteryOptimizations()
        val adminOn = isDeviceAdminActive()

        status.text = buildString {
            append("Accessibility: ")
            append(if (svcOn) "on" else "off")
            append("\nBattery optimization: ")
            append(if (batOk) "disabled" else "enabled")
            append("\nUninstall protection: ")
            append(if (adminOn) "on" else "off")
        }

        accessibilityBtn.visibility = if (svcOn) View.GONE else View.VISIBLE
        batteryBtn.visibility = if (batOk) View.GONE else View.VISIBLE
        adminBtn.visibility = if (adminOn) View.GONE else View.VISIBLE
    }

    private fun isServiceEnabled(): Boolean {
        val flat = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        return flat.split(':').any { it.startsWith("$packageName/") }
    }

    private fun isIgnoringBatteryOptimizations(): Boolean {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    private fun isDeviceAdminActive(): Boolean {
        val dpm = getSystemService(DEVICE_POLICY_SERVICE) as DevicePolicyManager
        return dpm.isAdminActive(adminComponent)
    }

    private fun heading(t: String) = TextView(this).apply {
        text = t
        setTextColor(Color.parseColor("#F2F5F7"))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
    }

    private fun sectionLabel(t: String) = TextView(this).apply {
        text = t.uppercase()
        setTextColor(Color.parseColor("#E28058"))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        letterSpacing = 0.14f
        setPadding(0, dp(26), 0, dp(6))
    }

    private fun body(t: String) = TextView(this).apply {
        text = t
        setTextColor(Color.parseColor("#9AA7B2"))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        setPadding(0, dp(6), 0, 0)
    }

    private fun button(t: String, onClick: () -> Unit) = Button(this).apply {
        text = t
        gravity = Gravity.CENTER
        setTextColor(Color.parseColor("#F2F5F7"))
        setBackgroundColor(Color.parseColor("#1D242C"))
        setPadding(dp(14), dp(12), dp(14), dp(12))
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(10) }
    }

    @SuppressLint("UseSwitchCompatOrMaterialCode")
    private fun toggle(t: String, initial: Boolean, onChange: (Boolean) -> Unit) =
        Switch(this).apply {
            text = t
            isChecked = initial
            setTextColor(Color.parseColor("#DCE3E9"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setPadding(0, dp(10), 0, dp(10))
            setOnCheckedChangeListener { _, v -> onChange(v) }
        }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
