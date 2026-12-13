package com.emrys.mikan.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.emrys.mikan.R
import com.emrys.mikan.Str
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.delay

@Composable
fun ApiScreen(c: AppController) {
    var showPort by remember { mutableStateOf(false) }
    var showToken by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val notifPerm = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { c.startApi() }

    fun startWithPermission() {
        val needPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        if (needPermission) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        else c.startApi()
    }

    LaunchedEffect(Unit) {
        while (true) {
            c.syncApi()
            c.updateStatus()
            delay(1200)
        }
    }

    val host = c.apiAddress.ifBlank { Str.get(R.string.api_ip_placeholder) }
    val base = "http://$host:${c.port}/v1"

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
    ) {
        Spacer(Modifier.height(14.dp))
        PageTitle(Str.get(R.string.api_title))
        Spacer(Modifier.height(16.dp))

        // ---------------- status
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = if (c.apiRunning) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
            else MaterialTheme.colorScheme.surface,
            border = androidx.compose.foundation.BorderStroke(
                1.dp,
                if (c.apiRunning) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                else MaterialTheme.colorScheme.outlineVariant
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(
                                if (c.apiRunning) MaterialTheme.colorScheme.secondary
                                else MaterialTheme.colorScheme.outline
                            )
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (c.apiRunning) Str.get(R.string.state_running) else Str.get(R.string.state_stopped),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    if (c.apiRunning) {
                        IconAction(R.drawable.ic_copy, Str.get(R.string.api_copy_address)) { c.copy(base, Str.get(R.string.api_address_copied)) }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    base,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp
                    ),
                    color = if (c.apiRunning) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    c.statusLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (c.apiRunning) {
                        PrimaryButton(Str.get(R.string.api_stop), Modifier.weight(1f), R.drawable.ic_stop) { c.stopApi() }
                    } else {
                        PrimaryButton(
                            Str.get(R.string.api_start),
                            Modifier.weight(1f),
                            R.drawable.ic_power,
                            enabled = c.modelReady
                        ) { startWithPermission() }
                    }
                    GhostButton(Str.get(R.string.api_change_port), enabled = !c.apiRunning) { showPort = true }
                }
                if (!c.modelReady) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        Str.get(R.string.api_need_model),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (c.apiRunning) {
            Spacer(Modifier.height(14.dp))
            CardBox {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(Str.get(R.string.api_scan_web), style = MaterialTheme.typography.bodyLarge)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            Str.get(R.string.api_scan_web_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    QrCode("http://$host:${c.port}")
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "http://$host:${c.port}/",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    IconAction(R.drawable.ic_copy, Str.get(R.string.api_copy_web)) {
                        c.copy("http://$host:${c.port}/", Str.get(R.string.api_copy_web_done))
                    }
                }
            }
        }

        // ---------------- copy into third-party clients
        Spacer(Modifier.height(20.dp))
        SectionLabel(Str.get(R.string.api_other_clients))
        CardBox {
            val key = c.apiToken.ifBlank { "none" }
            val loaded = c.modelReady && c.modelId.isNotBlank()
            val mid = if (loaded) c.modelId else Str.get(R.string.model_not_loaded)
            Text(
                Str.get(R.string.api_other_clients_1) +
                    Str.get(R.string.api_other_clients_2),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!c.apiRunning) {
                Spacer(Modifier.height(6.dp))
                Text(
                    Str.get(R.string.api_other_clients_3),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(10.dp))
            CopyField(Str.get(R.string.api_field_title), "Mikan") { c.copy("Mikan", Str.get(R.string.api_title_copied)) }
            CopyField(Str.get(R.string.api_field_address), base) { c.copy(base, Str.get(R.string.api_address_copied)) }
            CopyField(Str.get(R.string.api_field_key), key) { c.copy(key, Str.get(R.string.api_key_copied)) }
            CopyField(Str.get(R.string.api_field_model), mid, enabled = loaded) {
                c.copy(mid, Str.get(R.string.api_model_copied))
            }
            Spacer(Modifier.height(12.dp))
            GhostButton(Str.get(R.string.api_copy_all), Modifier.fillMaxWidth()) {
                c.copy(
                    Str.get(R.string.api_copy_all_lines, base, key, if (loaded) mid else Str.get(R.string.api_load_model_first)),
                    Str.get(R.string.api_four_copied)
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                Str.get(R.string.api_four_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // ---------------- auth
        Spacer(Modifier.height(20.dp))
        SectionLabel(Str.get(R.string.api_access_control))
        CardBox {
            SettingRow(
                Str.get(R.string.api_passphrase),
                if (c.apiToken.isBlank()) Str.get(R.string.api_passphrase_off) else Str.get(R.string.api_passphrase_on)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SwitchBox(c.apiToken.isNotBlank()) { on ->
                        if (!on) c.updateToken("")
                        showToken = true
                    }
                }
            }
            if (c.apiToken.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "••••" + c.apiToken.takeLast(4),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextActionSmall(Str.get(R.string.action_edit)) { showToken = true }
                }
            }
        }

        // ---------------- endpoints
        Spacer(Modifier.height(20.dp))
        SectionLabel(Str.get(R.string.api_endpoints))
        CardBox {
            KeyValue(Str.get(R.string.api_ep_web), "GET  /", mono = true)
            KeyValue(Str.get(R.string.api_ep_docs), "GET  /docs", mono = true)
            KeyValue(Str.get(R.string.conversation), "POST /v1/chat/completions", mono = true)
            KeyValue(Str.get(R.string.api_ep_completion), "POST /v1/completions", mono = true)
            KeyValue(Str.get(R.string.api_ep_models), "GET  /v1/models", mono = true)
            KeyValue(Str.get(R.string.api_ep_switch), "POST /v1/models/load", mono = true)
            KeyValue(Str.get(R.string.api_ep_health), "GET  /health", mono = true)
        }

        // ---------------- examples
        Spacer(Modifier.height(20.dp))
        SectionLabel(Str.get(R.string.api_try_curl))
        CodeSample(c, "bash", "curl $base/chat/completions \\\n  -H \"Content-Type: application/json\" \\\n  -d '{\"messages\":[{\"role\":\"user\",\"content\":\"${Str.get(R.string.sample_hello)}\"}]}'")

        Spacer(Modifier.height(12.dp))
        SectionLabel("Python (OpenAI SDK)")
        CodeSample(
            c, "python",
            "from openai import OpenAI\n" +
                "client = OpenAI(base_url=\"$base\", api_key=\"${if (c.apiToken.isBlank()) "none" else c.apiToken}\")\n" +
                "r = client.chat.completions.create(\n" +
                "    model=\"local\",\n" +
                "    messages=[{\"role\": \"user\", \"content\": \"${Str.get(R.string.sample_hello)}\"}],\n" +
                ")\n" +
                "print(r.choices[0].message.content)"
        )

        Spacer(Modifier.height(16.dp))
        CardBox {
            Row {
                Icon(
                    painterResource(R.drawable.ic_info),
                    null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp).padding(top = 2.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    Str.get(R.string.api_fg_note_1) +
                        Str.get(R.string.api_fg_note_2),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (showPort) {
        var text by remember { mutableStateOf(c.port.toString()) }
        Dialog(onDismissRequest = { showPort = false }) {
            BackHandler { showPort = false }
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(20.dp)) {
                    Text(Str.get(R.string.api_edit_port), style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(12.dp))
                    DialogField(text, { text = it.filter { ch -> ch.isDigit() }.take(5) }, "8080", Str.get(R.string.api_port_label))
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GhostButton(Str.get(R.string.action_cancel), Modifier.weight(1f)) { showPort = false }
                        PrimaryButton(Str.get(R.string.action_save), Modifier.weight(1f)) {
                            val p = text.toIntOrNull()
                            if (p == null || p !in 1024..65535) {
                                c.toast(Str.get(R.string.api_port_range))
                            } else {
                                c.updatePort(p)
                                showPort = false
                            }
                        }
                    }
                }
            }
        }
    }

    if (showToken) {
        var text by remember { mutableStateOf(c.apiToken) }
        Dialog(onDismissRequest = { showToken = false }) {
            BackHandler { showToken = false }
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(20.dp)) {
                    Text(Str.get(R.string.api_passphrase), style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        Str.get(R.string.api_bearer_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    DialogField(text, { text = it.trim() }, Str.get(R.string.api_passphrase_hint), Str.get(R.string.api_passphrase_short))
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GhostButton(Str.get(R.string.action_cancel), Modifier.weight(1f)) { showToken = false }
                        PrimaryButton(Str.get(R.string.action_save), Modifier.weight(1f)) {
                            c.updateToken(text)
                            showToken = false
                            c.toast(if (text.isBlank()) Str.get(R.string.api_passphrase_disabled) else Str.get(R.string.api_passphrase_enabled))
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun CopyField(
    label: String,
    value: String,
    enabled: Boolean = true,
    onCopy: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(66.dp)
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        IconAction(R.drawable.ic_copy, Str.get(R.string.api_copy_label, label), enabled = enabled, onClick = onCopy)
    }
}

@Composable
private fun SwitchBox(checked: Boolean, onChange: (Boolean) -> Unit) {
    androidx.compose.material3.Switch(checked = checked, onCheckedChange = onChange)
}

@Composable
private fun TextActionSmall(text: String, onClick: () -> Unit) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    )
}

@Composable
private fun CodeSample(c: AppController, lang: String, code: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    lang,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                TextActionSmall(Str.get(R.string.action_copy)) { c.copy(code, Str.get(R.string.copied)) }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                code,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun QrCode(url: String) {
    val bmp = remember(url) { runCatching { makeQr(url) }.getOrNull() }
    if (bmp != null) {
        Surface(color = Color.White, shape = RoundedCornerShape(10.dp)) {
            Box(Modifier.padding(6.dp)) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = stringResource(R.string.api_qr_desc),
                    modifier = Modifier.size(86.dp)
                )
            }
        }
    }
}

private fun makeQr(text: String, size: Int = 512): Bitmap {
    val hints = mapOf<EncodeHintType, Any>(
        EncodeHintType.MARGIN to 1,
        EncodeHintType.CHARACTER_SET to "UTF-8"
    )
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
    val w = matrix.width
    val h = matrix.height
    val pixels = IntArray(w * h)
    for (y in 0 until h) {
        for (x in 0 until w) {
            pixels[y * w + x] = if (matrix.get(x, y)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
    }
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    bmp.setPixels(pixels, 0, w, 0, 0, w, h)
    return bmp
}
