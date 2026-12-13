package com.emrys.mikan.ui

import com.emrys.mikan.Str

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import java.net.HttpURLConnection
import java.net.URL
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
import android.app.Activity
import android.os.Build
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.emrys.mikan.data.Lang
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
        PageTitle(stringResource(R.string.tab_settings))
        Spacer(Modifier.height(18.dp))

        // ---------------- appearance
        SectionLabel(stringResource(R.string.settings_appearance))
        CardBox {
            Text(stringResource(R.string.settings_language), style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(10.dp))
            LanguagePicker(c)
            Spacer(Modifier.height(14.dp))
            Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(10.dp))
            Segmented(
                options = listOf(0 to stringResource(R.string.theme_system), 1 to stringResource(R.string.theme_light), 2 to stringResource(R.string.theme_dark)),
                selected = c.themeMode
            ) { c.updateTheme(it) }
        }

        // ---------------- chat behaviour
        Spacer(Modifier.height(20.dp))
        SectionLabel(stringResource(R.string.conversation))
        CardBox {
            SettingRow(
                stringResource(R.string.setting_new_chat_on_start),
                if (c.startNewChat) stringResource(R.string.setting_new_chat_on)
                else stringResource(R.string.setting_new_chat_off)
            ) {
                Toggle(c.startNewChat) { c.updateStartNewChat(it) }
            }
            Spacer(Modifier.height(6.dp))
            SettingRow(
                stringResource(R.string.setting_autoload),
                if (c.autoLoadModel) stringResource(R.string.setting_autoload_on)
                else stringResource(R.string.setting_autoload_off)
            ) {
                Toggle(c.autoLoadModel) { c.updateAutoLoadModel(it) }
            }
            Divider(Modifier.padding(vertical = 8.dp))
            SliderSetting(
                title = stringResource(R.string.setting_plan_steps),
                value = c.bigTaskSteps.toFloat(),
                range = 2f..6f,
                steps = 3,
                format = { Str.get(R.string.steps_value, it.roundToInt()) },
                onCommit = { c.updateBigTaskSteps(it.roundToInt()) }
            )
        }

        // ---------------- security & performance
        Spacer(Modifier.height(20.dp))
        SectionLabel(stringResource(R.string.settings_security))
        CardBox {
            SettingRow(
                stringResource(R.string.setting_secure_screen),
                if (c.secureScreen) stringResource(R.string.setting_secure_on)
                else stringResource(R.string.setting_secure_off)
            ) {
                Toggle(c.secureScreen) { c.updateSecureScreen(it) }
            }
            Divider(Modifier.padding(vertical = 8.dp))
            SettingRow(
                stringResource(R.string.setting_extreme),
                if (c.extremeMode) stringResource(R.string.setting_extreme_on)
                else stringResource(R.string.setting_extreme_off)
            ) {
                Toggle(c.extremeMode) { c.updateExtremeMode(it) }
            }
            if (c.extremeMode) {
                Spacer(Modifier.height(8.dp))
                Text(
                    when {
                        c.extremeShizuku -> c.shizukuNote.ifBlank { stringResource(R.string.extreme_shell_ready) }
                        c.shizukuNote.isNotBlank() -> c.shizukuNote
                        else -> stringResource(R.string.extreme_shell_missing)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (c.extremeShizuku) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.height(8.dp))
                val counts = c.extremeCounts()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton(stringResource(R.string.adb_wireless), Modifier.weight(1f)) { showAdb = true }
                    GhostButton(Str.get(R.string.manage_apps_count, counts.first), Modifier.weight(1f)) { showWhitelist = true }
                }
                Spacer(Modifier.height(4.dp))
                SettingRow(
                    stringResource(R.string.setting_adb_auto),
                    if (c.adbAuto) stringResource(R.string.setting_adb_auto_on)
                    else stringResource(R.string.setting_adb_auto_off)
                ) {
                    Toggle(c.adbAuto) { c.updateAdbAuto(it) }
                }

                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.setting_stop_method), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(6.dp))
                Segmented(
                    options = listOf(0 to stringResource(R.string.stop_force_stop), 1 to stringResource(R.string.stop_disable)),
                    selected = c.extremeMethod
                ) { c.updateExtremeMethod(it) }
                Spacer(Modifier.height(6.dp))
                Text(
                    if (c.extremeMethod == 0) stringResource(R.string.stop_force_stop_desc)
                    else stringResource(R.string.stop_disable_desc),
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
        SectionLabel(stringResource(R.string.settings_web))
        CardBox {
            SettingRow(
                stringResource(R.string.setting_web_sync),
                if (c.webSync) stringResource(R.string.setting_web_sync_on)
                else stringResource(R.string.setting_web_sync_off)
            ) {
                Toggle(c.webSync) { c.updateWebSync(it) }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.setting_web_think),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // ---------------- voice input
        Spacer(Modifier.height(20.dp))
        SectionLabel(stringResource(R.string.settings_voice))
        CardBox {
            SettingRow(stringResource(R.string.setting_voice_enable), stringResource(R.string.setting_voice_enable_desc)) {
                Toggle(c.voiceEnabled) { c.updateVoiceEnabled(it) }
            }
            if (c.voiceEnabled) {
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.setting_voice_howto),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                Segmented(
                    options = listOf(0 to stringResource(R.string.voice_mode_auto), 1 to stringResource(R.string.voice_mode_system), 2 to stringResource(R.string.voice_mode_offline)),
                    selected = c.voiceMode
                ) { c.updateVoiceMode(it) }
                Spacer(Modifier.height(6.dp))
                Text(
                    when (c.voiceMode) {
                        1 -> stringResource(R.string.voice_mode_system_desc)
                        2 -> stringResource(R.string.voice_mode_offline_desc)
                        else -> stringResource(R.string.voice_mode_auto_desc)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                SettingRow(stringResource(R.string.setting_voice_send), stringResource(R.string.setting_voice_send_desc)) {
                    Toggle(c.voiceAutoSend) { c.updateVoiceAutoSend(it) }
                }

                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.voice_offline_models), style = MaterialTheme.typography.bodyLarge)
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
                                    stringResource(R.string.state_installed),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    stringResource(R.string.action_delete),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { c.deleteVoiceModel(m) }
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                            else -> Text(
                                stringResource(R.string.action_download),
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
                    stringResource(R.string.voice_models_hint),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // ---------------- background
        Spacer(Modifier.height(20.dp))
        SectionLabel(stringResource(R.string.settings_background))
        CardBox {
            SettingRow(
                stringResource(R.string.setting_battery),
                stringResource(R.string.setting_battery_desc)
            ) {
                TextButton(onClick = { c.openBatterySettings() }) { Text(stringResource(R.string.action_open_settings)) }
            }
        }

        // ---------------- answer style
        Spacer(Modifier.height(20.dp))
        SectionLabel(stringResource(R.string.settings_answer_style))
        CardBox {
            Segmented(
                options = listOf(0 to stringResource(R.string.style_brief), 1 to stringResource(R.string.style_standard), 2 to stringResource(R.string.style_detailed)),
                selected = c.answerStyle
            ) { c.updateAnswerStyle(it) }
            Spacer(Modifier.height(10.dp))
            Text(
                when (c.answerStyle) {
                    0 -> stringResource(R.string.style_brief_desc)
                    2 -> stringResource(R.string.style_detailed_desc)
                    else -> stringResource(R.string.style_standard_desc)
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.style_hint),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // ---------------- performance
        Spacer(Modifier.height(20.dp))
        SectionLabel(stringResource(R.string.settings_performance))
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
                title = Str.get(R.string.setting_context),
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
                title = Str.get(R.string.setting_threads),
                value = thr,
                range = 1f..c.cpuCores.toFloat(),
                steps = (c.cpuCores - 2).coerceAtLeast(0),
                format = { Str.get(R.string.threads_value, it.roundToInt(), c.cpuCores) },
                onDraft = { thr = it },
                onCommit = {
                    thr = it
                    c.updateThreads(it.roundToInt())
                }
            )
            Divider(Modifier.padding(vertical = 6.dp))
            SliderSetting(
                title = Str.get(R.string.setting_mem_limit),
                value = memIdx,
                range = 0f..memChoices.size.toFloat(),
                steps = memChoices.size - 1,
                format = { i ->
                    if (i >= memChoices.size) Str.get(R.string.mem_unlimited)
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
            val speed = if (overLimit) Str.get(R.string.speed_over_limit) else c.estimateSpeed(ctxNow, thrNow)
            Text(
                if (previewMem <= 0) {
                    Str.get(R.string.speed_need_model)
                } else {
                    Str.get(R.string.speed_estimate).format(previewMem / 1024f, speed) +
                        if (!overLimit && c.speedText.isNotBlank()) Str.get(R.string.measured_speed, c.speedText) else ""
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (overLimit) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.primary
            )
        }

        // ---------------- sampling
        Spacer(Modifier.height(20.dp))
        SectionLabel(Str.get(R.string.settings_generation))
        CardBox {
            SliderSetting(
                title = Str.get(R.string.setting_temperature),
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
                title = Str.get(R.string.setting_repeat_penalty),
                value = c.repeatPenalty,
                range = 1f..1.5f,
                format = { String.format("%.2f", it) },
                onCommit = { c.updateRepeatPenalty(it) }
            )
            SliderSetting(
                title = Str.get(R.string.setting_max_tokens),
                value = c.maxTokens.toFloat(),
                range = 256f..4096f,
                steps = 14,
                format = { "${it.roundToInt()} tokens" },
                onCommit = { c.updateMaxTokens(it.roundToInt()) }
            )
        }

        // ---------------- system prompt
        Spacer(Modifier.height(20.dp))
        SectionLabel(Str.get(R.string.settings_system_prompt))
        CardBox {
            TextField(
                value = prompt,
                onValueChange = { prompt = it },
                placeholder = {
                    Text(
                        Str.get(R.string.prompt_hint),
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
                PrimaryButton(Str.get(R.string.action_save), Modifier.weight(1f)) {
                    c.updateSystemPrompt(prompt)
                    c.toast(Str.get(R.string.prompt_saved))
                }
                GhostButton(Str.get(R.string.action_restore_defaults)) {
                    prompt = Str.get(R.string.default_system_prompt)
                    c.updateSystemPrompt(prompt)
                }
            }
        }

        // ---------------- storage
        Spacer(Modifier.height(20.dp))
        SectionLabel(Str.get(R.string.settings_web_search))
        CardBox {
            Segmented(
                options = listOf(0 to "Bing", 1 to "SearXNG"),
                selected = c.searchEngine
            ) { c.updateSearchEngine(it) }
            Spacer(Modifier.height(8.dp))
            Text(
                if (c.searchEngine == 0)
                    Str.get(R.string.engine_bing_desc)
                else Str.get(R.string.engine_searxng_desc),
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
                Str.get(R.string.setting_deep_search),
                if (c.deepSearch) Str.get(R.string.setting_deep_search_on) else Str.get(R.string.setting_deep_search_off)
            ) {
                Toggle(c.deepSearch) { c.updateDeepSearch(it) }
            }
            if (c.deepSearch) {
                Spacer(Modifier.height(6.dp))
                Text(
                    Str.get(R.string.setting_deep_search_desc_1) +
                        Str.get(R.string.setting_deep_search_desc_2),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(10.dp))
            SliderSetting(
                title = Str.get(R.string.setting_search_count),
                value = c.prefs.searchCount.toFloat(),
                range = 1f..8f,
                steps = 6,
                format = { Str.get(R.string.count_items, it.toInt()) }
            ) { c.updateSearchCount(it.toInt()) }
            Spacer(Modifier.height(14.dp))
            SliderSetting(
                title = Str.get(R.string.setting_search_rounds),
                value = c.prefs.searchRounds.toFloat(),
                range = 1f..4f,
                steps = 2,
                format = { Str.get(R.string.count_rounds, it.toInt()) }
            ) { c.updateSearchRounds(it.toInt()) }
            Spacer(Modifier.height(4.dp))
            Text(
                Str.get(R.string.setting_rounds_desc_1) +
                    Str.get(R.string.setting_rounds_desc_2),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(14.dp))
            Text(Str.get(R.string.setting_page_reader), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            Segmented(
                options = listOf(0 to Str.get(R.string.reader_local), 1 to "Jina Reader"),
                selected = c.pageReader
            ) { c.updatePageReader(it) }
            Spacer(Modifier.height(8.dp))
            Text(
                if (c.pageReader == 0)
                    Str.get(R.string.reader_local_desc)
                else Str.get(R.string.reader_jina_desc),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(
                Str.get(R.string.search_toggle_hint),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SectionLabel(Str.get(R.string.settings_storage))
        CardBox {
            KeyValue(Str.get(R.string.storage_models), humanSize(c.installed.sumOf { it.sizeBytes }))
            KeyValue(Str.get(R.string.storage_model_count), Str.get(R.string.count_models, c.installed.size))
            KeyValue(Str.get(R.string.chat_history), Str.get(R.string.count_conversations, c.history.size))
            Spacer(Modifier.height(10.dp))
            GhostButton(Str.get(R.string.action_clear_history), Modifier.fillMaxWidth()) { showClear = true }
        }

        // ---------------- more
        Spacer(Modifier.height(20.dp))
        SectionLabel(Str.get(R.string.settings_more))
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
                    Text(Str.get(R.string.about_mikan), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        Str.get(R.string.about_row_version, BuildConfig.VERSION_NAME),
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
            title = { Text(Str.get(R.string.clear_history_title)) },
            text = { Text(Str.get(R.string.clear_history_text)) },
            confirmButton = {
                Text(
                    Str.get(R.string.action_clear),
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
                    Str.get(R.string.action_cancel),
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
    val connected = com.emrys.mikan.core.adb.AdbShell.connected()
    var manual by remember { mutableStateOf(false) }
    var manualAddr by remember { mutableStateOf(c.adbAddress.ifBlank { "127.0.0.1:" }) }
    var manualPort by remember { mutableStateOf("") }
    var manualCode by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.adb_wireless)) },
        text = {
            Column {
                Text(
                    when {
                        connected -> Str.get(R.string.adb_connected_prefix) + com.emrys.mikan.core.adb.AdbShell.address()
                        c.adbMessage.isNotBlank() -> c.adbMessage
                        else -> stringResource(R.string.adb_not_connected)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.height(10.dp))
                GhostButton(stringResource(R.string.adb_pair_action), Modifier.fillMaxWidth()) { c.startAdbPairing() }
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.adb_pair_hint),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (c.adbPairing) {
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = { c.cancelAdbPairing() }) { Text(stringResource(R.string.adb_cancel_pairing)) }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton(stringResource(R.string.action_connect), Modifier.weight(1f), enabled = !c.adbBusy) {
                        c.adbConnectNow()
                    }
                    GhostButton(stringResource(R.string.adb_dev_options), Modifier.weight(1f)) {
                        c.openWirelessDebugSettings()
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.adb_port_auto),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (connected || c.adbAddress.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = { c.adbForget() }) { Text(stringResource(R.string.action_disconnect)) }
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { manual = !manual }) {
                    Text(if (manual) stringResource(R.string.adb_hide_manual) else stringResource(R.string.adb_show_manual))
                }
                if (manual) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextField(
                            value = manualPort,
                            onValueChange = { v -> manualPort = v.filter { it.isDigit() }.take(5) },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            label = { Text(stringResource(R.string.adb_pair_port)) }
                        )
                        TextField(
                            value = manualCode,
                            onValueChange = { v -> manualCode = v.filter { it.isDigit() }.take(6) },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            label = { Text(stringResource(R.string.adb_pair_code)) }
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    GhostButton(
                        stringResource(R.string.adb_pair_with_port),
                        Modifier.fillMaxWidth(),
                        enabled = !c.adbBusy && manualPort.isNotBlank() && manualCode.length == 6
                    ) { c.adbPairManual(manualPort, manualCode) }
                    Spacer(Modifier.height(10.dp))
                    TextField(
                        value = manualAddr,
                        onValueChange = { manualAddr = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(stringResource(R.string.adb_ip_port)) },
                        placeholder = { Text("127.0.0.1:40181") }
                    )
                    Spacer(Modifier.height(6.dp))
                    GhostButton(stringResource(R.string.adb_connect_custom), Modifier.fillMaxWidth(), enabled = !c.adbBusy) {
                        c.adbConnect(manualAddr)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onClose) { Text(stringResource(R.string.state_done)) }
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
            Text(Str.get(R.string.apps_stop_count, counts.first, apps.size))
        },
        text = {
            Column {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.apps_search_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    )
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    listOf(stringResource(R.string.apps_filter_all), stringResource(R.string.apps_filter_stop), stringResource(R.string.apps_filter_keep)).forEachIndexed { i, label ->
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
                        stringResource(R.string.action_restore_defaults),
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
                    SmallAction(stringResource(R.string.apps_select_all)) { c.setAllExtreme(true) }
                    SmallAction(stringResource(R.string.apps_select_none)) { c.setAllExtreme(false) }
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
                                sortTitle(c.extremeSort),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            CaretIcon(MaterialTheme.colorScheme.primary, Modifier.size(16.dp))
                        }
                        DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                            Column(Modifier.width(232.dp).padding(horizontal = 10.dp, vertical = 2.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SortCell(Modifier.weight(1f), "A", sortTitle(0), c.extremeSort == 0) {
                                        c.pickExtremeSort(0)
                                    }
                                    SortCell(Modifier.weight(1f), "Z", sortTitle(1), c.extremeSort == 1) {
                                        c.pickExtremeSort(1)
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SortCell(Modifier.weight(1f), "↓", sortTitle(2), c.extremeSort == 2) {
                                        c.pickExtremeSort(2)
                                    }
                                    SortCell(Modifier.weight(1f), "↑", sortTitle(3), c.extremeSort == 3) {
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
                                        (stringResource(R.string.state_done)) + " · " + sortTitle(c.extremeSort),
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
                            stringResource(R.string.apps_reading_mem),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (memTried && mem.isEmpty()) {
                    Column(Modifier.padding(top = 2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(R.string.apps_mem_unavailable),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                            Spacer(Modifier.width(8.dp))
                            SmallAction(stringResource(R.string.action_retry)) { retry++ }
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
                                        e.locked -> stringResource(R.string.apps_this_locked)
                                        kb > 0 -> e.pkg + " · " + humanSize(kb * 1024L)
                                        mem.isNotEmpty() -> e.pkg + " · " + (stringResource(R.string.apps_not_running))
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
                            Text(stringResource(R.string.apps_no_match), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Text(
                stringResource(R.string.state_done),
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

private fun sortTitle(mode: Int): String = when (mode) {
    1 -> Str.get(R.string.sort_name_desc)
    2 -> Str.get(R.string.sort_mem_desc)
    3 -> Str.get(R.string.sort_mem_asc)
    else -> Str.get(R.string.sort_name_asc)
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
    BackHandler { if (sub != 0) sub = 0 else onBack() }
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
            IconAction(R.drawable.ic_back, stringResource(R.string.action_back), onClick = onBack)
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.about_title), style = MaterialTheme.typography.headlineSmall)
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
            stringResource(R.string.version_prefix) + BuildConfig.VERSION_NAME,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )

        Spacer(Modifier.height(30.dp))
        CardBox(padding = 0) {
            AboutRow(stringResource(R.string.about_features), 1) { sub = it }
            Divider(Modifier.padding(start = 16.dp))
            AboutRow(stringResource(R.string.about_privacy), 2) { sub = it }
            Divider(Modifier.padding(start = 16.dp))
            AboutRow(stringResource(R.string.about_licenses), 3) { sub = it }
            Divider(Modifier.padding(start = 16.dp))
            AboutRow(stringResource(R.string.about_github), 4) { sub = it }
        }

        Spacer(Modifier.height(14.dp))
        CardBox(padding = 0) {
            AboutRow(stringResource(R.string.about_copy_crash), 0, arrow = false) { c.copyCrashLog() }
        }

        Spacer(Modifier.height(20.dp))
        Text(
            stringResource(R.string.about_tagline),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.by_emrys),
            style = MaterialTheme.typography.bodySmall,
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
private const val README_URL = "https://raw.githubusercontent.com/Emrys-pp/Mikan-LLM/main/README.md"

/** 清洗在线/本地 README：去掉开头 HTML 徽标与语言切换头、截图章节，Markdown 表格转为项目符号列表。 */
private fun normalizeReadme(raw: String): String {
    val lines = raw.replace("\r\n", "\n").split("\n")
    val out = mutableListOf<String>()
    var i = 0
    fun cells(row: String) = row.trim().trim('|').split("|").map { it.trim() }
    while (i < lines.size) {
        val t = lines[i].trim()
        if (out.isEmpty() && (t.startsWith("<") || t.isBlank())) { i++; continue }
        if (t == "## 截图") {
            i++
            while (i < lines.size && !lines[i].startsWith("## ")) i++
            continue
        }
        if (t.startsWith("|")) {
            val block = mutableListOf<String>()
            while (i < lines.size && lines[i].trim().startsWith("|")) { block.add(lines[i]); i++ }
            if (block.size >= 2) {
                block.drop(2).forEach { row ->
                    val r = cells(row)
                    if (r.isEmpty() || r.all { it.isEmpty() }) return@forEach
                    val rest = r.drop(1).filter { it.isNotEmpty() }.joinToString(" · ")
                    out += if (rest.isNotEmpty()) "- **${r[0]}**：$rest" else "- **${r[0]}**"
                }
            }
            continue
        }
        out.add(lines[i]); i++
    }
    return out.joinToString("\n").trim()
}

/** 拉取 GitHub raw 上的最新 README；网络失败或超时返回 null，由调用方回退本地副本。 */
private fun fetchOnlineReadme(): String? {
    var conn: HttpURLConnection? = null
    return runCatching {
        conn = (URL(README_URL).openConnection() as HttpURLConnection)
        conn.connectTimeout = 5000
        conn.readTimeout = 5000
        conn.setRequestProperty("User-Agent", "Mikan/1.1.0")
        conn.setRequestProperty("Accept", "text/plain")
        if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
        conn.inputStream.bufferedReader(Charsets.UTF_8).readText()
    }.getOrNull().also { conn?.disconnect() }
}

private fun aboutTitles(): Map<Int, String> = mapOf(
    1 to Str.get(R.string.about_features),
    2 to Str.get(R.string.about_privacy),
    3 to Str.get(R.string.about_licenses),
    4 to Str.get(R.string.about_github)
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
            IconAction(R.drawable.ic_back, stringResource(R.string.action_back), onClick = onBack)
            Spacer(Modifier.width(4.dp))
            Text(aboutTitles()[sub] ?: "", style = MaterialTheme.typography.headlineSmall)
        }
        Spacer(Modifier.height(16.dp))
        val ctx = LocalContext.current
        val localReadme = remember(ctx) {
            runCatching {
                normalizeReadme(ctx.assets.open("README.md").bufferedReader(Charsets.UTF_8).readText())
            }.getOrDefault("")
        }
        var onlineReadme by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(Unit) {
            onlineReadme = withContext(Dispatchers.IO) {
                fetchOnlineReadme()?.let { normalizeReadme(it) }
            }
        }
        val readme = onlineReadme ?: localReadme
        CardBox {
            when (sub) {
                1 -> MarkdownText(readme)
                2 -> AboutText(
                    Str.get(R.string.about_privacy_intro) +
                        Str.get(R.string.about_privacy_local) +
                        Str.get(R.string.about_privacy_net) +
                        Str.get(R.string.about_privacy_token) +
                        stringResource(R.string.about_privacy_perms)
                )
                3 -> AboutText(
                    "llama.cpp / ggml — MIT\n" +
                        "AndroidX、Jetpack Compose、Material 3 — Apache-2.0\n" +
                        Str.get(R.string.about_license_zxing) + "\n" +
                        "BouncyCastle — MIT\n" +
                        Str.get(R.string.about_license_adb) + "\n\n" +
                        stringResource(R.string.about_license_mit)
                )
                else -> {
                    Column {
                        AboutText(
                            "github.com/Emrys-pp/Mikan-LLM\n\n" +
                                Str.get(R.string.about_github_source) + "\n" +
                                Str.get(R.string.about_github_releases) + "\n" +
                                stringResource(R.string.about_github_issue)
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
                                    Toast.makeText(ctx, Str.get(R.string.err_no_browser), Toast.LENGTH_SHORT).show()
                                }
                            }) {
                                Text(stringResource(R.string.about_open_browser))
                            }
                            Spacer(Modifier.width(4.dp))
                            TextButton(onClick = {
                                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("mikan-github", GITHUB_URL))
                                Toast.makeText(ctx, Str.get(R.string.link_copied), Toast.LENGTH_SHORT).show()
                            }) {
                                Text(stringResource(R.string.about_copy_link))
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

/** Settings → appearance → language. Names are shown in their own language. */
@Composable
private fun LanguagePicker(c: AppController) {
    var open by remember { mutableStateOf(false) }
    val activity = LocalContext.current as? Activity
    Box {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text(
                if (c.lang == Lang.SYSTEM) stringResource(R.string.lang_system)
                else Lang.name(c.lang) ?: c.lang
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Lang.TAGS.forEach { tag ->
                DropdownMenuItem(
                    text = {
                        Text(
                            if (tag == Lang.SYSTEM) stringResource(R.string.lang_system)
                            else Lang.name(tag) ?: tag
                        )
                    },
                    onClick = {
                        open = false
                        if (tag != c.lang) {
                            c.updateLang(tag)
                            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) activity?.recreate()
                        }
                    }
                )
            }
        }
    }
}
