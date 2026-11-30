package com.scd.android

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap

@Composable
internal expect fun rememberPalettePhoto(receive: (ImageBitmap) -> Unit): () -> Unit
