package com.scd.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.scd.android.res.Res
import com.scd.android.res.cancel
import com.scd.android.res.ic_image
import com.scd.android.res.local_audio_artist
import com.scd.android.res.local_audio_edit
import com.scd.android.res.local_audio_failed
import com.scd.android.res.local_audio_pick_cover
import com.scd.android.res.local_audio_saved
import com.scd.android.res.local_audio_title
import com.scd.android.res.save
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun LocalTrackEditDialog(track: Track, onDismiss: () -> Unit, onSaved: (Track) -> Unit = {}) {
    val context = LocalAppContext.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    var title by remember(track.urn) { mutableStateOf(track.title) }
    var artist by remember(track.urn) { mutableStateOf(track.displayArtist) }
    var coverBytes by remember(track.urn) { mutableStateOf<ByteArray?>(null) }
    var busy by remember { mutableStateOf(false) }

    val pickCover: () -> Unit = {
        LocalAudio.pickImage?.invoke { bytes -> coverBytes = bytes }
    }

    AppDialog(onDismiss) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(Res.string.local_audio_edit), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(scheme.surfaceVariant)
                        .clickable { pickCover() },
                    contentAlignment = Alignment.Center,
                ) {
                    val model: Any? = coverBytes ?: track.artModel("t250x250")
                    if (model != null) {
                        AsyncImage(
                            model = model,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(painterResource(Res.drawable.ic_image), null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(26.dp))
                    }
                }
                OutlinedButton(onClick = pickCover, shape = RoundedCornerShape(12.dp)) {
                    Text(stringResource(Res.string.local_audio_pick_cover))
                }
            }
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(stringResource(Res.string.local_audio_title)) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = artist,
                onValueChange = { artist = it },
                label = { Text(stringResource(Res.string.local_audio_artist)) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(2.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(Res.string.cancel)) }
                Button(
                    enabled = !busy && title.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    onClick = {
                        busy = true
                        scope.launch {
                            val updated = LocalAudio.updateTrack?.invoke(track.urn, title, artist, coverBytes)
                            busy = false
                            if (updated != null) {
                                showToast(context, text(Res.string.local_audio_saved))
                                onSaved(updated)
                                onDismiss()
                            } else {
                                showToast(context, text(Res.string.local_audio_failed))
                            }
                        }
                    },
                ) { Text(stringResource(Res.string.save)) }
            }
        }
    }
}
