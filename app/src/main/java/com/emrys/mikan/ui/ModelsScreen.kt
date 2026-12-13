package com.emrys.mikan.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.emrys.mikan.R
import com.emrys.mikan.Str
import androidx.compose.ui.res.stringResource
import com.emrys.mikan.data.HfFile
import com.emrys.mikan.data.HfRepo
import com.emrys.mikan.data.InstalledModel
import com.emrys.mikan.data.ModelCatalog
import com.emrys.mikan.data.ModelSpec
import com.emrys.mikan.data.humanSize

@Composable
fun ModelsScreen(c: AppController) {
    var importMode by remember { mutableStateOf(0) } // 0 none, 1 url, 2 hf
    var showSource by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) c.importUri(uri)
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
    ) {
        Spacer(Modifier.height(14.dp))
        PageTitle(stringResource(R.string.model))
        Spacer(Modifier.height(16.dp))

        // ---------------- installed (quick switcher)
        SectionLabel(stringResource(R.string.models_installed))
        if (c.installed.isEmpty()) {
            CardBox {
                Text(
                    stringResource(R.string.models_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            if (c.loading) {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.loading_prefix) + (c.loadingPath.takeIf { it.isNotBlank() }
                            ?.let { java.io.File(it).nameWithoutExtension } ?: stringResource(R.string.model)) + "…",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            c.installed.forEach { m ->
                InstalledRow(c, m)
                Spacer(Modifier.height(8.dp))
            }
        }

        // ---------------- download source (mirror)
        Spacer(Modifier.height(16.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { showSource = true }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(R.string.download_source),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Text(
                sourceLabel(c),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                " ›",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }

        // ---------------- recommended (download only)
        Spacer(Modifier.height(12.dp))
        SectionLabel(stringResource(R.string.models_recommended))
        val rest = ModelCatalog.builtin.filter { spec ->
            c.installed.none { it.file.name.equals(spec.fileName, true) }
        }
        if (rest.isEmpty()) {
            CardBox {
                Text(
                    stringResource(R.string.models_all_installed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            rest.forEach { spec ->
                RecommendedRow(c, spec)
                Spacer(Modifier.height(8.dp))
            }
        }

        Spacer(Modifier.height(18.dp))
        SectionLabel(stringResource(R.string.models_add))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton(stringResource(R.string.models_import_file), Modifier.weight(1f), R.drawable.ic_file) {
                picker.launch(arrayOf("*/*"))
            }
            GhostButton(stringResource(R.string.models_from_url), Modifier.weight(1f), R.drawable.ic_link) { importMode = 1 }
        }
        Spacer(Modifier.height(8.dp))
        GhostButton(stringResource(R.string.models_search_hf), Modifier.fillMaxWidth(), R.drawable.ic_search) {
            importMode = 2
        }

        Spacer(Modifier.height(18.dp))
        CardBox {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(R.drawable.ic_info),
                    null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.models_gguf_only),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (importMode == 1) {
        UrlDialog(c) { importMode = 0 }
    } else if (importMode == 2) {
        HfDialog(c) { importMode = 0 }
    }
    if (showSource) {
        SourceDialog(c) { showSource = false }
    }
}

// ---------------------------------------------------------------- installed

@Composable
private fun InstalledRow(c: AppController, m: InstalledModel) {
    val isActive = m.file.absolutePath == c.activePath
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = !isActive && !c.loading) { c.activate(m) }
    ) {
        Row(
            Modifier.padding(start = 14.dp, end = 8.dp, top = 11.dp, bottom = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    m.name,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    listOfNotNull(m.params, m.quant, humanSize(m.sizeBytes)).joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isActive) {
                Chip(stringResource(R.string.models_in_use), MaterialTheme.colorScheme.primary)
                Text(
                    stringResource(R.string.action_uninstall),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { c.unloadModel() }
                        .padding(horizontal = 8.dp, vertical = 7.dp)
                )
            } else {
                if (c.loading && c.loadingPath == m.file.absolutePath) {
                    Text(
                        stringResource(R.string.loading_ellipsis),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        stringResource(R.string.action_load),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)
                    )
                }
                IconAction(R.drawable.ic_delete, stringResource(R.string.action_delete)) { c.deleteModel(m) }
            }
        }
    }
}

// ---------------------------------------------------------------- recommended

/**
 * One line per recommendation. The whole row is the download button; while it runs the right side
 * shows a progress bar, the percentage and how many bytes are already on disk.
 */
@Composable
private fun RecommendedRow(c: AppController, spec: ModelSpec) {
    val dl = c.downloads[spec.fileName]
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = dl == null) { c.downloadSpec(spec) }
    ) {
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        spec.name,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${spec.params} · ${spec.sizeLabel} · ${spec.note}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(10.dp))
                if (dl == null) {
                    Icon(
                        painterResource(R.drawable.ic_download),
                        contentDescription = stringResource(R.string.download_model_desc, spec.name),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Text(
                        if (dl.total > 0) "${(dl.fraction * 100).toInt()}%"
                        else humanSize(dl.done),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            if (dl != null) {
                Spacer(Modifier.height(8.dp))
                ThinProgress(
                    dl.fraction,
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(3.dp))
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (dl.total > 0) "${humanSize(dl.done)} / ${humanSize(dl.total)}"
                        else Str.get(R.string.dl_waiting_size, humanSize(dl.done)),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        stringResource(R.string.action_cancel),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { c.cancelDownload(spec.fileName) }
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- url dialog

@Composable
private fun UrlDialog(c: AppController, onClose: () -> Unit) {
    var url by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onClose) {
        BackHandler(onBack = onClose)
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(stringResource(R.string.url_dialog_title), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.url_dialog_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(14.dp))
                DialogField(url, { url = it }, "https://…gguf", stringResource(R.string.url_field_label))
                Spacer(Modifier.height(10.dp))
                DialogField(name, { name = it }, stringResource(R.string.url_name_hint), stringResource(R.string.url_name_label))
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton(stringResource(R.string.action_cancel), Modifier.weight(1f)) { onClose() }
                    PrimaryButton(stringResource(R.string.action_start_download), Modifier.weight(1f), enabled = url.startsWith("http")) {
                        val fileName = url.substringAfterLast('/').substringBefore('?').ifBlank { "model.gguf" }
                        if (!fileName.endsWith(".gguf", true)) {
                            c.toast(Str.get(R.string.url_must_be_gguf))
                        } else {
                            c.store.addCustom(name.ifBlank { fileName.removeSuffix(".gguf") }, url, fileName)
                            c.refreshModels()
                            c.startDownload(url, fileName)
                            onClose()
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DialogField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    label: String
) {
    Column {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
        )
        TextField(
            value = value,
            onValueChange = onChange,
            placeholder = {
                Text(
                    placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
            },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium,
            shape = RoundedCornerShape(12.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

// ----------------------------------------------------------------- hf dialog

@Composable
private fun HfDialog(c: AppController, onClose: () -> Unit) {
    var query by remember { mutableStateOf("qwen2.5 gguf") }

    Dialog(onDismissRequest = onClose) {
        BackHandler(onBack = onClose)
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.82f)
        ) {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.hf_search_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    IconAction(R.drawable.ic_close, stringResource(R.string.action_close), onClick = onClose)
                }
                Spacer(Modifier.height(10.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.hf_search_hint), style = MaterialTheme.typography.bodyMedium) },
                        textStyle = MaterialTheme.typography.bodyMedium,
                        shape = RoundedCornerShape(12.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            disabledIndicatorColor = Color.Transparent
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    PrimaryButton(stringResource(R.string.action_search), icon = R.drawable.ic_search, enabled = !c.hfBusy) {
                        c.searchHf(query)
                    }
                }

                Spacer(Modifier.height(12.dp))

                when {
                    c.hfBusy -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.loading_ellipsis), style = MaterialTheme.typography.bodySmall)
                    }

                    c.hfError != null -> Box(
                        Modifier.fillMaxWidth().padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            run { val err = c.hfError; Str.get(R.string.hf_error, err ?: "") },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    c.hfOpenRepo != null -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "← ${c.hfOpenRepo}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { c.closeHfRepo() }
                                    .padding(6.dp)
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        if (c.hfFiles.isEmpty()) {
                            Text(
                                stringResource(R.string.hf_no_single_gguf),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(10.dp)
                            )
                        } else {
                            LazyColumn(Modifier.weight(1f)) {
                                itemsIndexed(c.hfFiles) { _, f: HfFile ->
                                    HfFileRow(c, c.hfOpenRepo!!, f)
                                }
                            }
                        }
                    }

                    c.hfRepos.isEmpty() -> Box(
                        Modifier.fillMaxWidth().padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            stringResource(R.string.hf_search_tip),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    else -> LazyColumn(Modifier.weight(1f)) {
                        itemsIndexed(c.hfRepos) { _, r: HfRepo ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { c.openHfRepo(r.id) }
                                    .padding(vertical = 9.dp, horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        r.id,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "↓${r.downloads} · ♥${r.likes}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    painterResource(R.drawable.ic_back),
                                    null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HfFileRow(c: AppController, repoId: String, f: HfFile) {
    val dl = c.downloads[f.name]
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = dl == null) { c.downloadHfFile(repoId, f) }
            .padding(vertical = 6.dp, horizontal = 2.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    f.name,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    humanSize(f.sizeBytes),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (dl != null) {
                Text(
                    if (dl.total > 0) "${(dl.fraction * 100).toInt()}%"
                    else humanSize(dl.done),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            } else {
                Text(
                    stringResource(R.string.action_download),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
        if (dl != null) {
            Spacer(Modifier.height(6.dp))
            ThinProgress(dl.fraction, Modifier.fillMaxWidth())
        }
    }
}


// ---------------------------------------------------------------- source

private fun hostOf(base: String): String =
    base.removePrefix("https://").removePrefix("http://").trimEnd('/')

private fun sourceLabel(c: AppController): String = when (c.hfSource) {
    1 -> "hf-mirror.com"
    2 -> "huggingface.co"
    3 -> hostOf(c.hfBase)
    else -> if (c.mirrorBusy) Str.get(R.string.mirror_checking) else Str.get(R.string.mirror_auto_prefix) + hostOf(c.hfBase)
}

@Composable
private fun SourceDialog(c: AppController, onClose: () -> Unit) {
    var custom by remember { mutableStateOf(c.hfBase) }
    Dialog(onDismissRequest = onClose) {
        BackHandler(onBack = onClose)
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(stringResource(R.string.download_source), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(14.dp))
                listOf(
                    0 to stringResource(R.string.mirror_auto),
                    1 to stringResource(R.string.mirror_cn),
                    2 to stringResource(R.string.mirror_official),
                    3 to stringResource(R.string.mirror_custom)
                ).forEach { (value, label) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { c.updateHfSource(value) }
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (c.hfSource == value) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        if (c.hfSource == value) {
                            Text(
                                "✓",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                when (c.hfSource) {
                    0 -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            hostOf(c.hfBase),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            if (c.mirrorBusy) stringResource(R.string.mirror_checking) else stringResource(R.string.mirror_recheck),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = !c.mirrorBusy) { c.detectMirror() }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                    3 -> {
                        TextField(
                            value = custom,
                            onValueChange = { custom = it },
                            singleLine = true,
                            placeholder = { Text("https://…", style = MaterialTheme.typography.bodyMedium) },
                            textStyle = MaterialTheme.typography.bodyMedium,
                            shape = RoundedCornerShape(12.dp),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                disabledIndicatorColor = Color.Transparent
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))
                        GhostButton(stringResource(R.string.action_save), Modifier.fillMaxWidth()) {
                            c.updateHfCustomBase(custom)
                            onClose()
                        }
                    }
                    else -> Text(
                        hostOf(c.hfBase),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(14.dp))
                GhostButton(stringResource(R.string.action_close), Modifier.fillMaxWidth()) { onClose() }
            }
        }
    }
}
