package com.scd.android

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.scd.android.res.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun DiscordPresenceSettings() {
    val prefs = Prefs.presence
    val app = "SoundCloud"
    val track = stringResource(Res.string.presence_track)
    val artist = stringResource(Res.string.presence_artist)
    Column(Modifier.fillMaxWidth().settingsAnchor("Discord Rich Presence").padding(horizontal = 8.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        val statusText = when {
            !PresencePublisher.available -> Res.string.presence_unavailable
            !prefs.enabled -> Res.string.presence_off
            else -> when (PresencePublisher.status) {
                "connected" -> Res.string.presence_connected
                "login" -> Res.string.presence_login
                "connecting", "sending" -> Res.string.presence_connecting
                "error" -> Res.string.presence_error
                else -> Res.string.presence_waiting
            }
        }
        SettingsToggle("Discord Rich Presence", stringResource(statusText), prefs.enabled && PresencePublisher.available,
            enabled = PresencePublisher.available) { PresencePublisher.toggle(it) }
        if (prefs.enabled && PresencePublisher.status == "login") {
            TextButton(onClick = PresencePublisher::login) { Text(stringResource(Res.string.presence_login)) }
        }
        Text(stringResource(Res.string.presence_show), modifier = Modifier.settingsAnchor(stringResource(Res.string.presence_show)), style = MaterialTheme.typography.titleSmall)
        SettingsSegments(listOf("TRACK" to track, "ARTIST" to stringResource(Res.string.presence_only_artist), "ACTIVITY" to stringResource(Res.string.presence_activity)),
            prefs.visibility.name) { Prefs.changePresence(prefs.copy(visibility = PresenceVisibility.valueOf(it))) }
        Text(stringResource(Res.string.presence_headline), modifier = Modifier.settingsAnchor(stringResource(Res.string.presence_headline)), style = MaterialTheme.typography.titleSmall)
        SettingsSegments(listOf("APP" to app, "TITLE" to stringResource(Res.string.presence_title), "ARTIST" to artist),
            prefs.headline.name) { Prefs.changePresence(prefs.copy(headline = PresenceHeadline.valueOf(it))) }
        val urn = NowPlaying.urn
        val source = if (prefs.visibility == PresenceVisibility.TRACK && prefs.lyrics && urn != null && NowPlaying.isPlaying)
            rememberLyrics(urn).data else null
        val lines = remember(source) { source?.lines().orEmpty() }
        val lyric by remember(lines) { derivedStateOf { lines.lastOrNull { it.timeMs <= NowPlaying.position - (urn?.let(Prefs::lyricsOffset) ?: 0) }?.text } }
        val preview = DiscordPresence.format(prefs, NowPlaying.title, NowPlaying.artist, NowPlaying.isPlaying, lyric, NowPlaying.trackLink)
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .55f)) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(Res.string.presence_preview), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (preview == null) Text(stringResource(Res.string.presence_hidden), style = MaterialTheme.typography.bodyMedium)
                else {
                    Text(stringResource(Res.string.presence_listening, preview.headline), style = MaterialTheme.typography.titleSmall)
                    preview.details?.let { Text(it, maxLines = 2, style = MaterialTheme.typography.bodyMedium) }
                    preview.state?.let { Text(it, maxLines = 2, style = MaterialTheme.typography.bodySmall) }
                    if (preview.trackUrl != null) Text(app, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        SettingsToggle(stringResource(Res.string.presence_lyrics), "", prefs.lyrics, enabled = prefs.visibility == PresenceVisibility.TRACK) {
            Prefs.changePresence(prefs.copy(lyrics = it))
        }
        SettingsToggle(stringResource(Res.string.presence_pause), "", prefs.hidePaused) { Prefs.changePresence(prefs.copy(hidePaused = it)) }
        SettingsToggle(stringResource(Res.string.presence_button), "", prefs.button, enabled = prefs.visibility == PresenceVisibility.TRACK) {
            Prefs.changePresence(prefs.copy(button = it))
        }
    }
}
