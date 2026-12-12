package com.emrys.mikan.ui

import com.emrys.mikan.R
import com.emrys.mikan.Str

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File

private data class CpuSample(val idle: Long, val total: Long)

private fun readCpuStat(): CpuSample? = try {
    val line = File("/proc/stat").bufferedReader().use { it.readLine() } ?: ""
    // "cpu  user nice system idle iowait irq softirq steal ..." – the first eight fields
    // already account for guest time, so summing beyond them would double count.
    val nums = line.trim().split(Regex("\\s+")).drop(1).take(8).mapNotNull { it.toLongOrNull() }
    if (nums.size < 4) null
    else CpuSample(idle = nums[3] + (nums.getOrNull(4) ?: 0L), total = nums.sum())
} catch (e: Exception) {
    null
}

/** loadavg is world-readable even on ROMs that restrict /proc/stat for third-party apps. */
private fun readLoadPercent(): Int? = try {
    val line = File("/proc/loadavg").bufferedReader().use { it.readLine() } ?: ""
    val load = line.trim().split(Regex("\\s+")).firstOrNull()?.toFloatOrNull() ?: return null
    val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
    ((load / cores) * 100f).toInt().coerceIn(0, 100)
} catch (e: Exception) {
    null
}

/** Returns (availableKb, totalKb) from /proc/meminfo, or null when it cannot be read. */
private fun readMem(): Pair<Long, Long>? = try {
    var total = -1L
    var available = -1L
    val reader: BufferedReader = File("/proc/meminfo").bufferedReader()
    reader.use { r ->
        while (true) {
            val line = r.readLine() ?: break
            if (line.startsWith("MemTotal:")) {
                total = line.filter { it.isDigit() }.toLongOrNull() ?: -1L
            } else if (line.startsWith("MemAvailable:")) {
                available = line.filter { it.isDigit() }.toLongOrNull() ?: -1L
            }
            if (total > 0 && available >= 0) break
        }
    }
    if (total > 0 && available >= 0) available to total else null
} catch (e: Exception) {
    null
}

/**
 * Live CPU / memory readout for the chat header.
 *
 * CPU first tries the two-snapshot delta on /proc/stat; some HyperOS builds deny that file to
 * third-party apps (which is why the first version always showed "CPU --"), so it falls back to
 * /proc/loadavg, then simply omits CPU instead of printing a misleading dash.
 */
@Composable
fun SystemStatsLine(modifier: Modifier = Modifier) {
    val text by produceState(initialValue = stringResource(R.string.mem_empty), Unit) {
        var prev = withContext(Dispatchers.IO) { readCpuStat() }
        while (true) {
            delay(2000)
            val now = withContext(Dispatchers.IO) { readCpuStat() }
            val mem = withContext(Dispatchers.IO) { readMem() }
            var cpu: Int? = null
            if (prev != null && now != null && now.total > prev.total) {
                val totalDelta = now.total - prev.total
                val idleDelta = (now.idle - prev.idle).coerceAtLeast(0L)
                cpu = (((totalDelta - idleDelta) * 100f) / totalDelta).toInt().coerceIn(0, 100)
            }
            if (now != null) {
                prev = now
            } else if (cpu == null) {
                cpu = withContext(Dispatchers.IO) { readLoadPercent() }
            }
            value = buildString {
                if (cpu != null) append("CPU $cpu% · ")
                if (mem != null) {
                    val usedGb = (mem.second - mem.first) / 1024f / 1024f
                    val totalGb = mem.second / 1024f / 1024f
                    append("%.1f/%.1fG".format(usedGb, totalGb))
                } else {
                    append(Str.get(R.string.mem_empty))
                }
            }
        }
    }
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        fontSize = 11.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}
