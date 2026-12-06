package com.emrys.mikan.data

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class InstalledModel(
    val name: String,
    val file: File,
    val sizeBytes: Long,
    val builtinId: String?,
    val params: String,
    val quant: String?
)

data class CustomModel(val name: String, val url: String, val fileName: String)

data class HfRepo(val id: String, val downloads: Int, val likes: Int)

data class HfFile(val name: String, val sizeBytes: Long)

class ModelStore(private val context: Context, private val prefs: Prefs) {

    val dir: File get() = File(context.filesDir, "models").apply { mkdirs() }

    fun fileFor(fileName: String): File = File(dir, fileName)

    // ---------------------------------------------------------------- installed

    fun installed(): List<InstalledModel> {
        val customs = loadCustoms().associateBy { it.fileName }
        return dir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".gguf", true) }
            ?.sortedByDescending { it.lastModified() }
            ?.map { f ->
                val builtin = ModelCatalog.byFileName(f.name)
                InstalledModel(
                    name = builtin?.name ?: customs[f.name]?.name ?: prettifyName(f.nameWithoutExtension),
                    file = f,
                    sizeBytes = f.length(),
                    builtinId = builtin?.id,
                    params = builtin?.params ?: ModelCatalog.guessParams(f.name),
                    quant = ModelCatalog.guessQuant(f.name)
                )
            } ?: emptyList()
    }

    private fun prettifyName(raw: String): String =
        raw.replace('-', ' ').replace('_', ' ').trim().replaceFirstChar { it.uppercase() }

    fun isInstalled(fileName: String): Boolean =
        fileFor(fileName).let { it.exists() && it.length() > 0 }

    // ---------------------------------------------------------------- download

    @Throws(IOException::class)
    fun download(
        url: String,
        dest: File,
        onProgress: (Long, Long) -> Unit,
        isCancelled: () -> Boolean
    ) {
        val tmp = File(dest.parentFile, dest.name + ".part")
        var existing = if (tmp.exists()) tmp.length() else 0L

        val conn = open(url)
        if (existing > 0) conn.setRequestProperty("Range", "bytes=$existing-")
        conn.connect()

        val code = conn.responseCode
        if (code == 416) {
            conn.disconnect()
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) throw IOException("rename failed")
            onProgress(dest.length(), dest.length())
            return
        }
        if (code !in 200..299) {
            conn.disconnect()
            throw IOException("HTTP $code")
        }
        if (existing > 0 && code == 200) {
            existing = 0
            tmp.delete()
        }

        val bodyLen = conn.contentLengthLong
        val total = if (code == 206 && bodyLen >= 0) existing + bodyLen else bodyLen
        var done = existing

        RandomAccessFile(tmp, "rw").use { raf ->
            raf.setLength(existing)
            raf.seek(existing)
            conn.inputStream.use { input ->
                val buf = ByteArray(256 * 1024)
                while (true) {
                    if (isCancelled()) throw IOException("cancelled")
                    val n = input.read(buf)
                    if (n < 0) break
                    raf.write(buf, 0, n)
                    done += n
                    onProgress(done, if (total > 0) total else done)
                }
            }
        }
        conn.disconnect()

        if (total > 0 && done < total) throw IOException("incomplete download")
        if (dest.exists()) dest.delete()
        if (!tmp.renameTo(dest)) throw IOException("rename failed")
    }

    private fun open(url: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 20_000
        c.readTimeout = 60_000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "Mikan/1.0 (Android)")
        return c
    }

    // ---------------------------------------------------------------- import

    @Throws(IOException::class)
    fun importUri(uri: Uri): File {
        val name = queryDisplayName(uri) ?: "imported-${System.currentTimeMillis()}.gguf"
        val safe = name.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        val target = fileFor(safe)
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(target).use { out -> input.copyTo(out) }
        } ?: throw IOException("cannot open file")
        return target
    }

    fun delete(file: File) {
        if (file.exists()) file.delete()
        File(file.parentFile, file.name + ".part").delete()
        removeCustom(file.name)
    }

    // ---------------------------------------------------------------- custom

    fun loadCustoms(): List<CustomModel> {
        val raw = prefs.customModels
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                CustomModel(o.getString("name"), o.getString("url"), o.getString("file"))
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun addCustom(name: String, url: String, fileName: String) {
        val list = loadCustoms().filterNot { it.fileName == fileName }.toMutableList()
        list.add(CustomModel(name, url, fileName))
        persistCustoms(list)
    }

    fun removeCustom(fileName: String) {
        persistCustoms(loadCustoms().filterNot { it.fileName == fileName })
    }

    private fun persistCustoms(list: List<CustomModel>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("name", it.name).put("url", it.url).put("file", it.fileName))
        }
        prefs.customModels = arr.toString()
    }

    // ---------------------------------------------------------------- huggingface

    /** Mirror actually used for search, file listing and downloads. */
    val hfBase: String
        get() = when (prefs.hfSource) {
            1 -> ModelCatalog.MIRROR
            2 -> ModelCatalog.OFFICIAL
            3 -> prefs.hfCustomBase.trim().trimEnd('/').ifBlank { ModelCatalog.MIRROR }
            else -> prefs.hfAutoBase.ifBlank { ModelCatalog.MIRROR }
        }

    private val apiBase: String get() = hfBase

    /**
     * Rewrites a built-in download URL (they are stored against hf-mirror.com) onto the
     * currently selected base, so switching sources affects the recommended list too.
     */
    fun rewrite(url: String): String {
        val base = hfBase
        return when {
            url.startsWith(ModelCatalog.MIRROR) -> base + url.removePrefix(ModelCatalog.MIRROR)
            url.startsWith(ModelCatalog.OFFICIAL) -> base + url.removePrefix(ModelCatalog.OFFICIAL)
            else -> url
        }
    }

    private fun fetchText(url: String, timeoutMs: Int): String? = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = timeoutMs
        c.readTimeout = timeoutMs
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "Mikan/1.0 (Android)")
        c.connect()
        if (c.responseCode !in 200..299) null
        else c.inputStream.bufferedReader().use { it.readText() }
    } catch (e: Exception) {
        null
    }

    /**
     * Picks a source from the device's public IP: mainland China / HK / MO go to hf-mirror,
     * everything else to huggingface.co. When the geo lookup is unreachable we fall back to a
     * reachability probe, and finally to the mirror (this app's main audience).
     */
    fun detectBestBase(): String {
        val country = fetchText("https://ipapi.co/country/", 2500)
            ?.trim()?.uppercase()?.takeIf { it.length in 2..3 }
        if (country != null) {
            return if (country == "CN" || country == "HK" || country == "MO") {
                ModelCatalog.MIRROR
            } else {
                ModelCatalog.OFFICIAL
            }
        }
        val officialOk = fetchText("https://huggingface.co/api/models?limit=1", 3000) != null
        return if (officialOk) ModelCatalog.OFFICIAL else ModelCatalog.MIRROR
    }

    private fun getJson(url: String): String {
        val c = open(url)
        c.setRequestProperty("Accept", "application/json")
        c.connect()
        try {
            if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    fun searchRepos(query: String, ggufOnly: Boolean = true): List<HfRepo> {
        val q = URLEncoder.encode(query, "UTF-8")
        val filter = if (ggufOnly) "&filter=gguf" else ""
        val url = "$apiBase/api/models?search=$q$filter&sort=downloads&direction=-1&limit=25"
        val arr = JSONArray(getJson(url))
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id")
            if (id.isBlank()) return@mapNotNull null
            HfRepo(id, o.optInt("downloads"), o.optInt("likes"))
        }
    }

    fun listRepoFiles(repoId: String): List<HfFile> {
        val url = "$apiBase/api/models/$repoId?blobs=true"
        val root = JSONObject(getJson(url))
        val siblings = root.optJSONArray("siblings") ?: JSONArray()
        val out = ArrayList<HfFile>()
        for (i in 0 until siblings.length()) {
            val o = siblings.optJSONObject(i) ?: continue
            val name = o.optString("rfilename")
            if (!name.endsWith(".gguf", true)) continue
            // sharded files cannot be loaded by the single-file loader
            if (Regex("""-\d{5}-of-\d{5}\.gguf$""").containsMatchIn(name)) continue
            out.add(HfFile(name, o.optLong("size", 0L)))
        }
        return out.sortedBy { it.name }
    }

    fun downloadUrl(repoId: String, fileName: String): String =
        "$apiBase/$repoId/resolve/main/$fileName"

    // ---------------------------------------------------------------- misc

    private fun queryDisplayName(uri: Uri): String? = try {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
        }
    } catch (e: Exception) {
        null
    }
}
