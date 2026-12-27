package com.scd.android

import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSProcessInfoPowerStateDidChangeNotification
import platform.Foundation.lowPowerModeEnabled

internal actual fun startPlatformBatterySaver(context: PlatformContext, onUpdate: (Boolean) -> Unit) {
    val info = NSProcessInfo.processInfo
    onUpdate(info.lowPowerModeEnabled)
    NSNotificationCenter.defaultCenter.addObserverForName(
        name = NSProcessInfoPowerStateDidChangeNotification,
        `object` = null,
        queue = NSOperationQueue.mainQueue,
    ) { _ ->
        onUpdate(NSProcessInfo.processInfo.lowPowerModeEnabled)
    }
}
