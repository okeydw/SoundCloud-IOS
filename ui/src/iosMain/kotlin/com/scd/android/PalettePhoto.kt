package com.scd.android

import androidx.compose.runtime.*
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap

@Composable
internal actual fun rememberPalettePhoto(receive: (ImageBitmap) -> Unit): () -> Unit {
    val latest by rememberUpdatedState(receive)
    return { IosImages.pick({ bytes ->
        runCatching { latest(org.jetbrains.skia.Image.makeFromEncoded(bytes).toComposeImageBitmap()) }.isSuccess
    }, {}) }
}
