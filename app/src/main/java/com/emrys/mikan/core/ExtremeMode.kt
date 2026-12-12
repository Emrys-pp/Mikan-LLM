package com.emrys.mikan.core

import com.emrys.mikan.Str

import com.emrys.mikan.R

import android.app.ActivityManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build

/**
 * Extreme mode: free memory by stopping other apps before a long generation.
 *
 * Uses Shizuku (ADB-level shell), so no root is needed. Two ways to stop an app:
 *  - force-stop: it can be started again by the system, notifications keep working after restart;
 *  - disable-user: it really cannot come back, so every package touched this way is restored when
 *    the run finishes (and on the next app launch, in case the process died mid-run).
 */
object ExtremeMode {

    const val REQ_CODE = 4213
    const val METHOD_FORCE_STOP = 0
    const val METHOD_DISABLE = 1

    private const val PREFS_RESTORE = "mikan_extreme_restore"

    fun isBinderAlive(): Boolean = com.emrys.mikan.core.adb.AdbShell.connected()

    fun hasPermission(): Boolean = isBinderAlive()

    /** True when the wireless-debugging shell link is up. */
    fun ready(): Boolean = com.emrys.mikan.core.adb.AdbShell.connected()

    /**
     * Round-trips a trivial command through the shell channel. A stale Shizuku grant makes
     * `checkSelfPermission` report GRANTED while the service never actually starts, so this is the
     * only honest check of whether extreme mode can work.
     */
    fun probe(context: Context): String {
        if (!com.emrys.mikan.core.adb.AdbShell.connected()) {
            com.emrys.mikan.core.adb.AdbShell.connectAuto(context, 5_000)
        }
        if (!ready()) return Str.get(R.string.adb_not_connected)
        val out = ShellBridge.output(context, "echo mikan-ok", waitMs = 6000).trim()
        return out.ifBlank { Str.get(R.string.shell_no_output) }
    }

    /** Packages that are never touched: the app itself, launchers, IMEs, dialer, and system apps. */
    fun protectedPackages(context: Context, whitelist: Set<String>): Set<String> {
        val pm = context.packageManager
        val out = HashSet<String>(whitelist)
        out.add(context.packageName)
        runCatching {
            val launcher = android.content.Intent(android.content.Intent.ACTION_MAIN)
                .addCategory(android.content.Intent.CATEGORY_HOME)
            pm.queryIntentActivities(launcher, 0).forEach { out.add(it.activityInfo.packageName) }
        }
        val ime = runCatching {
            android.provider.Settings.Secure.getString(
                context.contentResolver, android.provider.Settings.Secure.DEFAULT_INPUT_METHOD
            )
        }.getOrNull()
        if (!ime.isNullOrBlank()) out.add(ime.substringBefore('/'))
        out.add("com.android.dialer")
        out.add("com.android.phone")
        out.add("com.android.server.telecom")
        out.add("com.google.android.dialer")
        return out
    }

    /** One row in the per-app list: what it is and whether the user may touch it. */
    data class AppEntry(
        val pkg: String,
        val label: String,
        /** Preinstalled app. Off by default, so turning it on is deliberately opt-in. */
        val system: Boolean,
        /** Launcher, input method, dialer, this app: never stopped, switch shown disabled. */
        val locked: Boolean
    )

    /**
     * Every package installed on the device, launcher icon or not, so nothing is silently missing
     * from the list. Only this app is locked: stopping it would kill the session doing the stopping.
     */
    fun allApps(context: Context): List<AppEntry> {
        val pm = context.packageManager
        val out = ArrayList<AppEntry>()
        runCatching { pm.getInstalledApplications(PackageManager.GET_META_DATA) }
            .getOrDefault(emptyList())
            .forEach { ai ->
                if (!ai.enabled) return@forEach
                val system = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                    (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                out.add(
                    AppEntry(
                        pkg = ai.packageName,
                        label = runCatching { pm.getApplicationLabel(ai).toString() }
                            .getOrDefault(ai.packageName),
                        system = system,
                        locked = ai.packageName == context.packageName
                    )
                )
            }
        return out.sortedWith(
            compareBy({ it.locked }, { it.system }, { it.label.lowercase() })
        )
    }

    /**
     * Resolution order: the hard-protected apps always lose, then an explicit user choice, then the
     * default (user apps managed, preinstalled apps left alone).
     */
    fun managed(entry: AppEntry, on: Set<String>, off: Set<String>): Boolean = when {
        entry.locked -> false
        entry.pkg in off -> false
        entry.pkg in on -> true
        else -> !entry.system
    }

    /** Packages extreme mode will stop for this run. */
    fun candidates(context: Context, on: Set<String>, off: Set<String>): List<String> =
        allApps(context).filter { managed(it, on, off) }.map { it.pkg }

    /** Human-readable result of the last memory probe, shown in the dialog when it comes back empty. */
    @Volatile var memDiag: String = ""

    @Volatile private var memStamp = 0L
    @Volatile private var memMap: Map<String, Long> = emptyMap()

    /**
     * Per-package memory in KB. `dumpsys meminfo` is the only source that reports other apps'
     * PSS without root (the shell uid gets the DUMP permission, and /proc hides other uids'
     * counters), so it is tried first; `ps` is kept as a fallback for ROMs that limit dumpsys.
     * Sub-processes (`pkg:push`) are folded into their parent. Cached for 20 s.
     */
    fun memoryByPackage(context: Context, force: Boolean = false): Map<String, Long> {
        val now = System.currentTimeMillis()
        if (!force && memMap.isNotEmpty() && now - memStamp < 20_000) return memMap
        if (!ready()) {
            memDiag = Str.get(R.string.shell_diag_no_channel)
            return memMap
        }
        val log = StringBuilder()
        if (com.emrys.mikan.core.adb.AdbShell.connected()) {
            log.append(Str.get(R.string.log_connected)).append(com.emrys.mikan.core.adb.AdbShell.address())
        } else {
            log.append(Str.get(R.string.log_not_connected)).append(ShellBridge.lastBindError.ifBlank { Str.get(R.string.log_not_tried) })
        }
        log.append("; ")
        var out = emptyMap<String, Long>()
        for (cmd in listOf("dumpsys meminfo", "dumpsys meminfo -a", "ps -A -o RSS,NAME")) {
            val raw = ShellBridge.output(context, cmd, waitMs = 12_000)
            val parsed = if (cmd.startsWith("ps")) parsePs(raw) else parseDumpsys(raw)
            log.append(cmd).append(" -> ").append(raw.length).append("B/").append(parsed.size).append(Str.get(R.string.log_items))
            if (parsed.isNotEmpty()) {
                out = parsed
                break
            }
            if (raw.startsWith("!ERR")) log.append(raw.take(60)).append("; ")
        }
        memDiag = log.toString()
        if (out.isEmpty()) return memMap
        memMap = out
        memStamp = now
        return out
    }

    /**
     * Reads the "Total PSS by process" table: rows look like
     * `      185,632K: com.android.systemui (pid 1234)`.
     */
    private fun parseDumpsys(text: String): Map<String, Long> {
        if (text.isBlank()) return emptyMap()
        val out = HashMap<String, Long>()
        val row = Regex("([0-9,]+)K:[ ]+(\\S+)")
        var inSection = false
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("Total PSS by process") || line.startsWith("Total RSS by process")) {
                inSection = true
                continue
            }
            if (!inSection) continue
            if (line.isEmpty() || line.startsWith("Total ") || line.startsWith("App Summary")) {
                inSection = false
                continue
            }
            val m = row.find(line) ?: continue
            val kb = m.groupValues[1].replace(",", "").toLongOrNull() ?: continue
            val pkg = m.groupValues[2].substringBefore(':')
            if (pkg.isEmpty() || pkg.startsWith("pid")) continue
            out[pkg] = (out[pkg] ?: 0L) + kb
        }
        return out
    }

    /** Folds `<rss_kb> <process name>` rows into one figure per package. */
    private fun parsePs(text: String): Map<String, Long> {
        if (text.isBlank()) return emptyMap()
        val out = HashMap<String, Long>()
        text.lineSequence().drop(1).forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty()) return@forEach
            val parts = line.split(Regex("\\s+"), limit = 2)
            if (parts.size < 2) return@forEach
            val kb = parts[0].toLongOrNull() ?: return@forEach
            if (kb <= 0L) return@forEach
            val pkg = parts[1].substringBefore(':')
            if (pkg.isEmpty()) return@forEach
            out[pkg] = (out[pkg] ?: 0L) + kb
        }
        return out
    }

    private fun availableMb(context: Context): Long {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return info.availMem / (1024L * 1024L)
    }

    data class Freed(val stopped: Int, val freedMb: Long)

    /**
     * Stops every candidate except [whitelist]. Returns how many apps were stopped and how much
     * free memory the system reported afterwards.
     */
    fun release(context: Context, on: Set<String>, off: Set<String>, useDisable: Boolean): Freed {
        ctx = context
        ShellBridge.bind(context)
        val before = availableMb(context)
        val targets = candidates(context, on, off)
        var stopped = 0
        val disabled = ArrayList<String>()
        targets.forEach { pkg ->
            val ok = if (useDisable) {
                shell("pm disable-user --user 0 $pkg").also { if (it) disabled.add(pkg) }
            } else {
                shell("am force-stop $pkg")
            }
            if (ok) stopped++
        }
        if (disabled.isNotEmpty()) {
            context.getSharedPreferences(PREFS_RESTORE, Context.MODE_PRIVATE).edit()
                .putStringSet("packages", disabled.toSet()).apply()
        }
        Thread.sleep(500)
        val after = availableMb(context)
        return Freed(stopped, (after - before).coerceAtLeast(0))
    }

    /** Re-enables everything disabled by an earlier run. Safe to call at every launch. */
    fun restore(context: Context) {
        ctx = context
        val sp = context.getSharedPreferences(PREFS_RESTORE, Context.MODE_PRIVATE)
        val pending = sp.getStringSet("packages", emptySet()).orEmpty()
        if (pending.isEmpty()) return
        if (!ready()) return
        pending.forEach { shell("pm enable --user 0 $it") }
        sp.edit().putStringSet("packages", emptySet()).apply()
    }

    /** Restores only the packages touched in this run (used when a generation finishes). */
    fun restore(context: Context, packages: Collection<String>) {
        if (packages.isEmpty() || !ready()) return
        ctx = context
        packages.forEach { shell("pm enable --user 0 $it") }
        runCatching {
            val sp = context.getSharedPreferences(PREFS_RESTORE, Context.MODE_PRIVATE)
            val left = sp.getStringSet("packages", emptySet()).orEmpty() - packages.toSet()
            sp.edit().putStringSet("packages", left).apply()
        }
    }

    /** Packages disabled by this process, so the caller can re-enable just those. */
    fun lastDisabled(context: Context): Set<String> =
        context.getSharedPreferences(PREFS_RESTORE, Context.MODE_PRIVATE)
            .getStringSet("packages", emptySet()).orEmpty()

    private var ctx: Context? = null

    private fun shell(cmd: String): Boolean {
        val c = ctx ?: return false
        return ShellBridge.run(c, cmd) == 0
    }

    /** Android 9+ only; informational for the settings panel. */
    fun apiLevel(): Int = Build.VERSION.SDK_INT
}