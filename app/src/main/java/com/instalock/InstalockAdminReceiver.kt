package com.instalock

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent

class InstalockAdminReceiver : DeviceAdminReceiver() {
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        "Disabling this administrator removes uninstall protection for Instalock."
}
