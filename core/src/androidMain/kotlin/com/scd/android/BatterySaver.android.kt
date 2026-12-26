package com.scd.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.core.content.ContextCompat

internal actual fun startPlatformBatterySaver(context: PlatformContext, onUpdate: (Boolean) -> Unit) {
    val app = context.applicationContext
    val pm = app.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
    val main = Handler(Looper.getMainLooper())
    onUpdate(pm.isPowerSaveMode)
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val active = pm.isPowerSaveMode
            main.post { onUpdate(active) }
        }
    }
    runCatching {
        ContextCompat.registerReceiver(
            app,
            receiver,
            IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }
}
