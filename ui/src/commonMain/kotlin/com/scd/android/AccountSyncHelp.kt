package com.scd.android

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.repeatOnLifecycle
import com.scd.android.res.*
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun AccountSyncHelp(open: () -> Unit) {
    val account = Prefs.userUrn
    val offline = Prefs.offline
    var status by remember(account, offline) { mutableStateOf<AccountSyncStatus?>(null) }
    var expanded by remember { mutableStateOf(false) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(account, offline, lifecycle) {
        if (account == null || offline) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                status = try {
                    Api.syncStatus()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: ApiHttpException) {
                    if (e.code == 404 || e.code == 401 || e.code == 403) {
                        status = null
                        break
                    }
                    null
                } catch (_: Exception) {
                    null
                }
                kotlinx.coroutines.delay(30_000)
            }
        }
    }
    val current = status
    val delayed = current?.takeIf { it.delayedCount > 0 && it.deadCount == 0 && !it.needsRelogin }
    val hasIssue = current != null && (current.delayedCount > 0 || current.deadCount > 0 || current.needsRelogin)
    val c = MaterialTheme.colorScheme
    val tint = when {
        hasIssue -> Color(0xFFF59E0B)
        current != null -> Color(0xFF34D399)
        else -> c.primary
    }
    val icon = when {
        hasIssue -> Res.drawable.ic_clear
        current != null -> Res.drawable.ic_check
        else -> Res.drawable.ic_refresh
    }
    val title = stringResource(Res.string.account_sync_title)
    val hint = when {
        delayed != null -> stringResource(Res.string.account_sync_delayed, delayed.delayedCount)
        else -> stringResource(Res.string.account_sync_hint)
    }
    val badge = delayed?.let {
        it.retryMinutes?.let { minutes -> stringResource(Res.string.account_sync_retry, minutes) }
            ?: stringResource(Res.string.account_sync_limited)
    }
    val chevRot by animateFloatAsState(if (expanded) 180f else 0f, tween(180), label = "syncChev")
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .settingsAnchor(title)
            .clip(shape)
            .background(tint.copy(alpha = 0.08f))
            .border(1.dp, tint.copy(alpha = 0.25f), shape)
            .clickable { expanded = !expanded }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(tint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(16.dp))
            }
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = c.onSurface,
                modifier = Modifier.weight(1f),
            )
            Icon(
                painterResource(Res.drawable.ic_chevron_down),
                null,
                tint = tint,
                modifier = Modifier.size(16.dp).rotate(chevRot),
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(hint, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                if (badge != null) {
                    Text(badge, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = tint)
                }
                AppSecondaryButton(
                    text = stringResource(Res.string.errors_guide),
                    icon = Res.drawable.ic_globe,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = open,
                )
            }
        }
    }
}
