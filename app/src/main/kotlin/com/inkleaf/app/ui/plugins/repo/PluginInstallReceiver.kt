package com.inkleaf.app.ui.plugins.repo

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller

/**
 * Receives the PackageInstaller-Session-Result. At STATUS_PENDING_USER_ACTION must the from OS
 * delivered Confirmation-Intent started are (shows the Install). The Final
 * (installed/cancelled) becomes NOT here evaluated  -  the Plugin-Tab/Browser scans at
 * onResume new (no reliable Cross-Process-Callback).
 */
class PluginInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            confirm?.let { context.startActivity(it) }
        }
    }
}
