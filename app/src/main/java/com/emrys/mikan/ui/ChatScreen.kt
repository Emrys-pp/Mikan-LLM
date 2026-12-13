package com.emrys.mikan.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.core.content.ContextCompat
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import android.content.Intent
import android.net.Uri
import com.emrys.mikan.core.LlmEngine
import com.emrys.mikan.data.SearchHit
import kotlinx.coroutines.delay
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.emrys.mikan.R
import com.emrys.mikan.Str
import androidx.compose.ui.res.stringResource
import com.emrys.mikan.data.Conversation
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun ChatScreen(
    c: AppController,
    showHistoryPane: Boolean,
    onOpenModels: () -> Unit
) {
    var historyOpen by remember { mutableStateOf(false) }

    Row(Modifier.fillMaxSize()) {
        if (showHistoryPane) {
            HistoryPane(c, Modifier.width(272.dp).fillMaxHeight())
            Box(
                Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )
        }
        Column(Modifier.weight(1f).fillMaxHeight()) {
            ChatHeader(c, showHistoryPane) { historyOpen = true }
            Box(Modifier.weight(1f)) {
                if (c.messages.isEmpty()) {
                    ChatEmpty(c, onOpenModels)
                } else {
                    MessageList(c)
                }
            }
            if (!c.modelReady) ModelBanner(onOpenModels)
            InputBar(c)
        }
    }

    if (historyOpen) {
        Dialog(onDismissRequest = { historyOpen = false }) {
            BackHandler { historyOpen = false }
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth().fillMaxHeight(0.7f)
            ) {
                Column {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.chat_history), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        IconAction(R.drawable.ic_close, stringResource(R.string.action_close)) { historyOpen = false }
                    }
                    HistoryPane(c, Modifier.fillMaxSize()) { historyOpen = false }
                }
            }
        }
    }
}

// ------------------------------------------------------------------- header

@Composable
private fun ChatHeader(c: AppController, wide: Boolean, onHistory: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 6.dp, top = 10.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                c.currentTitle,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            // Second line only: model + context + speed on the left, live CPU/memory on the
            // right, so the header stays two rows tall on a phone.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    c.statusLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(10.dp))
                SystemStatsLine()
            }
        }
        if (!wide) IconAction(R.drawable.ic_history, stringResource(R.string.chat_history_long), onClick = onHistory)
        IconAction(R.drawable.ic_add, stringResource(R.string.new_chat)) { c.newConversation() }
    }
}

// ----------------------------------------------------------------- messages

@Composable
private fun MessageList(c: AppController) {
    val state = rememberLazyListState()

    LaunchedEffect(Unit) {
        snapshotFlow {
            c.messages.size to (c.messages.lastOrNull()?.content?.length ?: 0)
        }.collect {
            if (c.messages.isNotEmpty()) {
                runCatching { state.scrollToItem(c.messages.size) }
            }
        }
    }

    LazyColumn(
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        itemsIndexed(c.messages) { index, msg ->
            if (msg.role == "user") {
                UserBubble(msg.content, msg.files) { c.copy(msg.content, Str.get(R.string.copied)) }
            } else {
                AssistantMessage(c, msg, index == c.messages.lastIndex)
            }
        }
        item(key = "tail") { Spacer(Modifier.height(2.dp)) }
    }
}

@Composable
private fun UserBubble(text: String, files: List<String>, onCopy: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Surface(
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.13f),
            shape = RoundedCornerShape(18.dp, 18.dp, 6.dp, 18.dp),
            modifier = Modifier.widthIn(max = 540.dp).clickable(onClick = onCopy)
        ) {
            Column(Modifier.padding(horizontal = 15.dp, vertical = 11.dp)) {
                files.forEach { name ->
                    AttachChip(name)
                    Spacer(Modifier.height(6.dp))
                }
                Text(text, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

/** Small file pill; [onRemove] null renders it read-only (message bubbles). */
@Composable
private fun AttachChip(name: String, onRemove: (() -> Unit)? = null) {
    Row(
        Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(start = 8.dp, end = if (onRemove == null) 8.dp else 3.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painterResource(R.drawable.ic_tab_docs),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(12.dp)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            name,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 168.dp)
        )
        if (onRemove != null) {
            Box(
                Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.action_remove),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(11.dp)
                )
            }
        }
    }
}

/** DeepSeek-style fold for the model's reasoning, sitting above the answer. */
@Composable
private fun ThinkCard(msg: ChatMsg) {
    if (msg.reasoning.isBlank()) return
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable { msg.thinkOpen = !msg.thinkOpen },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painterResource(R.drawable.ic_ai_think),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    buildString {
                        append(if (msg.thinking) stringResource(R.string.thinking_in_progress) else stringResource(R.string.thinking_done))
                        if (!msg.thinking && msg.thinkSeconds > 0) append(Str.get(R.string.seconds_suffix, msg.thinkSeconds))
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    if (msg.thinkOpen) stringResource(R.string.action_collapse) else stringResource(R.string.action_expand),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
            }
            if (msg.thinkOpen) {
                Spacer(Modifier.height(7.dp))
                Text(
                    msg.reasoning.trim(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.9f)
                )
            }
        }
    }
}

/** The DeepSeek-style fold-out that lists the parts of a deep-think answer. */
@Composable
private fun PlanCard(msg: ChatMsg) {
    if (msg.steps.isEmpty() && msg.planTitle.isBlank()) return
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable { msg.planOpen = !msg.planOpen },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painterResource(R.drawable.ic_ai_think),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    buildString {
                        append(msg.planTitle.ifBlank { stringResource(R.string.plan_fallback_title) })
                        if (msg.planSeconds > 0) append(Str.get(R.string.seconds_suffix, msg.planSeconds))
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                if (msg.steps.isNotEmpty()) {
                    Text(
                        if (msg.planOpen) stringResource(R.string.action_collapse) else stringResource(R.string.action_expand),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                }
            }
            if (msg.planOpen && msg.steps.isNotEmpty()) {
                Spacer(Modifier.height(7.dp))
                msg.steps.forEach { st ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
                        Text(
                            when (st.status) {
                                2 -> "✓"
                                1 -> "●"
                                else -> "○"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = when (st.status) {
                                2 -> MaterialTheme.colorScheme.primary
                                1 -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            },
                            modifier = Modifier.width(18.dp)
                        )
                        Text(
                            st.title,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (st.status == 0) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AssistantMessage(c: AppController, msg: ChatMsg, isLast: Boolean) {
    Column(Modifier.fillMaxWidth()) {
        val name = msg.modelName.ifBlank { c.activeModelName.ifBlank { stringResource(R.string.local_model) } }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 7.dp)) {
            ModelAvatar(name)
            Spacer(Modifier.width(8.dp))
            Text(
                name,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (!msg.streaming && msg.avgSpeed > 0f) {
                Spacer(Modifier.width(8.dp))
                Text(
                    Str.get(R.string.avg_speed, oneDecimal(msg.avgSpeed)) +
                        if (msg.tokens > 0) Str.get(R.string.tokens_so_far, msg.tokens) else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                )
            }
            if (msg.streaming) {
                Spacer(Modifier.width(9.dp))
                if (msg.searching) {
                    Text(
                        msg.stage.ifBlank { stringResource(R.string.stage_searching) },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    TypingDots()
                }
            }
        }

        ThinkCard(msg)
        PlanCard(msg)

        if (msg.content.isBlank()) {
            Text(
                if (msg.streaming) stringResource(R.string.stage_thinking) else stringResource(R.string.no_output),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            MarkdownText(
                text = msg.content,
                modifier = Modifier.fillMaxWidth(),
                onCopy = { c.copy(it, Str.get(R.string.code_copied)) }
            )
        }

        if (msg.streaming && !msg.searching) {
            val live by produceState(0f, msg) {
                while (true) {
                    value = LlmEngine.liveSpeed()
                    delay(220)
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.generating),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (live > 0f) "${oneDecimal(live)} tok/s" else stringResource(R.string.stats_pending),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (msg.tokens > 0) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        Str.get(R.string.tokens_so_far, msg.tokens),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    stringResource(R.string.action_lock),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { c.enterLockScreen() }
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        if (msg.noResults && !msg.streaming) {
            Spacer(Modifier.height(5.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = null,
                    modifier = Modifier.size(13.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    stringResource(R.string.search_no_result),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
            }
        }

        if (msg.failed) {
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.generation_stopped),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error
            )
        }

        if (!msg.streaming && msg.content.isNotBlank()) {
            Row(Modifier.padding(top = 3.dp)) {
                TextAction(Str.get(R.string.action_copy)) { c.copy(msg.content, Str.get(R.string.copied)) }
                if (isLast) TextAction(stringResource(R.string.action_regenerate)) { c.regenerate() }
            }
        }

        if (msg.sources.isNotEmpty()) SourceList(msg.sources)
    }
}

@Composable
private fun SourceList(hits: List<SearchHit>) {
    val ctx = LocalContext.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            stringResource(R.string.sources_count, hits.size),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        hits.forEachIndexed { i, h ->
            Spacer(Modifier.height(7.dp))
            Row(
                Modifier.clickable {
                    runCatching {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(h.url)))
                    }
                }
            ) {
                Text(
                    "${i + 1}.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(7.dp))
                Column {
                    Text(
                        h.title,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        h.domain,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                }
            }
        }
    }
}

@Composable
private fun TextAction(text: String, onClick: () -> Unit) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp)
    )
}

/** Icon + tint picked from the model name, so different families are visually distinct. */
private data class ModelLook(val icon: Int, val tint: Color)

private fun lookFor(name: String): ModelLook {
    val n = name.lowercase()
    return when {
        n.contains("deepseek") || n.contains("r1") || n.contains("reason") ->
            ModelLook(R.drawable.ic_ai_think, Color(0xFF4C8DFF))
        n.contains("qwen") || n.contains("qwq") ->
            ModelLook(R.drawable.ic_ai_spark, Color(0xFF9B8CFF))
        n.contains("minicpm") ->
            ModelLook(R.drawable.ic_ai_cube, Color(0xFF35C08A))
        n.contains("gemma") || n.contains("llama") || n.contains("mistral") || n.contains("phi") ->
            ModelLook(R.drawable.ic_ai_chip, Color(0xFFE0913F))
        else -> ModelLook(R.drawable.ic_ai_spark, Color(0xFF8B93A1))
    }
}

@Composable
private fun ModelAvatar(name: String) {
    val look = remember(name) { lookFor(name) }
    Box(
        Modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(look.tint.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(look.icon),
            contentDescription = name,
            tint = look.tint,
            modifier = Modifier.size(14.dp)
        )
    }
}

private fun oneDecimal(v: Float): String = String.format("%.1f", v)

@Composable
private fun TypingDots() {
    val transition = rememberInfiniteTransition()
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1000, easing = LinearEasing), RepeatMode.Restart)
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { i ->
            val a = 0.25f + 0.75f * abs(sin((phase * 3.14159f) + i * 0.9f)).toFloat()
            Box(
                Modifier
                    .padding(horizontal = 1.5.dp)
                    .size(4.5.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = a))
            )
        }
    }
}

// -------------------------------------------------------------------- empty

@Composable
private fun ChatEmpty(c: AppController, onOpenModels: () -> Unit) {
    val samples = listOf(
        stringResource(R.string.suggest_1),
        stringResource(R.string.suggest_2),
        stringResource(R.string.suggest_3)
    )
    Column(
        Modifier.fillMaxSize().padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painterResource(R.drawable.ic_mikan),
            contentDescription = null,
            modifier = Modifier
                .size(68.dp)
                .clip(RoundedCornerShape(19.dp))
        )
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.chat_start_title), style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(6.dp))
        Text(
            if (c.modelReady) stringResource(R.string.chat_start_ready)
            else stringResource(R.string.chat_start_no_model),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(22.dp))
        samples.forEach { s ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = androidx.compose.foundation.BorderStroke(
                    1.dp, MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier
                    .padding(vertical = 4.dp)
                    .widthIn(max = 460.dp)
                    .clickable { c.send(s) }
            ) {
                Text(
                    s,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
                )
            }
        }
    }
}

@Composable
private fun ModelBanner(onOpenModels: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .fillMaxWidth()
            .clickable(onClick = onOpenModels)
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painterResource(R.drawable.ic_info),
                null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.model_sheet_title),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f)
            )
            Text(
                stringResource(R.string.action_pick),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

// -------------------------------------------------------------------- input

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InputBar(c: AppController) {
    var text by remember { mutableStateOf("") }
    val ctx = LocalContext.current
    var pendingStart by remember { mutableStateOf(false) }

    val micPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) c.toast(Str.get(R.string.voice_no_permission))
        else if (pendingStart) c.toast(Str.get(R.string.voice_permission_granted))
        pendingStart = false
    }

    // Recognised text lands here: either into the box for editing, or straight out if auto-send.
    LaunchedEffect(c.voiceResult) {
        val got = c.voiceResult
        if (got.isNotBlank()) {
            c.clearVoiceResult()
            if (c.voiceAutoSend && c.modelReady && !c.generating) c.send(got)
            else text = if (text.isBlank()) got else "$text $got"
        }
    }

    // Documents only for now; images need OCR/vision, which is not in yet.
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) c.attachFile(uri)
    }

    fun submit() {
        val body = text.trim()
        if (body.isEmpty() && c.attachments.isEmpty()) return
        if (!c.modelReady) {
            c.toast(Str.get(R.string.voice_need_model))
            return
        }
        if (c.generating) return
        text = ""
        c.send(body)
    }

    Column(
        Modifier
            .fillMaxWidth()
            .imePadding()
            .padding(start = 14.dp, end = 12.dp, top = 4.dp, bottom = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 2.dp, bottom = 6.dp)
        ) {
            ToggleChip(R.drawable.ic_link, Str.get(R.string.action_web), c.webSearch) { c.updateWebSearch(!c.webSearch) }
            Spacer(Modifier.width(8.dp))
            BigTaskChip(c)
        }

        if (c.voiceState != 0) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.error.copy(alpha = 0.14f))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        c.voiceHint.ifBlank { Str.get(R.string.voice_release) },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (c.voiceCancelArmed) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        Str.get(R.string.voice_cancel_hint),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (c.voiceCancelArmed) MaterialTheme.colorScheme.onError
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (c.attachments.isNotEmpty() || c.attaching) {
            FlowRow(
                Modifier.fillMaxWidth().padding(start = 2.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                c.attachments.forEach { a ->
                    AttachChip(a.name) { c.removeAttachment(a.name) }
                }
                if (c.attaching) AttachChip(Str.get(R.string.reading_file))
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(
                        if (c.attachments.isEmpty()) MaterialTheme.colorScheme.surfaceVariant
                        else MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                    )
                    .clickable { filePicker.launch(DOC_TYPES) },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painterResource(R.drawable.ic_tab_docs),
                    contentDescription = Str.get(R.string.action_attach),
                    tint = if (c.attachments.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(8.dp))
            if (c.voiceEnabled) {
                val granted = ContextCompat.checkSelfPermission(
                    ctx, Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                val recording = c.voiceState == 1
                val busy = c.voiceState == 2
                val threshold = with(androidx.compose.ui.platform.LocalDensity.current) {
                    56.dp.toPx()
                }
                Box(
                    Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                c.voiceCancelArmed -> MaterialTheme.colorScheme.error
                                recording -> MaterialTheme.colorScheme.error.copy(alpha = 0.18f)
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            }
                        )
                        .pointerInput(granted, busy) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                if (busy) return@awaitEachGesture
                                if (!granted) {
                                    pendingStart = true
                                    micPermission.launch(Manifest.permission.RECORD_AUDIO)
                                    return@awaitEachGesture
                                }
                                c.startHold()
                                var cancel = false
                                while (true) {
                                    val ev = awaitPointerEvent(PointerEventPass.Main)
                                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!ch.pressed) break
                                    cancel = (ch.position.y - down.position.y) < -threshold
                                    c.setCancelArmed(cancel)
                                }
                                c.endHold(cancel)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painterResource(R.drawable.ic_mic),
                        contentDescription = Str.get(R.string.voice_hold_to_talk),
                        tint = when {
                            c.voiceCancelArmed -> MaterialTheme.colorScheme.onError
                            recording -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(19.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
            }
            TextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier
                    .weight(1f)
                    .onPreviewKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown && e.key == Key.Enter && !e.isShiftPressed) {
                            submit()
                            true
                        } else false
                    },
                placeholder = {
                    Text(
                        Str.get(R.string.hint_input),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                textStyle = MaterialTheme.typography.bodyLarge,
                maxLines = 6,
                shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(
                    imeAction = ImeAction.Send,
                    capitalization = KeyboardCapitalization.Sentences
                ),
                keyboardActions = KeyboardActions(onSend = { submit() }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                    cursorColor = MaterialTheme.colorScheme.primary
                )
            )
            Spacer(Modifier.width(10.dp))
            val canSend = (text.isNotBlank() || c.attachments.isNotEmpty()) && !c.generating
            Box(
                Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            c.generating -> MaterialTheme.colorScheme.secondary
                            canSend -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        }
                    )
                    .clickable {
                        if (c.generating) c.stopGenerating() else submit()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painterResource(if (c.generating) R.drawable.ic_stop else R.drawable.ic_send),
                    contentDescription = if (c.generating) Str.get(R.string.action_stop) else Str.get(R.string.action_send),
                    tint = when {
                        c.generating -> MaterialTheme.colorScheme.onSecondary
                        canSend -> MaterialTheme.colorScheme.onPrimary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(19.dp)
                )
            }
        }
        Text(
            if (c.voiceHint.isNotBlank()) c.voiceHint else Str.get(R.string.local_only_hint),
            style = MaterialTheme.typography.labelMedium,
            color = if (c.voiceHint.isNotBlank()) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            maxLines = 1,
            modifier = Modifier.padding(start = 6.dp, top = 5.dp)
        )
    }
}

// ------------------------------------------------------------------ history

@Composable
fun HistoryPane(
    c: AppController,
    modifier: Modifier = Modifier,
    onPick: (() -> Unit)? = null
) {
    Column(modifier.padding(horizontal = 10.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 6.dp, end = 2.dp, top = 10.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.chat_history), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            IconAction(R.drawable.ic_add, stringResource(R.string.action_new_chat)) {
                c.newConversation()
                onPick?.invoke()
            }
        }
        if (c.history.isEmpty()) {
            Text(
                stringResource(R.string.history_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp, top = 8.dp)
            )
        } else {
            LazyColumn(Modifier.weight(1f)) {
                itemsIndexed(c.history) { _, conv: Conversation ->
                    HistoryRow(c, conv, conv.id == c.currentId) {
                        c.openConversation(conv)
                        onPick?.invoke()
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryRow(c: AppController, conv: Conversation, active: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f) else Color.Transparent
            )
            .clickable(onClick = onClick)
            .padding(start = 10.dp, end = 4.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                conv.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
            Text(
                timeAgo(conv.updatedAt) + " · " + conv.messages.size + stringResource(R.string.count_messages_short),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconAction(R.drawable.ic_delete, stringResource(R.string.action_delete)) { c.deleteConversation(conv.id) }
    }
}

fun timeAgo(ms: Long): String {
    val diff = System.currentTimeMillis() - ms
    return when {
        diff < 60_000 -> Str.get(R.string.time_now)
        diff < 3_600_000 -> Str.get(R.string.time_minutes_ago, diff / 60_000)
        diff < 86_400_000 -> Str.get(R.string.time_hours_ago, diff / 3_600_000)
        diff < 7 * 86_400_000L -> Str.get(R.string.time_days_ago, diff / 86_400_000)
        else -> {
            val d = java.util.Date(ms)
            val f = java.text.SimpleDateFormat("MM-dd", java.util.Locale.getDefault())
            f.format(d)
        }
    }
}

/**
 * Deep-think switch with a small triangle on its right edge: tapping the label toggles the mode,
 * tapping the triangle picks how many steps this one run may use (the default lives in settings).
 */
@Composable
private fun BigTaskChip(c: AppController) {
    var menu by remember { mutableStateOf(false) }
    val on = c.bigTask
    val steps = if (c.bigTaskStepsOnce > 0) c.bigTaskStepsOnce else c.bigTaskSteps
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                else MaterialTheme.colorScheme.surfaceVariant
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier
                .clickable { c.updateBigTask(!on) }
                .padding(start = 10.dp, end = 3.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painterResource(R.drawable.ic_ai_think),
                contentDescription = stringResource(R.string.deep_think),
                tint = if (on) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(13.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                if (on) stringResource(R.string.deep_think_steps, steps) else stringResource(R.string.deep_think),
                style = MaterialTheme.typography.labelMedium,
                color = if (on) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Box {
            Box(
                Modifier
                    .clickable { menu = true }
                    .padding(start = 1.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)
            ) {
                Text(
                    "▾",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (on) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                (2..6).forEach { n ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(R.string.steps_count, n) + if (n == c.bigTaskSteps) stringResource(R.string.default_marker) else "",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        },
                        onClick = {
                            c.pickBigTaskStepsOnce(n)
                            if (!c.bigTask) c.updateBigTask(true)
                            menu = false
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ToggleChip(icon: Int, label: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                else MaterialTheme.colorScheme.surfaceVariant
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(icon),
                contentDescription = label,
                tint = if (on) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(13.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = if (on) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private val DOC_TYPES = arrayOf(
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/msword",
    "text/plain",
    "text/markdown",
    "text/*",
    "application/pdf"
)
