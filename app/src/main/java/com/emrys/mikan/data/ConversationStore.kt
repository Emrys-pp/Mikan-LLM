package com.emrys.mikan.data

import com.emrys.mikan.Str

import com.emrys.mikan.R

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class StoredMessage(
    val role: String,
    val content: String,
    /** Model that produced this reply, plus the numbers shown next to it in the bubble header.
     *  Persisted so a reopened conversation still shows "qwen2.5-3b · 21 tok/s · 380 tok". */
    val modelName: String = "",
    val tokens: Int = 0,
    val avgSpeed: Float = 0f,
    val seconds: Float = 0f,
    val sources: List<SearchHit> = emptyList(),
    /** Names of the files attached to this message. */
    val files: List<String> = emptyList(),
    /** Reasoning a thinking model showed before the answer, kept so a reopened chat still has it. */
    val reasoning: String = "",
    val thinkSeconds: Int = 0
)

data class Conversation(
    val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val messages: List<StoredMessage>,
    /** Fallback for messages saved by versions that did not record a model name. */
    val modelName: String = ""
) {
    companion object {
        fun new(): Conversation {
            val now = System.currentTimeMillis()
            return Conversation(UUID.randomUUID().toString(), Str.get(R.string.new_chat), now, now, emptyList())
        }
    }
}

class ConversationStore(private val context: Context) {

    private val dir: File get() = File(context.filesDir, "conversations").apply { mkdirs() }

    private fun fileOf(id: String) = File(dir, "$id.json")

    fun list(): List<Conversation> {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: return emptyList()
        return files.mapNotNull { runCatching { read(it) }.getOrNull() }
            .sortedByDescending { it.updatedAt }
    }

    fun save(c: Conversation) {
        val obj = JSONObject()
            .put("id", c.id)
            .put("title", c.title)
            .put("createdAt", c.createdAt)
            .put("updatedAt", c.updatedAt)
        val arr = JSONArray()
        c.messages.forEach { m ->
            val o = JSONObject()
                .put("role", m.role)
                .put("content", m.content)
                .put("model", m.modelName)
                .put("tokens", m.tokens)
                .put("avgSpeed", m.avgSpeed.toDouble())
                .put("seconds", m.seconds.toDouble())
            if (m.reasoning.isNotBlank()) o.put("reasoning", m.reasoning).put("thinkSeconds", m.thinkSeconds)
            if (m.sources.isNotEmpty()) {
                val src = JSONArray()
                m.sources.forEach {
                    src.put(JSONObject().put("title", it.title).put("url", it.url).put("snippet", it.snippet))
                }
                o.put("sources", src)
            }
            if (m.files.isNotEmpty()) {
                val names = JSONArray()
                m.files.forEach { names.put(it) }
                o.put("files", names)
            }
            arr.put(o)
        }
        obj.put("messages", arr)
        if (c.modelName.isNotBlank()) obj.put("model", c.modelName)
        runCatching { fileOf(c.id).writeText(obj.toString()) }
    }

    fun delete(id: String) {
        runCatching { fileOf(id).delete() }
    }

    fun clearAll() {
        dir.listFiles()?.forEach { it.delete() }
    }

    private fun read(f: File): Conversation {
        val obj = JSONObject(f.readText())
        val arr = obj.optJSONArray("messages") ?: JSONArray()
        val msgs = (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val src = o.optJSONArray("sources")
            val hits = ArrayList<SearchHit>()
            if (src != null) {
                for (k in 0 until src.length()) {
                    val h = src.optJSONObject(k) ?: continue
                    hits.add(SearchHit(h.optString("title"), h.optString("url"), h.optString("snippet")))
                }
            }
            StoredMessage(
                role = o.optString("role"),
                content = o.optString("content"),
                modelName = o.optString("model", ""),
                tokens = o.optInt("tokens", 0),
                avgSpeed = o.optDouble("avgSpeed", 0.0).toFloat(),
                seconds = o.optDouble("seconds", 0.0).toFloat(),
                sources = hits,
                reasoning = o.optString("reasoning", ""),
                thinkSeconds = o.optInt("thinkSeconds", 0),
                files = o.optJSONArray("files")?.let { a ->
                    (0 until a.length()).mapNotNull { a.optString(it).takeIf { n -> n.isNotBlank() } }
                } ?: emptyList()
            )
        }
        return Conversation(
            id = obj.getString("id"),
            title = obj.optString("title", Str.get(R.string.conversation)),
            createdAt = obj.optLong("createdAt"),
            updatedAt = obj.optLong("updatedAt"),
            messages = msgs,
            modelName = obj.optString("model", "")
        )
    }

    /** Derive a short title from the first user message. */
    fun deriveTitle(messages: List<StoredMessage>): String {
        val first = messages.firstOrNull { it.role == "user" }?.content?.trim().orEmpty()
        if (first.isBlank()) return Str.get(R.string.new_chat)
        val oneLine = first.replace('\n', ' ').trim()
        return if (oneLine.length <= 18) oneLine else oneLine.take(18) + "…"
    }
}
