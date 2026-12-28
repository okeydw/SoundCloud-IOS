package com.scd.android

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.scd.android.res.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun QualityMenu(title: String, selected: String, choose: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val options = listOf(
        PickerOption(Prefs.QUALITY_AUTO, stringResource(Res.string.stream_quality_auto)),
        PickerOption(Prefs.QUALITY_SQ, stringResource(Res.string.quality_sq_label)),
        PickerOption(Prefs.QUALITY_HQ, stringResource(Res.string.quality_hq_label)),
        PickerOption(Prefs.QUALITY_UQ, stringResource(Res.string.quality_uq_label), enabled = Prefs.star, badge = if (Prefs.star) null else "STAR"),
    )
    val shown = if (selected == Prefs.QUALITY_UQ && !Prefs.star) Prefs.QUALITY_HQ else selected
    val valueLabel = options.firstOrNull { it.id == shown }?.title.orEmpty()
    AppDropdownRow(title = title, valueLabel = valueLabel) { open = true }
    if (open) {
        AppPickerDialog(
            title = title,
            options = options,
            selectedId = shown,
            onDismiss = { open = false },
            onSelect = choose,
        )
    }
}
