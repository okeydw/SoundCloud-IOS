package com.scd.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.scd.android.res.Res
import com.scd.android.res.account_avatar_change
import com.scd.android.res.account_banner_change
import com.scd.android.res.account_banner_clear
import com.scd.android.res.account_edit_profile
import com.scd.android.res.account_handle
import com.scd.android.res.account_merge_combine
import com.scd.android.res.account_merge_counts
import com.scd.android.res.account_merge_keep
import com.scd.android.res.account_merge_replace
import com.scd.android.res.account_merge_sub
import com.scd.android.res.account_merge_title
import com.scd.android.res.account_profile_failed
import com.scd.android.res.account_profile_saved
import com.scd.android.res.account_provider_link
import com.scd.android.res.account_provider_linked
import com.scd.android.res.account_provider_unlink
import com.scd.android.res.account_providers_title
import com.scd.android.res.account_sc_card_title
import com.scd.android.res.account_sc_connect
import com.scd.android.res.account_sc_connected
import com.scd.android.res.account_sc_not_connected
import com.scd.android.res.account_username
import com.scd.android.res.auth_provider_discord
import com.scd.android.res.auth_provider_google
import com.scd.android.res.auth_provider_soundcloud
import com.scd.android.res.auth_provider_vk
import com.scd.android.res.auth_provider_yandex
import com.scd.android.res.auth_quick_cancel
import com.scd.android.res.auth_quick_reopen
import com.scd.android.res.auth_quick_title
import com.scd.android.res.auth_quick_waiting
import com.scd.android.res.cancel
import com.scd.android.res.save
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
private fun providerLabel(id: String): String = when (id.lowercase()) {
    "google" -> stringResource(Res.string.auth_provider_google)
    "discord" -> stringResource(Res.string.auth_provider_discord)
    "vk" -> stringResource(Res.string.auth_provider_vk)
    "yandex" -> stringResource(Res.string.auth_provider_yandex)
    "soundcloud" -> stringResource(Res.string.auth_provider_soundcloud)
    else -> id.replaceFirstChar { it.uppercase() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuickLoginBar(glass: Boolean, onSignedIn: (String) -> Unit) {
    val ctx = LocalAppContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { NativeAccountState.refreshProviders() }

    val providers = NativeAccountState.enabledProviders.filter { it != "soundcloud" }
    if (providers.isEmpty()) return

    val fg = if (glass) Color.White else MaterialTheme.colorScheme.onSurface
    val fg2 = if (glass) Color.White.copy(alpha = 0.68f) else MaterialTheme.colorScheme.onSurfaceVariant
    val bg = if (glass) Color.White.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceContainerHigh
    val border = if (glass) Color.White.copy(alpha = 0.16f) else MaterialTheme.colorScheme.outlineVariant

    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(Res.string.auth_quick_title), color = fg2, fontSize = 12.sp)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            providers.forEach { p ->
                val busy = NativeAccountState.authProvider == p &&
                    (NativeAccountState.authPhase == ProviderAuthPhase.Starting || NativeAccountState.authPhase == ProviderAuthPhase.Waiting)
                OutlinedButton(
                    enabled = !busy,
                    shape = RoundedCornerShape(14.dp),
                    onClick = {
                        NativeAccountState.startProvider(
                            scope = scope,
                            provider = p,
                            mode = "login",
                            openUrl = { url -> openLink(ctx, url) },
                            onSignedIn = onSignedIn,
                        )
                    },
                ) {
                    if (busy) {
                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = fg)
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(providerLabel(p), color = fg, maxLines = 1)
                }
            }
        }
        if (NativeAccountState.authPhase == ProviderAuthPhase.Waiting || NativeAccountState.authPhase == ProviderAuthPhase.Starting) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(bg)
                    .border(1.dp, border, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(Res.string.auth_quick_waiting, providerLabel(NativeAccountState.authProvider.orEmpty())),
                    color = fg,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f),
                )
                NativeAccountState.authUrl?.let { url ->
                    TextButton(onClick = { openLink(ctx, url) }) {
                        Text(stringResource(Res.string.auth_quick_reopen), fontSize = 12.sp)
                    }
                }
                TextButton(onClick = { NativeAccountState.cancelAuth() }) {
                    Text(stringResource(Res.string.auth_quick_cancel), fontSize = 12.sp)
                }
            }
        }
        NativeAccountState.authError?.takeIf { NativeAccountState.authPhase == ProviderAuthPhase.Failed }?.let { err ->
            Text(err, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun NativeAccountSettingsSection() {
    if (Prefs.offline || Api.sessionId.isNullOrBlank()) return
    val ctx = LocalAppContext.current
    val scope = rememberCoroutineScope()
    var showEdit by remember { mutableStateOf(false) }

    LaunchedEffect(Api.sessionId) { NativeAccountState.refresh() }

    val info = NativeAccountState.account
    val merge = NativeAccountState.mergePreview

    Column(
        Modifier.fillMaxWidth().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(Res.string.account_sc_card_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    if (info?.scConnected == true) {
                        stringResource(Res.string.account_sc_connected, info.scUsername ?: info.scUserId.orEmpty())
                    } else {
                        stringResource(Res.string.account_sc_not_connected)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (info?.scConnected != true) {
                Button(
                    shape = RoundedCornerShape(12.dp),
                    onClick = {
                        NativeAccountState.startProvider(
                            scope = scope,
                            provider = "soundcloud",
                            mode = "link",
                            openUrl = { url -> openLink(ctx, url) },
                            onSignedIn = {},
                        )
                    },
                ) { Text(stringResource(Res.string.account_sc_connect), maxLines = 1) }
            }
        }

        OutlinedButton(
            onClick = { showEdit = true },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(Res.string.account_edit_profile)) }

        val providers = (info?.enabledProviders?.takeIf { it.isNotEmpty() } ?: NativeAccountState.enabledProviders)
            .filter { it != "soundcloud" }
        if (providers.isNotEmpty()) {
            Text(stringResource(Res.string.account_providers_title), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            providers.forEach { p ->
                val linked = info?.providers?.firstOrNull { it.provider.equals(p, ignoreCase = true) }
                val canUnlink = linked != null && ((info.providers.size) > 1 || info.scConnected)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(providerLabel(p), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        if (linked != null) {
                            Text(
                                linked.displayName ?: linked.username ?: stringResource(Res.string.account_provider_linked),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (linked == null) {
                        TextButton(
                            onClick = {
                                NativeAccountState.startProvider(
                                    scope = scope,
                                    provider = p,
                                    mode = "link",
                                    openUrl = { url -> openLink(ctx, url) },
                                    onSignedIn = {},
                                )
                            },
                        ) { Text(stringResource(Res.string.account_provider_link)) }
                    } else if (canUnlink) {
                        TextButton(onClick = { scope.launch { NativeAccountState.unlink(p) } }) {
                            Text(stringResource(Res.string.account_provider_unlink), color = MaterialTheme.colorScheme.error)
                        }
                    } else {
                        Text(stringResource(Res.string.account_provider_linked), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }

    if (showEdit) {
        ProfileEditDialog(
            initialName = info?.username ?: Prefs.username.orEmpty(),
            initialHandle = info?.handle.orEmpty(),
            avatarUrl = info?.avatarUrl ?: Prefs.avatarUrl,
            bannerUrl = info?.bannerUrl,
            onDismiss = { showEdit = false },
        )
    }

    if (merge != null) {
        SoundCloudMergeDialog(
            preview = merge,
            onChoose = { mode ->
                scope.launch { NativeAccountState.completeMerge(mode) }
            },
            onDismiss = { NativeAccountState.cancelAuth() },
        )
    }
}

@Composable
private fun ProfileEditDialog(
    initialName: String,
    initialHandle: String,
    avatarUrl: String?,
    bannerUrl: String?,
    onDismiss: () -> Unit,
) {
    val ctx = LocalAppContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(initialName) }
    var handle by remember { mutableStateOf(initialHandle) }
    var busy by remember { mutableStateOf(false) }

    val pickAvatar = rememberImageBase64Picker { b64 ->
        scope.launch {
            busy = true
            runCatching { Api.uploadProfileAvatar(b64) }
                .onSuccess { res ->
                    NativeAccountState.applyEdit(res)
                    NativeAccountState.refresh()
                    showToast(ctx, text(Res.string.account_profile_saved))
                }
                .onFailure { showToast(ctx, text(Res.string.account_profile_failed)) }
            busy = false
        }
    }

    val pickBanner = rememberImageBase64Picker { b64 ->
        scope.launch {
            busy = true
            runCatching { Api.uploadProfileBanner(b64) }
                .onSuccess { res ->
                    NativeAccountState.applyEdit(res)
                    NativeAccountState.refresh()
                    showToast(ctx, text(Res.string.account_profile_saved))
                }
                .onFailure { showToast(ctx, text(Res.string.account_profile_failed)) }
            busy = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.account_edit_profile)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!avatarUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = Api.artworkUrl(avatarUrl, "t120x120") ?: avatarUrl,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp).clip(CircleShape),
                            contentScale = ContentScale.Crop,
                        )
                    } else {
                        Box(Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant))
                    }
                    OutlinedButton(enabled = !busy, onClick = pickAvatar) {
                        Text(stringResource(Res.string.account_avatar_change))
                    }
                    OutlinedButton(enabled = !busy, onClick = pickBanner) {
                        Text(stringResource(Res.string.account_banner_change))
                    }
                }
                if (!bannerUrl.isNullOrBlank()) {
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            scope.launch {
                                busy = true
                                runCatching { Api.clearProfileBanner() }.onSuccess { NativeAccountState.refresh() }
                                busy = false
                            }
                        },
                    ) { Text(stringResource(Res.string.account_banner_clear)) }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(Res.string.account_username)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = handle,
                    onValueChange = { handle = it },
                    label = { Text(stringResource(Res.string.account_handle)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
        confirmButton = {
            Button(
                enabled = !busy && name.isNotBlank(),
                onClick = {
                    scope.launch {
                        busy = true
                        runCatching { Api.updateProfile(name.trim(), handle.trim().ifBlank { null }) }
                            .onSuccess { res ->
                                NativeAccountState.applyEdit(res)
                                NativeAccountState.refresh()
                                showToast(ctx, text(Res.string.account_profile_saved))
                                onDismiss()
                            }
                            .onFailure { showToast(ctx, text(Res.string.account_profile_failed)) }
                        busy = false
                    }
                },
            ) { Text(stringResource(Res.string.save)) }
        },
    )
}

@Composable
private fun SoundCloudMergeDialog(
    preview: MergePreview,
    onChoose: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.account_merge_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.account_merge_sub, preview.scUsername))
                Text(
                    stringResource(
                        Res.string.account_merge_counts,
                        preview.localLikes,
                        preview.localPlaylists,
                        preview.localFollowings,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Button(onClick = { onChoose("merge") }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(Res.string.account_merge_combine))
                }
                OutlinedButton(onClick = { onChoose("keep_sc") }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(Res.string.account_merge_keep))
                }
                OutlinedButton(onClick = { onChoose("replace") }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(Res.string.account_merge_replace))
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}
