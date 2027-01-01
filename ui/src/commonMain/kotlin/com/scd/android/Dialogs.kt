package com.scd.android

import com.scd.android.res.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

class DialogSkin(
    val frame: @Composable (content: @Composable () -> Unit) -> Unit,
)

val LocalDialogSkin = androidx.compose.runtime.staticCompositionLocalOf<DialogSkin?> { null }

@Composable
fun AppDialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val skin = LocalDialogSkin.current
    Dialog(onDismissRequest = onDismiss) {
        if (skin != null) {
            skin.frame(content)
        } else {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) { content() }
        }
    }
}

@Composable
fun LanguageDialog(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val labels = languageLabels()
    AppDialog(onDismiss) {
        Column(Modifier.padding(vertical = 16.dp)) {
            Text(
                stringResource(Res.string.language),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Spacer(Modifier.height(8.dp))
            androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
                items(LocaleHelper.languages.size) { i ->
                    val code = LocaleHelper.languages[i]
                    Row(
                        Modifier.fillMaxWidth().clickable { onPick(code) }.padding(horizontal = 12.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = Prefs.language == code, onClick = { onPick(code) })
                        Text(labels[code] ?: code)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) }
            }
        }
    }
}

@Composable
fun languageLabels(): Map<String, String> = mapOf(
    "system" to stringResource(Res.string.theme_system),
    "en" to "English", "ru" to "Русский", "uk" to "Українська", "be" to "Беларуская",
    "zh" to "中文", "de" to "Deutsch", "fr" to "Français",
    "es" to "Español", "tr" to "Türkçe", "ko" to "한국어",
)

@Composable
fun CreatePlaylistDialog(onDismiss: () -> Unit, onCreate: (String, Boolean) -> Unit) {
    var name by remember { mutableStateOf("") }
    var private by remember { mutableStateOf(false) }
    AppDialog(onDismiss) {
        run {
            Column(Modifier.padding(24.dp)) {
                Text(
                    stringResource(Res.string.new_playlist),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true)
                Spacer(Modifier.height(12.dp))
                listOf(false to Res.string.playlist_public, true to Res.string.playlist_private).forEach { (value, label) ->
                    Row(
                        Modifier.fillMaxWidth().clickable { private = value },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = private == value, onClick = { private = value })
                        Text(stringResource(label))
                    }
                }
                Text(
                    stringResource(Res.string.playlist_local_hint),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(16.dp))
                Row {
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) }
                    Button(
                        enabled = name.isNotBlank(),
                        onClick = {
                            onCreate(name.trim(), private)
                            onDismiss()
                        },
                    ) { Text(stringResource(Res.string.create)) }
                }
            }
        }
    }
}

@Composable
fun TextInputDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var value by remember { mutableStateOf(initial) }
    AppDialog(onDismiss) {
        Column(Modifier.padding(24.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(value = value, onValueChange = { value = it.take(32) }, singleLine = true)
            Spacer(Modifier.height(16.dp))
            Row {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) }
                Button(
                    enabled = value.isNotBlank(),
                    onClick = {
                        onConfirm(value.trim())
                        onDismiss()
                    },
                ) { Text(confirm) }
            }
        }
    }
}

@Composable
fun CarEqDialog(selected: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val options = buildList {
        add(EqPresets.NONE to stringResource(Res.string.car_eq_keep))
        add(EqPresets.OFF to stringResource(Res.string.car_eq_off))
        EqPresets.custom.forEach { add(EqPresets.customKey(it.id) to it.name) }
        EqPresets.builtin.forEach { add(EqPresets.presetKey(it.id) to eqPresetName(it.id)) }
    }
    AppDialog(onDismiss) {
        Column(Modifier.padding(vertical = 16.dp)) {
            Text(
                stringResource(Res.string.car_eq),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Spacer(Modifier.height(8.dp))
            androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
                items(options.size) { i ->
                    val (key, label) = options[i]
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            onPick(key)
                            onDismiss()
                        }.padding(horizontal = 12.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected == key, onClick = {
                            onPick(key)
                            onDismiss()
                        })
                        Text(label, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) }
            }
        }
    }
}

@Composable
fun carEqLabel(key: String): String {
    return when (key) {
        EqPresets.NONE -> stringResource(Res.string.car_eq_keep)
        EqPresets.OFF -> stringResource(Res.string.car_eq_off)
        else -> EqPresets.builtinOfKey(key)?.let { eqPresetName(it.id) }
            ?: EqPresets.customOfKey(key)?.name
            ?: stringResource(Res.string.car_eq_keep)
    }
}

@Composable
fun outputKindLabel(kind: String): String = stringResource(
    when (kind) {
        AudioOutput.SPEAKER -> Res.string.output_speaker
        AudioOutput.WIRED -> Res.string.output_wired
        AudioOutput.BLUETOOTH -> Res.string.output_bluetooth
        AudioOutput.USB -> Res.string.output_usb
        AudioOutput.HDMI -> Res.string.output_hdmi
        else -> Res.string.output_auto
    },
)

@Composable
fun AudioOutputDialog(onDismiss: () -> Unit) {
    val context = LocalAppContext.current
    val devices = AudioOutput.outputs(context)
    val current = Prefs.audioOutput
    val selected = if (current == AudioOutput.AUTO || devices.any { it.key == current }) current else AudioOutput.AUTO
    fun pick(key: String) {
        Prefs.changeAudioOutput(key)
        onDismiss()
    }
    AppDialog(onDismiss) {
        Column(Modifier.padding(vertical = 16.dp)) {
            Text(
                stringResource(Res.string.output_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth().clickable { pick(AudioOutput.AUTO) }.padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = selected == AudioOutput.AUTO, onClick = { pick(AudioOutput.AUTO) })
                Column {
                    Text(stringResource(Res.string.output_auto))
                    Text(
                        stringResource(Res.string.output_auto_hint),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            devices.forEach { d ->
                Row(
                    Modifier.fillMaxWidth().clickable { pick(d.key) }.padding(horizontal = 12.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = selected == d.key, onClick = { pick(d.key) })
                    Column {
                        Text(outputKindLabel(d.kind))
                        if (d.kind != AudioOutput.SPEAKER && d.name.isNotBlank()) {
                            Text(
                                d.name,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
            Text(
                stringResource(Res.string.output_note),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) }
            }
        }
    }
}

@Composable
fun updateBannerText(tag: String): String = when (Updater.state) {
    UpdateState.Downloading -> stringResource(Res.string.update_downloading, (Updater.progress * 100).toInt())
    UpdateState.Ready -> stringResource(Res.string.update_ready, tag)
    UpdateState.NeedsPermission -> stringResource(Res.string.update_permission)
    UpdateState.Failed -> stringResource(Res.string.update_failed)
    else -> stringResource(Res.string.new_version, tag)
}

@Composable
fun UpdatePrompt(tag: String, url: String, onDismiss: () -> Unit) {
    val context = LocalAppContext.current
    val asset = Updater.asset
    val ios = appEdition(context) == "ios"
    val lang = remember(Prefs.language) {
        if (Prefs.language == "system") Locale.current.language else Prefs.language
    }
    var changelog by remember(tag) {
        mutableStateOf(ChangelogParser.parseReleaseNotes(Updates.notes, tag))
    }
    var loadingNotes by remember(tag, lang, ios) { mutableStateOf(true) }
    LaunchedEffect(tag, lang, ios) {
        loadingNotes = true
        val fetched = Api.releaseChangelog(tag, lang, ios = ios)
        if (fetched != null) changelog = fetched
        loadingNotes = false
    }
    val colors = MaterialTheme.colorScheme
    val accent = colors.primary
    val skin = LocalDialogSkin.current
    val canInstall = ios || (asset != null && Updater.state != UpdateState.ForeignKey)
    val statusBody = when {
        ios -> asset?.let { "${it.name} · ${fmtMb(it.size)}" } ?: "IPA"
        asset == null -> stringResource(Res.string.update_no_apk)
        Updater.state == UpdateState.ForeignKey -> stringResource(Res.string.update_foreign_key)
        Updater.state == UpdateState.Downloading -> stringResource(Res.string.update_downloading, (Updater.progress * 100).toInt())
        else -> stringResource(Res.string.update_body, asset.name, fmtMb(asset.size))
    }
    val cardContent: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(accent.copy(alpha = 0.16f))
                        .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(Res.drawable.ic_download),
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(Res.string.new_version, tag),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    changelog?.title?.takeIf { it.isNotBlank() }?.let { releaseTitle ->
                        Text(
                            releaseTitle,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        statusBody,
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                stringResource(Res.string.update_notes).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp, max = 260.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.onSurface.copy(alpha = 0.06f))
                    .border(1.dp, colors.onSurface.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
            ) {
                val parsed = changelog
                when {
                    parsed != null -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        parsed.blocks.forEachIndexed { idx, block ->
                            when (block) {
                                is ChangelogBlock.Heading -> {
                                    if (idx > 0) Spacer(Modifier.height(2.dp))
                                    Text(
                                        block.text,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = accent,
                                    )
                                }
                                is ChangelogBlock.Bullet -> Row(verticalAlignment = Alignment.Top) {
                                    Text(
                                        "•",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold,
                                        color = accent,
                                        modifier = Modifier.padding(end = 8.dp),
                                    )
                                    Text(
                                        block.text,
                                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                                        color = colors.onSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                is ChangelogBlock.Paragraph -> Text(
                                    block.text,
                                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    loadingNotes -> Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = accent)
                    }
                    else -> Text(
                        stringResource(Res.string.update_changelog_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            if (Updater.state == UpdateState.Downloading) {
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { Updater.progress },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (Updater.state == UpdateState.Downloading) {
                    OutlinedButton(
                        onClick = { Updater.cancel() },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, colors.onSurface.copy(alpha = 0.18f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                    ) {
                        Text(stringResource(Res.string.cancel), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                } else if (canInstall) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, colors.onSurface.copy(alpha = 0.18f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                    ) {
                        Text(stringResource(Res.string.cancel), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = {
                            if (ios) {
                                openLink(context, asset?.url ?: url)
                                onDismiss()
                            } else {
                                Updater.start(context)
                                if (Updater.state != UpdateState.Downloading) onDismiss()
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                    ) {
                        Text(
                            stringResource(Res.string.update_install),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, colors.onSurface.copy(alpha = 0.18f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                    ) {
                        Text(stringResource(Res.string.cd_close), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp).widthIn(max = 420.dp)) {
            if (skin != null) {
                skin.frame(cardContent)
            } else {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.45f)),
                ) {
                    cardContent()
                }
            }
        }
    }
}

private fun fmtMb(bytes: Long): String = if (bytes <= 0) "?" else oneDecimal(bytes / 1_048_576.0) + " MB"
