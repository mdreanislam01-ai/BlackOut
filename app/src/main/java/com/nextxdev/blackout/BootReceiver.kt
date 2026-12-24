package com.nextxdev.blackout

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings

/**
 * Restarts the background floating trigger service after boot or app update,
 * strictly only when the user opted in and still holds overlay permission.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        val prefs = (context.applicationContext as? BlackoutApp)?.prefsManager
            ?: PrefsManager(context)
        val settings = prefs.settings
        val needsService = settings.floatingButtonEnabled || settings.pocketModeEnabled

        if (settings.autoStartOnBoot && needsService && Settings.canDrawOverlays(context)) {
            OverlayService.startService(context)
        }
    }
}
