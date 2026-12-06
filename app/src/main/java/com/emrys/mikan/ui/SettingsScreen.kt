package com.emrys.mikan.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.emrys.mikan.BuildConfig
import com.emrys.mikan.R

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.emrys.mikan.core.ExtremeMode
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emrys.mikan.data.Prefs
import com.emrys.mikan.data.VoiceStore
import com.emrys.mikan.data.humanSize
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(c: AppController) {
    var showClear by remember { mutableStateOf(false) }
    var showWhitelist by remember { mutableStateOf(false) }
    var showAdb by remember { mutableStateOf(false) }
    var prompt by remember { mutableStateOf(c.systemPrompt) }
    var showAbout by remember { mutableStateOf(false) }

    if (showAbout) {
        AboutPage(c) { showAbout = false }
        return
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
    ) {
        Spacer(Modifier.height(14.dp))
        PageTitle("设置")
        Spacer(Modifier.height(18.dp))

        // ---------------- appearance
        SectionLabel("外观")
        CardBox {
            Text("主题", style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(10.dp))
            Segmented(
                options = listOf(0 to "跟随系统", 1 to "浅色", 2 to "深色"),
                selected = c.themeMode
            ) { c.updateTheme(it) }
        }

        // ---------------- chat behaviour
        Spacer(Modifier.height(20.dp))
        SectionLabel("对话")
        CardBox {
            SettingRow(
                "启动时新建对话",
                if (c.startNewChat) "每次打开应用都从空白对话开始，旧对话保存在历史里"
                else "打开就回到上次那条对话，接着聊"
            ) {
                Toggle(c.startNewChat) { c.updateStartNewChat(it) }
            }
            Spacer(Modifier.height(6.dp))
            SettingRow(
                "启动时加载上次的模型",
                if (c.autoLoadModel) "打开应用就把上次用的那个模型读进内存，直接能问；只加载这一个"
                else "打开应用先不占内存，去模型页点了才加载"
            ) {
                Toggle(c.autoLoadModel) { c.updateAutoLoadModel(it) }
            }
            Divider(Modifier.padding(vertical = 8.dp))
            SliderSetting(
                title = "深度思考默认步数",
                value = c.bigTaskSteps.toFloat(),
                range = 2f..6f,
                steps = 3,
                format = { "${it.roundToInt()} 步" },
                onCommit = { c.updateBigTaskSteps(it.roundToInt()) }
            )
        }

        // ---------------- security & performance
        Spacer(Modifier.height(20.dp))
        SectionLabel("安全与性能")
        CardBox {
            SettingRow(
                "禁止应用内截屏",
                if (c.secureScreen) "这个界面截不了图、录屏是黑的，最近任务里也看不到内容"
                else "关着的时候可以正常截图"
            ) {
                Toggle(c.secureScreen) { c.updateSecureScreen(it) }
            }
            Divider(Modifier.padding(vertical = 8.dp))
            SettingRow(
                "极限模式",
                if (c.extremeMode) "生成前停掉其他应用，把内存让给模型"
                else "关着不动别的应用"
            ) {
                Toggle(c.extremeMode) { c.updateExtremeMode(it) }
            }
            if (c.extremeMode) {
                Spacer(Modifier.height(8.dp))
                Text(
                    when {
                        c.extremeShizuku -> c.shizukuNote.ifBlank { "shell 通道可用。开关关掉的应用不会被停。" }
                        c.shizukuNote.isNotBlank() -> c.shizukuNote
                        else -> "还没有 shell 通道：点「无线调试」配对并连接。"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (c.extremeShizuku) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.height(8.dp))
                val counts = c.extremeCounts()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton("无线调试", Modifier.weight(1f)) { showAdb = true }
                    GhostButton("管理应用（${counts.first}）", Modifier.weight(1f)) { showWhitelist = true }
                }
                Spacer(Modifier.height(4.dp))
                SettingRow(
                    "打开 App 自动连接",
                    if (c.adbAuto) "每次启动自己找回端口重连，不用再点「连接」"
                    else "启动后停在未连接，要在「无线调试」里手动连"
                ) {
                    Toggle(c.adbAuto) { c.updateAdbAuto(it) }
                }

                Spacer(Modifier.height(10.dp))
                Text("停止方式", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(6.dp))
                Segmented(
                    options = listOf(0 to "结束进程", 1 to "禁用（更强）"),
                    selected = c.extremeMethod
                ) { c.updateExtremeMethod(it) }
                Spacer(Modifier.height(6.dp))
                Text(
                    if (c.extremeMethod == 0) "结束进程就够用，系统需要时会自己把它拉起来，通知不受影响。"
                    else "禁用能挡住自动拉起，但生成结束会立刻恢复；中途崩溃的话下次打开应用也会恢复。",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (c.extremeStatus.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        c.extremeStatus,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // ---------------- web
        Spacer(Modifier.height(20.dp))
        SectionLabel("网页端")
        CardBox {
            SettingRow(
                "网页对话写入本地记录",
                if (c.webSync) "浏览器里聊的内容会存进这里的对话列表，两边都能看"
                else "网页端只做一次性的问答，不留记录"
            ) {
                Toggle(c.webSync) { c.updateWebSync(it) }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "网页端也有「深度思考」，步数在网页上自己选。",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // ---------------- voice input
        Spacer(Modifier.height(20.dp))
        SectionLabel("语音输入")
        CardBox {
            SettingRow("启用语音输入", "关闭后输入框不再显示麦克风，语音库也不会被加载") {
                Toggle(c.voiceEnabled) { c.updateVoiceEnabled(it) }
            }
            if (c.voiceEnabled) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "按住麦克风说话，松手出字；按住时往上滑再松手 = 取消。",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                Segmented(
                    options = listOf(0 to "自动", 1 to "系统", 2 to "离线"),
                    selected = c.voiceMode
                ) { c.updateVoiceMode(it) }
                Spacer(Modifier.height(6.dp))
                Text(
                    when (c.voiceMode) {
                        1 -> "只用系统识别（设备自带语音服务）。更快，但多数国产机型需要联网。"
                        2 -> "只用本地 Whisper，断网也能用；转写比系统慢，但音频不出设备。"
                        else -> "有网先用系统识别；断网或系统报网络错误时自动切本地 Whisper。"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                SettingRow("松手直接发送", "关闭时只把文字填进输入框，自己改完再发") {
                    Toggle(c.voiceAutoSend) { c.updateVoiceAutoSend(it) }
                }

                Spacer(Modifier.height(10.dp))
                Text("离线模型", style = MaterialTheme.typography.bodyLarge)
                VoiceStore.MODELS.forEach { m ->
                    val installed = c.voiceInstalled.contains(m.id)
                    val downloading = c.voiceDownloading == m.fileName
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(m.name, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "${m.sizeLabel} · ${m.note}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                        when {
                            downloading -> Text(
                                "${(c.voiceProgress * 100).toInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            installed -> Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "已安装",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    "删除",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { c.deleteVoiceModel(m) }
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                            else -> Text(
                                "下载",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { c.downloadVoiceModel(m) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "都装时优先用体积更大的那个。一次只说一两句话，识别速度取决于音频长度。",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // ---------------- background
        Spacer(Modifier.height(20.dp))
        SectionLabel("后台运行")
        CardBox {
            SettingRow(
                "电池优化",
                "把本应用设为「无限制」，锁屏或切到后台时接口和长回答不会被系统冻结"
            ) {
                TextButton(onClick = { c.openBatterySettings() }) { Text("去设置") }
            }
        }

        // ---------------- answer style
        Spacer(Modifier.height(20.dp))
        SectionLabel("回答风格")
        CardBox {
            Segmented(
                options = listOf(0 to "简洁", 1 to "标准", 2 to "详细"),
                selected = c.answerStyle
            ) { c.updateAnswerStyle(it) }
            Spacer(Modifier.height(10.dp))
            Text(
                when (c.answerStyle) {
                    0 -> "只回一两句，速度快，适合随手查。最大输出自动设为 512。"
                    2 -> "先给结论再分点展开，适合写东西。最大输出自动设为 2048，会慢一些。"
                    else -> "完整回答，先给结论再补充两句。这是默认值，最大输出 1024。"
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "小模型答得太短，通常不是模型不行，而是提示词让它「简洁」。选标准或详细试试。",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // ---------------- performance
        Spacer(Modifier.height(20.dp))
        SectionLabel("性能")
        CardBox {
            // Local copies so the estimate below follows the thumb while it is still being
            // dragged; the controller (and the reload) only sees the value on release.
            var ctx by remember(c.contextSize) { mutableStateOf(c.contextSize.toFloat()) }
            var thr by remember(c.threads, c.cpuCores) { mutableStateOf(c.threads.toFloat()) }
            val memChoices = listOf(
                1024, 1536, 2048, 2560, 3072, 3584, 4096, 4608,
                5120, 5632, 6144, 6656, 7168, 7680, 8192
            )
            fun indexOfLimit(limit: Int): Int {
                if (limit <= 0) return memChoices.size
                val i = memChoices.indexOfFirst { it >= limit }
                return if (i < 0) memChoices.size - 1 else i
            }
            var memIdx by remember(c.memLimitMb) {
                mutableStateOf(indexOfLimit(c.memLimitMb).toFloat())
            }
            val memLimitMb = if (memIdx >= memChoices.size) 0
            else memChoices[memIdx.toInt().coerceIn(0, memChoices.size - 1)]

            SliderSetting(
                title = "上下文长度",
                value = ctx,
                range = 2048f..16384f,
                steps = 13,
                format = { "${(it / 1024f).roundToInt()}K tokens" },
                onDraft = { ctx = it },
                onCommit = {
                    ctx = it
                    c.updateContextSize((it / 1024f).roundToInt() * 1024)
                }
            )
            Divider(Modifier.padding(vertical = 6.dp))
            SliderSetting(
                title = "推理线程",
                value = thr,
                range = 1f..c.cpuCores.toFloat(),
                steps = (c.cpuCores - 2).coerceAtLeast(0),
                format = { "${it.roundToInt()} / ${c.cpuCores} 核" },
                onDraft = { thr = it },
                onCommit = {
                    thr = it
                    c.updateThreads(it.roundToInt())
                }
            )
            Divider(Modifier.padding(vertical = 6.dp))
            SliderSetting(
                title = "内存上限",
                value = memIdx,
                range = 0f..memChoices.size.toFloat(),
                steps = memChoices.size - 1,
                format = { i ->
                    if (i >= memChoices.size) "不限制"
                    else "%.1f GB".format(
                        memChoices[i.toInt().coerceIn(0, memChoices.size - 1)] / 1024f
                    )
                },
                onDraft = { memIdx = it },
                onCommit = {
                    memIdx = it
                    c.updateMemLimit(
                        if (it >= memChoices.size) 0
                        else memChoices[it.toInt().coerceIn(0, memChoices.size - 1)]
                    )
                }
            )
            Spacer(Modifier.height(8.dp))
            // Pure function of the two thumbs and c.profile, so it re-renders on every drag tick.
            val ctxNow = ctx.roundToInt()
            val thrNow = thr.roundToInt()
            val previewMem = c.estimateMemMb(ctxNow)
            val overLimit = memLimitMb > 0 && previewMem > memLimitMb
            val speed = if (overLimit) "超出上限" else c.estimateSpeed(ctxNow, thrNow)
            Text(
                if (previewMem <= 0) {
                    "还没有模型，下载后在模型页加载一次"
                } else {
                    "内存约 %.1f GB · 预计 %s".format(previewMem / 1024f, speed) +
                        if (!overLimit && c.speedText.isNotBlank()) "（实测 ${c.speedText}）" else ""
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (overLimit) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.primary
            )
        }

        // ---------------- sampling
        Spacer(Modifier.height(20.dp))
        SectionLabel("生成参数")
        CardBox {
            SliderSetting(
                title = "温度",
                value = c.temperature,
                range = 0f..1.5f,
                format = { String.format("%.2f", it) },
                onCommit = { c.updateTemperature(it) }
            )
            SliderSetting(
                title = "Top-P",
                value = c.topP,
                range = 0.1f..1f,
                format = { String.format("%.2f", it) },
                onCommit = { c.updateTopP(it) }
            )
            SliderSetting(
                title = "Top-K",
                value = c.topK.toFloat(),
                range = 1f..100f,
                steps = 98,
                format = { it.roundToInt().toString() },
                onCommit = { c.updateTopK(it.roundToInt()) }
            )
            SliderSetting(
                title = "重复惩罚",
                value = c.repeatPenalty,
                range = 1f..1.5f,
                format = { String.format("%.2f", it) },
                onCommit = { c.updateRepeatPenalty(it) }
            )
            SliderSetting(
                title = "单次最大输出",
                value = c.maxTokens.toFloat(),
                range = 256f..4096f,
                steps = 14,
                format = { "${it.roundToInt()} tokens" },
                onCommit = { c.updateMaxTokens(it.roundToInt()) }
            )
        }

        // ---------------- system prompt
        Spacer(Modifier.height(20.dp))
        SectionLabel("系统提示词")
        CardBox {
            TextField(
                value = prompt,
                onValueChange = { prompt = it },
                placeholder = {
                    Text(
                        "设定模型的角色和回答风格",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                textStyle = MaterialTheme.typography.bodyMedium,
                minLines = 3,
                maxLines = 8,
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("保存", Modifier.weight(1f)) {
                    c.updateSystemPrompt(prompt)
                    c.toast("已保存，下一轮对话生效")
                }
                GhostButton("恢复默认") {
                    prompt = Prefs.DEFAULT_SYSTEM_PROMPT
                    c.updateSystemPrompt(prompt)
                }
            }
        }

        // ---------------- storage
        Spacer(Modifier.height(20.dp))
        SectionLabel("联网搜索")
        CardBox {
            Segmented(
                options = listOf(0 to "Bing", 1 to "SearXNG"),
                selected = c.searchEngine
            ) { c.updateSearchEngine(it) }
            Spacer(Modifier.height(8.dp))
            Text(
                if (c.searchEngine == 0)
                    "Bing 搜索结果页，无需密钥，国内网络可直接访问。解析失败时自动重试一次。"
                else "填自己的 SearXNG 地址，并在它的 settings.yml 里打开 json 格式。",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (c.searchEngine == 1) {
                Spacer(Modifier.height(10.dp))
                var url by remember { mutableStateOf(c.prefs.searxUrl) }
                TextField(
                    value = url,
                    onValueChange = { url = it; c.updateSearxUrl(it) },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("https://searx.example.com", style = MaterialTheme.typography.bodyMedium) },
                    textStyle = MaterialTheme.typography.bodyMedium,
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    )
                )
            }
            Spacer(Modifier.height(12.dp))
            SettingRow(
                "深度检索",
                if (c.deepSearch) "先改写关键词、核对资料、再抓正文" else "只搜一次，直接用摘要"
            ) {
                Toggle(c.deepSearch) { c.updateDeepSearch(it) }
            }
            if (c.deepSearch) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "多花 3–8 秒（3B 模型）：模型先把问题压成关键词，再判断资料够不够，" +
                        "不够就换词补搜一轮，最后读前两条网页正文。用 7B 会明显更慢。",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(10.dp))
            SliderSetting(
                title = "参考条数",
                value = c.prefs.searchCount.toFloat(),
                range = 1f..8f,
                steps = 6,
                format = { "${it.toInt()} 条" }
            ) { c.updateSearchCount(it.toInt()) }
            Spacer(Modifier.height(14.dp))
            SliderSetting(
                title = "最多搜索轮数",
                value = c.prefs.searchRounds.toFloat(),
                range = 1f..4f,
                steps = 2,
                format = { "${it.toInt()} 轮" }
            ) { c.updateSearchRounds(it.toInt()) }
            Spacer(Modifier.height(4.dp))
            Text(
                "搜满这么多轮仍然没有可用资料，就停止联网、直接让本地模型凭自己的知识回答。" +
                    "轮数越多越慢，1.5B 建议 2 轮。",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(14.dp))
            Text("正文提取", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            Segmented(
                options = listOf(0 to "本地解析", 1 to "Jina Reader"),
                selected = c.pageReader
            ) { c.updatePageReader(it) }
            Spacer(Modifier.height(8.dp))
            Text(
                if (c.pageReader == 0)
                    "本地剥掉导航、脚本、页脚，只保留正文段落。不额外联网，普通资讯页够用。"
                else "经 r.jina.ai 渲染后取正文，能读 JS 站点；多一次网络往返，偶尔偏慢。",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "对话页底部「联网」按钮控制是否搜索；接口调用时传 web_search: true 也会搜索。",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SectionLabel("存储")
        CardBox {
            KeyValue("模型占用", humanSize(c.installed.sumOf { it.sizeBytes }))
            KeyValue("模型数量", "${c.installed.size} 个")
            KeyValue("对话记录", "${c.history.size} 条")
            Spacer(Modifier.height(10.dp))
            GhostButton("清空全部对话记录", Modifier.fillMaxWidth()) { showClear = true }
        }

        // ---------------- more
        Spacer(Modifier.height(20.dp))
        SectionLabel("更多")
        CardBox {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { showAbout = true }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("关于 Mikan", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "版本 ${BuildConfig.VERSION_NAME} · 开源协议与致谢",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    "›",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(28.dp))
    }

    if (showAdb) {
        AdbDialog(c) { showAdb = false }
    }
    if (showWhitelist) {
        WhitelistDialog(c) { showWhitelist = false }
    }

    if (showClear) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showClear = false },
            title = { Text("清空全部对话？") },
            text = { Text("所有历史对话会从本地删除，无法恢复。") },
            confirmButton = {
                Text(
                    "清空",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            c.clearAllConversations()
                            showClear = false
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            },
            dismissButton = {
                Text(
                    "取消",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showClear = false }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        )
    }
}

/** Wireless-debugging pairing + connect, the same activation Shizuku offers, done by the app itself. */
@Composable
private fun AdbDialog(c: AppController, onClose: () -> Unit) {
    val zh = LocalConfiguration.current.locales[0]?.language == "zh"
    val connected = com.emrys.mikan.core.adb.AdbShell.connected()
    var manual by remember { mutableStateOf(false) }
    var manualAddr by remember { mutableStateOf(c.adbAddress.ifBlank { "127.0.0.1:" }) }
    var manualPort by remember { mutableStateOf("") }
    var manualCode by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (zh) "无线调试" else "Wireless debugging") },
        text = {
            Column {
                Text(
                    when {
                        connected -> (if (zh) "已连接 " else "Connected ") + com.emrys.mikan.core.adb.AdbShell.address()
                        c.adbMessage.isNotBlank() -> c.adbMessage
                        else -> if (zh) "未连接" else "Not connected"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.height(10.dp))
                GhostButton(if (zh) "一键配对" else "Pair", Modifier.fillMaxWidth()) { c.startAdbPairing() }
                Spacer(Modifier.height(6.dp))
                Text(
                    if (zh) "点完去通知栏：找到端口后直接在通知里输入 6 位配对码。配对码在系统「无线调试 → 使用配对码配对设备」的弹窗里。"
                    else "Then use the notification: type the 6-digit code straight into the shade.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (c.adbPairing) {
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = { c.cancelAdbPairing() }) { Text(if (zh) "取消配对" else "Cancel") }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton(if (zh) "连接" else "Connect", Modifier.weight(1f), enabled = !c.adbBusy) {
                        c.adbConnectNow()
                    }
                    GhostButton(if (zh) "开发者选项" else "Developer options", Modifier.weight(1f)) {
                        c.openWirelessDebugSettings()
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    if (zh) "端口由系统广播自动找，换 Wi-Fi、重启都不用重填。" else "Port is discovered automatically.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (connected || c.adbAddress.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = { c.adbForget() }) { Text(if (zh) "断开" else "Disconnect") }
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { manual = !manual }) {
                    Text(if (zh) (if (manual) "收起手动设置" else "手动设置地址") else "Manual address")
                }
                if (manual) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextField(
                            value = manualPort,
                            onValueChange = { v -> manualPort = v.filter { it.isDigit() }.take(5) },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            label = { Text(if (zh) "配对端口" else "Pair port") }
                        )
                        TextField(
                            value = manualCode,
                            onValueChange = { v -> manualCode = v.filter { it.isDigit() }.take(6) },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            label = { Text(if (zh) "配对码" else "Code") }
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    GhostButton(
                        if (zh) "用端口配对" else "Pair with port",
                        Modifier.fillMaxWidth(),
                        enabled = !c.adbBusy && manualPort.isNotBlank() && manualCode.length == 6
                    ) { c.adbPairManual(manualPort, manualCode) }
                    Spacer(Modifier.height(10.dp))
                    TextField(
                        value = manualAddr,
                        onValueChange = { manualAddr = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(if (zh) "IP:端口" else "IP:port") },
                        placeholder = { Text("127.0.0.1:40181") }
                    )
                    Spacer(Modifier.height(6.dp))
                    GhostButton(if (zh) "用这个地址连接" else "Connect with this", Modifier.fillMaxWidth(), enabled = !c.adbBusy) {
                        c.adbConnect(manualAddr)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onClose) { Text(if (zh) "完成" else "Done") }
        }
    )
}

/** Per-app control: every app on the device, one switch each. */
@Composable
private fun WhitelistDialog(c: AppController, onClose: () -> Unit) {
    val context = LocalContext.current
    val pm = context.packageManager
    val apps = remember { c.extremeAppList() }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(0) } // 0 all · 1 managed · 2 exempt
    var sortOpen by remember { mutableStateOf(false) }
    var mem by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    val zh = LocalConfiguration.current.locales[0].language.startsWith("zh")
    var memTried by remember { mutableStateOf(false) }
    var diag by remember { mutableStateOf("") }
    var retry by remember { mutableStateOf(0) }
    LaunchedEffect(retry) {
        val got = withContext(Dispatchers.IO) { c.extremeMemory(retry > 0) }
        diag = c.extremeMemoryDiag()
        mem = got
        memTried = true
    }
    val sorter: Comparator<ExtremeMode.AppEntry> = when (c.extremeSort) {
        1 -> compareByDescending { it.label.lowercase() }
        2 -> compareByDescending { mem[it.pkg] ?: -1L }
        3 -> compareBy { mem[it.pkg] ?: Long.MAX_VALUE }
        else -> compareBy { it.label.lowercase() }
    }
    val ordered = apps.sortedWith(
        compareBy<ExtremeMode.AppEntry> { if (it.locked) 0 else 1 }.then(sorter)
    )
    val shown = ordered.filter { e ->
        (query.isBlank() || e.label.contains(query, true) || e.pkg.contains(query, true)) &&
            when (filter) {
                1 -> !e.locked && c.isExtremeManaged(e)
                2 -> !e.locked && !c.isExtremeManaged(e)
                else -> true
            }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = {
            val counts = c.extremeCounts()
            Text("会停 ${counts.first} / 共 ${apps.size}")
        },
        text = {
            Column {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("搜应用名") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    )
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    listOf("全部", "会停", "不停").forEachIndexed { i, label ->
                        Text(
                            label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (filter == i) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { filter = i }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        "恢复默认",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { c.resetExtremeChoices() }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    SmallAction("全选") { c.setAllExtreme(true) }
                    SmallAction("全不选") { c.setAllExtreme(false) }
                    Spacer(Modifier.weight(1f))
                    Box {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { sortOpen = true }
                                .padding(start = 2.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                        ) {
                            SortGlyph(sortGlyph(c.extremeSort))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                sortTitle(c.extremeSort, zh),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            CaretIcon(MaterialTheme.colorScheme.primary, Modifier.size(16.dp))
                        }
                        DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                            Column(Modifier.width(232.dp).padding(horizontal = 10.dp, vertical = 2.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SortCell(Modifier.weight(1f), "A", sortTitle(0, zh), c.extremeSort == 0) {
                                        c.pickExtremeSort(0)
                                    }
                                    SortCell(Modifier.weight(1f), "Z", sortTitle(1, zh), c.extremeSort == 1) {
                                        c.pickExtremeSort(1)
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SortCell(Modifier.weight(1f), "↓", sortTitle(2, zh), c.extremeSort == 2) {
                                        c.pickExtremeSort(2)
                                    }
                                    SortCell(Modifier.weight(1f), "↑", sortTitle(3, zh), c.extremeSort == 3) {
                                        c.pickExtremeSort(3)
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { sortOpen = false }
                                        .padding(horizontal = 4.dp, vertical = 10.dp)
                                ) {
                                    TickIcon(MaterialTheme.colorScheme.primary, Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        (if (zh) "完成" else "Done") + " · " + sortTitle(c.extremeSort, zh),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
                if (!memTried) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 2.dp)
                    ) {
                        CircularProgressIndicator(
                            strokeWidth = 1.5.dp,
                            modifier = Modifier.size(12.dp),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (zh) "正在读取内存占用" else "Reading memory usage",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (memTried && mem.isEmpty()) {
                    Column(Modifier.padding(top = 2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (zh) "读不到内存占用" else "Memory unavailable",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                            Spacer(Modifier.width(8.dp))
                            SmallAction(if (zh) "重试" else "Retry") { retry++ }
                        }
                        Text(
                            diag.ifBlank { "-" },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                LazyColumn(Modifier.height(344.dp)) {
                    items(shown, key = { it.pkg }) { e ->
                        val managed = c.isExtremeManaged(e)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = !e.locked) { c.setExtremeManaged(e, !managed) }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val icon = remember(e.pkg) {
                                runCatching {
                                    pm.getApplicationIcon(e.pkg).toBitmap(96, 96).asImageBitmap()
                                }.getOrNull()
                            }
                            if (icon != null) {
                                Image(
                                    bitmap = icon,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                )
                            } else {
                                Box(
                                    Modifier
                                        .size(26.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(
                                        strokeWidth = 1.5.dp,
                                        modifier = Modifier.size(12.dp),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    e.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (e.locked) MaterialTheme.colorScheme.onSurfaceVariant
                                    else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                                val kb = mem[e.pkg] ?: 0L
                                Text(
                                    when {
                                        e.locked -> if (zh) "本应用，不能停" else "This app, locked"
                                        kb > 0 -> e.pkg + " · " + humanSize(kb * 1024L)
                                        mem.isNotEmpty() -> e.pkg + " · " + (if (zh) "未运行" else "not running")
                                        else -> e.pkg
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            Toggle(managed && !e.locked) { c.setExtremeManaged(e, it) }
                        }
                    }
                    if (shown.isEmpty()) {
                        item {
                            Text("没有匹配的应用", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Text(
                "完成",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onClose() }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    )
}

@Composable
private fun TickIcon(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val p = Path().apply {
            moveTo(w * 0.14f, h * 0.54f)
            lineTo(w * 0.40f, h * 0.80f)
            lineTo(w * 0.86f, h * 0.22f)
        }
        drawPath(p, color, style = Stroke(width = h * 0.17f, cap = StrokeCap.Round))
    }
}

@Composable
private fun CaretIcon(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val p = Path().apply {
            moveTo(w * 0.22f, h * 0.38f)
            lineTo(w * 0.50f, h * 0.66f)
            lineTo(w * 0.78f, h * 0.38f)
        }
        drawPath(p, color, style = Stroke(width = h * 0.14f, cap = StrokeCap.Round))
    }
}

private fun sortTitle(mode: Int, zh: Boolean): String = when (mode) {
    1 -> if (zh) "名称 Z→A" else "Name Z→A"
    2 -> if (zh) "内存 ↓" else "Memory ↓"
    3 -> if (zh) "内存 ↑" else "Memory ↑"
    else -> if (zh) "名称 A→Z" else "Name A→Z"
}

private fun sortGlyph(mode: Int): String = when (mode) {
    1 -> "Z"
    2 -> "↓"
    3 -> "↑"
    else -> "A"
}

@Composable
private fun SortGlyph(glyph: String) {
    Box(
        Modifier
            .size(20.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
    ) {
        Text(glyph, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun SortCell(
    modifier: Modifier,
    glyph: String,
    title: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            )
            .clickable { onClick() }
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            glyph,
            style = MaterialTheme.typography.titleMedium,
            color = if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(2.dp))
        Text(
            title,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Small text button used inside the app-control dialog's toolbars. */
@Composable
private fun SmallAction(label: String, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 4.dp)
    )
}

@Composable
private fun SliderSetting(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    format: (Float) -> String,
    onDraft: ((Float) -> Unit)? = null,
    onCommit: (Float) -> Unit
) {
    var draft by remember(value) { mutableStateOf(value) }
    Column(Modifier.padding(vertical = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            Text(
                format(draft),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Slider(
            value = draft,
            onValueChange = {
                draft = it
                onDraft?.invoke(it)
            },
            onValueChangeFinished = { onCommit(draft) },
            valueRange = range,
            steps = steps.coerceAtLeast(0)
        )
    }
}

@Composable
private fun Segmented(
    options: List<Pair<Int, String>>,
    selected: Int,
    onSelect: (Int) -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(3.dp)
    ) {
        options.forEach { pair ->
            val on = selected == pair.first
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (on) MaterialTheme.colorScheme.surface else Color.Transparent)
                    .clickable { onSelect(pair.first) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    pair.second,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (on) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun Toggle(checked: Boolean, onChange: (Boolean) -> Unit) {
    Box(
        Modifier
            .size(width = 44.dp, height = 26.dp)
            .clip(RoundedCornerShape(50))
            .background(
                if (checked) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceVariant
            )
            .clickable { onChange(!checked) },
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Box(
            Modifier
                .padding(3.dp)
                .size(20.dp)
                .clip(CircleShape)
                .background(
                    if (checked) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.outline
                )
        )
    }
}

/** Second-level page: 设置 → 更多 → 关于 Mikan, laid out like WeChat's 关于 page. */
@Composable
private fun AboutPage(c: AppController, onBack: () -> Unit) {
    var sub by remember { mutableStateOf(0) }
    if (sub != 0) {
        AboutDetail(sub) { sub = 0 }
        return
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconAction(R.drawable.ic_back, "返回", onClick = onBack)
            Spacer(Modifier.width(4.dp))
            Text("关于", style = MaterialTheme.typography.headlineSmall)
        }

        Spacer(Modifier.height(28.dp))
        Image(
            painterResource(R.drawable.ic_mikan),
            contentDescription = "Mikan",
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .size(88.dp)
                .clip(RoundedCornerShape(22.dp))
        )
        Spacer(Modifier.height(14.dp))
        Text(
            "Mikan",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "版本 " + BuildConfig.VERSION_NAME,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )

        Spacer(Modifier.height(30.dp))
        CardBox(padding = 0) {
            AboutRow("功能介绍", 1) { sub = it }
            Divider(Modifier.padding(start = 16.dp))
            AboutRow("隐私说明", 2) { sub = it }
            Divider(Modifier.padding(start = 16.dp))
            AboutRow("开源许可", 3) { sub = it }
            Divider(Modifier.padding(start = 16.dp))
            AboutRow("GitHub 项目主页", 4) { sub = it }
        }

        Spacer(Modifier.height(14.dp))
        CardBox(padding = 0) {
            AboutRow("复制上次崩溃日志", 0, arrow = false) { c.copyCrashLog() }
        }

        Spacer(Modifier.height(20.dp))
        Text(
            "全部推理在设备本地完成，不联网、不上传任何对话内容。",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun AboutRow(
    title: String,
    sub: Int,
    note: String = "",
    arrow: Boolean = true,
    onClick: (Int) -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onClick(sub) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (note.isNotBlank()) {
            Text(
                note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(6.dp))
        }
        if (arrow) {
            Text(
                "›",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private const val GITHUB_URL = "https://github.com/Emrys-pp/Mikan-LLM"

private val ABOUT_TITLES = mapOf(
    1 to "功能介绍",
    2 to "隐私说明",
    3 to "开源许可",
    4 to "GitHub 项目主页"
)

@Composable
private fun AboutDetail(sub: Int, onBack: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconAction(R.drawable.ic_back, "返回", onClick = onBack)
            Spacer(Modifier.width(4.dp))
            Text(ABOUT_TITLES[sub] ?: "", style = MaterialTheme.typography.headlineSmall)
        }
        Spacer(Modifier.height(16.dp))
        CardBox {
            when (sub) {
                1 -> AboutText(
                    "Mikan 把 llama.cpp 直接编进 APK，模型完全跑在这台设备上。\n\n" +
                        "· 对话：流式输出、Markdown、代码块复制、思考过程折叠、多会话历史。\n" +
                        "· 模型：一键下载推荐模型、本地 GGUF 导入、直链下载、HuggingFace 搜索。\n" +
                        "· 接口：局域网内提供 OpenAI 兼容 API（/v1/chat/completions、/v1/models 等）。\n" +
                        "· 网页版：同一 Wi-Fi 下用浏览器就能聊，不用装客户端。\n" +
                        "· 极限模式：生成前停掉其他应用，把内存让给模型（需要无线调试授权）。"
                )
                2 -> AboutText(
                    "没有云端账号，也没有上传通道。\n\n" +
                        "· 对话、模型文件、设置全部保存在本机，卸载即删除。\n" +
                        "· 只有在下载模型、联网搜索时才会走网络。\n" +
                        "· 局域网接口默认无口令，同网设备都能调用；需要时在「接口」页设一个口令。\n" +
                        "· 不需要通讯录、位置、相册等权限；无线调试授权仅用于极限模式的停应用。"
                )
                3 -> AboutText(
                    "llama.cpp / ggml — MIT\n" +
                        "AndroidX、Jetpack Compose、Material 3 — Apache-2.0\n" +
                        "ZXing（二维码）— Apache-2.0\n" +
                        "BouncyCastle — MIT\n" +
                        "Shizuku 的 ADB 配对实现 — Apache-2.0\n\n" +
                        "本应用以 MIT 协议开源，欢迎 fork 后自行分发。"
                )
                else -> {
                    val ctx = LocalContext.current
                    Column {
                        AboutText(
                            "github.com/Emrys-pp/Mikan-LLM\n\n" +
                                "· 源码：Kotlin + Jetpack Compose，MIT 协议\n" +
                                "· Releases：下载最新版本的 APK\n" +
                                "· Issue：报问题、提建议，都在这里"
                        )
                        Spacer(Modifier.height(6.dp))
                        Row {
                            TextButton(onClick = {
                                runCatching {
                                    ctx.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(GITHUB_URL))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }.onFailure {
                                    Toast.makeText(ctx, "没有可用的浏览器", Toast.LENGTH_SHORT).show()
                                }
                            }) {
                                Text("在浏览器打开")
                            }
                            Spacer(Modifier.width(4.dp))
                            TextButton(onClick = {
                                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("mikan-github", GITHUB_URL))
                                Toast.makeText(ctx, "链接已复制", Toast.LENGTH_SHORT).show()
                            }) {
                                Text("复制链接")
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun AboutText(body: String) {
    Text(
        body,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
        lineHeight = 22.sp
    )
}
