package com.emrys.mikan.ui

import com.emrys.mikan.Str

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import android.app.Activity
import android.widget.Toast
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.foundation.layout.fillMaxHeight as fillMaxHeightAlias
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.emrys.mikan.R
import androidx.compose.ui.res.stringResource
import com.emrys.mikan.ui.theme.LocalLlmTheme

private data class Tab(val icon: Int, val label: String)

private val TABS = listOf(
    Tab(R.drawable.ic_tab_chat, Str.get(R.string.conversation)),
    Tab(R.drawable.ic_tab_models, Str.get(R.string.model)),
    Tab(R.drawable.ic_tab_api, Str.get(R.string.tab_api)),
    Tab(R.drawable.ic_tab_settings, Str.get(R.string.tab_settings))
)

@Composable
fun AppRoot(c: AppController) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (c.themeMode) {
        1 -> false
        2 -> true
        else -> systemDark
    }

    LocalLlmTheme(dark) {
        val window = (LocalContext.current as? Activity)?.window
        LaunchedEffect(c.secureScreen) {
            window?.let {
                if (c.secureScreen) it.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                else it.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
        val activity = LocalContext.current as? Activity
        var lastBackAt by remember { mutableStateOf(0L) }
        BackHandler(enabled = !c.lockScreen && !c.showBatteryPrompt) {
            val now = System.currentTimeMillis()
            if (now - lastBackAt < 2000) {
                activity?.finish()
            } else {
                lastBackAt = now
                Toast.makeText(activity, Str.get(R.string.back_exit_prompt), Toast.LENGTH_SHORT).show()
            }
        }
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            BoxWithConstraints {
                val wide = maxWidth >= 840.dp
                val sideHistory = maxWidth >= 1120.dp
                if (wide) {
                    Row(Modifier.fillMaxSize()) {
                        SideRail(c)
                        Content(c, sideHistory)
                    }
                } else {
                    Column(Modifier.fillMaxSize()) {
                        Box(Modifier.weight(1f)) { Content(c, false) }
                        BottomBar(c)
                    }
                }
            }

            if (c.lockScreen) {
                LockScreenPage(c)
            }

            if (c.showBatteryPrompt) {
                AlertDialog(
                    onDismissRequest = { c.dismissBatteryPrompt() },
                    title = { Text(stringResource(R.string.battery_prompt_title)) },
                    text = {
                        Text(
                            stringResource(R.string.battery_prompt_text_1) +
                                stringResource(R.string.battery_prompt_text_2)
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            c.dismissBatteryPrompt()
                            c.openBatterySettings()
                        }) { Text(stringResource(R.string.action_open_settings)) }
                    },
                    dismissButton = {
                        TextButton(onClick = { c.dismissBatteryPrompt() }) { Text(stringResource(R.string.action_later)) }
                    }
                )
            }
        }
    }
}

@Composable
private fun Content(c: AppController, sideHistory: Boolean) {
    Box(Modifier.fillMaxSize().statusBarsPadding()) {
        when (c.tab) {
            0 -> ChatScreen(c, sideHistory) { c.tab = 1 }
            1 -> ModelsScreen(c)
            2 -> ApiScreen(c)
            else -> SettingsScreen(c)
        }
    }
}

// ---------------------------------------------------------------- wide rail

@Composable
private fun SideRail(c: AppController) {
    Column(
        Modifier
            .width(96.dp)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
            .padding(vertical = 14.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painterResource(R.drawable.ic_mikan),
            contentDescription = "Mikan",
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(11.dp))
        )
        Spacer(Modifier.height(22.dp))
        TABS.forEachIndexed { index, tab ->
            RailItem(tab, c.tab == index) { c.tab = index }
            Spacer(Modifier.height(6.dp))
        }
        Spacer(Modifier.weight(1f))
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(
                    if (c.modelReady) MaterialTheme.colorScheme.secondary
                    else MaterialTheme.colorScheme.outline
                )
        )
    }
}

@Composable
private fun RailItem(tab: Tab, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent
            )
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            painterResource(tab.icon),
            contentDescription = tab.label,
            tint = if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(21.dp)
        )
        Spacer(Modifier.height(5.dp))
        Text(
            tab.label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// -------------------------------------------------------------- bottom bar

@Composable
private fun BottomBar(c: AppController) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .navigationBarsPadding()
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant)
        )
        Row(
            Modifier.fillMaxWidth().height(60.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TABS.forEachIndexed { index, tab ->
                val selected = c.tab == index
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable { c.tab = index },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        painterResource(tab.icon),
                        contentDescription = tab.label,
                        tint = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp)
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        tab.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * Lock screen page: the screen goes almost entirely black while the model works, and only the
 * clock, the token counter and the current step stay visible. Tap anywhere to go back.
 */
@Composable
private fun LockScreenPage(c: AppController) {
    BackHandler { c.exitLockScreen() }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(1000) } }

    val clock = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(now))
    val date = java.text.SimpleDateFormat(stringResource(R.string.date_pattern), java.util.Locale.getDefault()).format(java.util.Date(now))

    val reply = c.activeReply
    val live by androidx.compose.runtime.produceState(0f, reply) {
        while (true) {
            value = com.emrys.mikan.core.LlmEngine.liveSpeed()
            kotlinx.coroutines.delay(300)
        }
    }
    val stepText = reply?.let { r ->
        val running = r.steps.firstOrNull { it.status == 1 }?.title.orEmpty()
        buildString {
            append(r.planTitle)
            if (running.isNotBlank()) {
                if (isNotEmpty()) append(" · ")
                append(running)
            }
        }
    }.orEmpty()

    val view = LocalView.current
    DisposableEffect(Unit) {
        val w = (view.context as? Activity)?.window
        w?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        w?.let {
            val ctrl = WindowCompat.getInsetsController(it, view)
            ctrl.isAppearanceLightStatusBars = false
        }
        onDispose { w?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable { c.exitLockScreen() }
    ) {
        Column(
            Modifier
                .align(Alignment.Center)
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                clock,
                color = Color(0xFFE8E8E8),
                fontSize = 64.sp,
                fontWeight = FontWeight.Light
            )
            Spacer(Modifier.height(6.dp))
            Text(date, color = Color(0xFF6B6B6B), fontSize = 14.sp)

            Spacer(Modifier.height(44.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    (reply?.tokens ?: 0).toString(),
                    color = Color(0xFF8FB4FF),
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Light
                )
                Spacer(Modifier.width(8.dp))
                Text("tok", color = Color(0xFF5A5A5A), fontSize = 15.sp, modifier = Modifier.padding(bottom = 6.dp))
                if (live > 0f) {
                    Spacer(Modifier.width(14.dp))
                    Text(
                        "%.1f tok/s".format(live),
                        color = Color(0xFF5A5A5A),
                        fontSize = 15.sp,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }
            }
            if (stepText.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(stepText, color = Color(0xFF7A7A7A), fontSize = 13.sp, textAlign = TextAlign.Center)
            }
        }

        Text(
            stringResource(R.string.tap_to_go_back),
            color = Color(0xFF3A3A3A),
            fontSize = 12.sp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 40.dp)
        )
    }
}
