package com.scd.android

import platform.Foundation.*

internal actual fun starDate(seconds: Long): String = NSDateFormatter().apply {
    if (Prefs.language != "system") locale = NSLocale(localeIdentifier = Prefs.language)
    dateStyle = NSDateFormatterMediumStyle
    timeStyle = NSDateFormatterNoStyle
}.stringFromDate(NSDate.dateWithTimeIntervalSince1970(seconds.toDouble()))
