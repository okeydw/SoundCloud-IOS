package com.scd.android

import androidx.compose.runtime.*
import androidx.lifecycle.repeatOnLifecycle
import com.scd.android.res.*
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun AccountSyncHelp(open: () -> Unit) {
    val account = Prefs.userUrn
    val offline = Prefs.offline
    var status by remember(account, offline) { mutableStateOf<AccountSyncStatus?>(null) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.LaunchedEffect(account, offline, lifecycle) {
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
    val delayed = status?.takeIf { it.delayedCount > 0 && it.deadCount == 0 && !it.needsRelogin }
    val title = stringResource(Res.string.account_sync_title)
    val hint = if (delayed == null) stringResource(Res.string.account_sync_hint)
        else stringResource(Res.string.account_sync_delayed, delayed.delayedCount)
    val badge = delayed?.let {
        it.retryMinutes?.let { minutes -> stringResource(Res.string.account_sync_retry, minutes) }
            ?: stringResource(Res.string.account_sync_limited)
    }
    SyncBanner(title, hint, badge, delayed != null, open)
}

