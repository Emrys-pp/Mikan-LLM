package com.emrys.mikan.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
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

    val host = c.apiAddress.ifBlank { "设备局域网 IP" }
    val base = "http://$host:${c.port}/v1"

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
    ) {
        Spacer(Modifier.height(14.dp))
        PageTitle("局域网接口")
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
                        if (c.apiRunning) "正在运行" else "未启动",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    if (c.apiRunning) {
                        IconAction(R.drawable.ic_copy, "复制地址") { c.copy(base, "地址已复制") }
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
                        PrimaryButton("停止服务", Modifier.weight(1f), R.drawable.ic_stop) { c.stopApi() }
                    } else {
                        PrimaryButton(
                            "启动服务",
                            Modifier.weight(1f),
                            R.drawable.ic_power,
                            enabled = c.modelReady
                        ) { startWithPermission() }
                    }
                    GhostButton("换端口", enabled = !c.apiRunning) { showPort = true }
                }
                if (!c.modelReady) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "需要先加载模型才能启动服务",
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
                        Text("扫码打开网页版", style = MaterialTheme.typography.bodyLarge)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "同一 Wi-Fi 下，用浏览器聊天，不用装客户端",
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
                    IconAction(R.drawable.ic_copy, "复制网页地址") {
                        c.copy("http://$host:${c.port}/", "网页地址已复制")
                    }
                }
            }
        }

        // ---------------- copy into third-party clients
        Spacer(Modifier.height(20.dp))
        SectionLabel("填到其他客户端")
        CardBox {
            val key = c.apiToken.ifBlank { "none" }
            val loaded = c.modelReady && c.modelId.isNotBlank()
            val mid = if (loaded) c.modelId else "未加载模型"
            Text(
                "在 Chatbox、LobeChat 这类客户端里选「自定义 / OpenAI」，把这四行照抄进去。" +
                    "内容跟着当前模型与地址实时更新。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!c.apiRunning) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "先点上面的「启动服务」，地址才会变成真实的局域网 IP。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(10.dp))
            CopyField("标题", "Mikan") { c.copy("Mikan", "标题已复制") }
            CopyField("地址", base) { c.copy(base, "地址已复制") }
            CopyField("API 密钥", key) { c.copy(key, "密钥已复制") }
            CopyField("模型 ID", mid, enabled = loaded) {
                c.copy(mid, "模型 ID 已复制")
            }
            Spacer(Modifier.height(12.dp))
            GhostButton("复制全部四行", Modifier.fillMaxWidth()) {
                c.copy(
                    "标题：Mikan\n地址：$base\nAPI 密钥：$key\n模型 ID：" +
                        (if (loaded) mid else "（先加载一个模型）"),
                    "四行已复制"
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "地址末尾带 /v1；客户端自己会补 /v1 的话，把结尾删掉。没设口令时密钥填 none 即可。点「验证」应能拉到模型列表。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // ---------------- auth
        Spacer(Modifier.height(20.dp))
        SectionLabel("访问控制")
        CardBox {
            SettingRow(
                "接口口令",
                if (c.apiToken.isBlank()) "未设置，局域网内任何人可调用" else "已开启，请求需带 Bearer 口令"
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
                    TextActionSmall("修改") { showToken = true }
                }
            }
        }

        // ---------------- endpoints
        Spacer(Modifier.height(20.dp))
        SectionLabel("可用端点")
        CardBox {
            KeyValue("网页对话", "GET  /", mono = true)
            KeyValue("接口说明", "GET  /docs", mono = true)
            KeyValue("对话", "POST /v1/chat/completions", mono = true)
            KeyValue("补全", "POST /v1/completions", mono = true)
            KeyValue("模型列表", "GET  /v1/models", mono = true)
            KeyValue("切换模型", "POST /v1/models/load", mono = true)
            KeyValue("健康", "GET  /health", mono = true)
        }

        // ---------------- examples
        Spacer(Modifier.height(20.dp))
        SectionLabel("curl 试一下")
        CodeSample(c, "bash", "curl $base/chat/completions \\\n  -H \"Content-Type: application/json\" \\\n  -d '{\"messages\":[{\"role\":\"user\",\"content\":\"你好\"}]}'")

        Spacer(Modifier.height(12.dp))
        SectionLabel("Python (OpenAI SDK)")
        CodeSample(
            c, "python",
            "from openai import OpenAI\n" +
                "client = OpenAI(base_url=\"$base\", api_key=\"${if (c.apiToken.isBlank()) "none" else c.apiToken}\")\n" +
                "r = client.chat.completions.create(\n" +
                "    model=\"local\",\n" +
                "    messages=[{\"role\": \"user\", \"content\": \"你好\"}],\n" +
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
                    "服务运行在前台服务里，退出应用界面或锁屏都会继续；在系统通知里可以随时停止。" +
                        "同一时间只会处理一个请求，多个客户端并发时会排队。",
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
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(20.dp)) {
                    Text("修改端口", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(12.dp))
                    DialogField(text, { text = it.filter { ch -> ch.isDigit() }.take(5) }, "8080", "端口号")
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GhostButton("取消", Modifier.weight(1f)) { showPort = false }
                        PrimaryButton("保存", Modifier.weight(1f)) {
                            val p = text.toIntOrNull()
                            if (p == null || p !in 1024..65535) {
                                c.toast("端口需在 1024 - 65535 之间")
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
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(20.dp)) {
                    Text("接口口令", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "客户端请求头需带 Authorization: Bearer <口令>",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    DialogField(text, { text = it.trim() }, "留空则关闭校验", "口令")
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GhostButton("取消", Modifier.weight(1f)) { showToken = false }
                        PrimaryButton("保存", Modifier.weight(1f)) {
                            c.updateToken(text)
                            showToken = false
                            c.toast(if (text.isBlank()) "已关闭口令校验" else "已设置口令")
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
        IconAction(R.drawable.ic_copy, "复制$label", enabled = enabled, onClick = onCopy)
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
                TextActionSmall("复制") { c.copy(code, "已复制") }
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
                    contentDescription = "接口地址二维码",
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
