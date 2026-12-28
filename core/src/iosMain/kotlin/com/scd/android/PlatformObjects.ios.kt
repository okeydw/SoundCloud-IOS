package com.scd.android

actual object StreamInfo {
    private val current = androidx.compose.runtime.mutableStateOf<Pair<String, Quality?>?>(null)

    internal fun playing(urn: String?, tier: Quality?) {
        current.value = urn?.let { it to tier }
    }

    actual fun badge(urn: String?): String {
        val active = current.value
        val tier = if (active != null && active.first == urn) active.second else urn?.let(ServedQuality::of)
        return tier?.badge ?: "?"
    }

    actual fun wasHq(urn: String?): Boolean = badge(urn) in setOf("HQ", "UQ")
}

actual object BlurSupport {
    actual val available: Boolean = true
}

actual object AudioOutput {
    actual val AUTO: String = "auto"
    actual val SPEAKER: String = "speaker"
    actual val WIRED: String = "wired"
    actual val BLUETOOTH: String = "bt"
    actual val USB: String = "usb"
    actual val HDMI: String = "hdmi"
    actual fun outputs(context: PlatformContext): List<OutputDevice> = emptyList()
}

actual object Updater {
    actual var asset: ApkAsset? = null
    actual var state: UpdateState = UpdateState.Idle
    actual var progress: Float = 0f
    actual fun pick(context: PlatformContext, assets: List<ApkAsset>): ApkAsset? = assets.firstOrNull { it.name.endsWith(".ipa", true) }
    actual fun start(context: PlatformContext) {
        asset?.url?.let { openInBrowser(context, it) }
    }
    actual fun cancel() {}
    actual fun install(context: PlatformContext) {}
}


