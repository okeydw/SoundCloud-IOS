package com.scd.android

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.size.Scale

@Composable
internal fun PreloadWaveArtwork(track: Track?) {
    if (track == null || Prefs.offline) return
    val model = track.visibleArtModel("t500x500") ?: return
    val context = LocalPlatformContext.current
    LaunchedEffect(model, context) {
        val request = ImageRequest.Builder(context).data(model).size(500).scale(Scale.FILL).build()
        SingletonImageLoader.get(context).execute(request)
    }
}
