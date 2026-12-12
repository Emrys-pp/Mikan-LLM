package com.emrys.mikan.server

import android.content.Context
import com.emrys.mikan.R
import com.emrys.mikan.Str
import com.emrys.mikan.core.ChatMessage
import com.emrys.mikan.core.DeepThink
import com.emrys.mikan.core.DeepSearch
import com.emrys.mikan.core.GenParams
import com.emrys.mikan.core.LlmEngine
import com.emrys.mikan.data.Conversation
import com.emrys.mikan.data.ConversationStore
import com.emrys.mikan.data.ModelStore
import com.emrys.mikan.data.StoredMessage
import com.emrys.mikan.data.Prefs
import com.emrys.mikan.data.SearchHit
import com.emrys.mikan.data.WebSearch
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.withCharset
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.cio.CIO
import io.ktor.server.engine.ApplicationEngine
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.header
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondRedirect
import io.ktor.server.response.respondText
import io.ktor.server.response.respondTextWriter
import io.ktor.server.routing.get
import io.ktor.server.routing.options
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.util.pipeline.PipelineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.Writer

/**
 * OpenAI-compatible HTTP server exposed on the LAN, built on Ktor + CIO.
 *
 * POST /v1/chat/completions   (stream & non-stream)
 * POST /v1/completions        (non-stream)
 * GET  /v1/models
 * GET  /health
 * GET  /                      bundled web chat UI
 * GET  /docs                  API cheat sheet
 *
 * Ktor replaces the old NanoHTTPD implementation: coroutines instead of a raw thread per
 * connection, Server-Sent-Events as a first-class concept instead of a hand-rolled queue
 * stream, and a route table that reads like the API it implements.
 */
class ApiServer(
    private val port: Int,
    private val prefs: Prefs,
    private val appContext: Context,
    /** Loads a model by absolute path on the app side; returns an error string or null. */
    private val switchModel: (String) -> String? = { Str.get(R.string.api_switch_unavailable) }
) {

    private var engine: ApplicationEngine? = null

    /** Bundled single-page chat UI, served at "/" so a browser on the LAN can just open it. */
    private val webPage: String? by lazy {
        try {
            appContext.assets.open("web/index.html").bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            null
        }
    }

    fun start() {
        val server = embeddedServer(CIO, port = port, host = "0.0.0.0") { module() }
        server.start(wait = false)
        engine = server
    }

    fun stop() {
        engine?.stop(gracePeriodMillis = 300, timeoutMillis = 1500)
        engine = null
    }

    // ------------------------------------------------------------------ module

    private fun Application.module() {
        intercept(ApplicationCallPipeline.Setup) {
            val call: ApplicationCall = context
            call.response.headers.append("Access-Control-Allow-Origin", "*")
            call.response.headers.append("Access-Control-Allow-Headers", "Content-Type, Authorization")
            call.response.headers.append("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
            call.response.headers.append("Cache-Control", "no-cache")
        }

        routing {
            options("{path...}") {
                val call: ApplicationCall = context
                call.respondText("", status = HttpStatusCode.NoContent)
            }

            // ---- pages -------------------------------------------------------
            get("/") { page(webPage ?: indexHtml()) }
            get("/index.html") { page(webPage ?: indexHtml()) }
            get("/chat") { page(webPage ?: indexHtml()) }
            get("/docs") { page(indexHtml()) }
            get("/favicon.ico") {
                val call: ApplicationCall = context
                call.respondText("", status = HttpStatusCode.NoContent)
            }

            // A browser handed the API prefix should land on the chat page, not a 404.
            get("/v1") {
                val call: ApplicationCall = context
                call.respondRedirect("/")
            }

            // ---- api ---------------------------------------------------------
            get("/health") {
                val call: ApplicationCall = context
                call.respondJson("""{"status":"ok"}""")
            }

            get("/v1/models") {
                val call: ApplicationCall = context
                if (!authorized(call)) return@get
                call.respondJson(modelsJson())
            }

            post("/v1/models/load") {
                val call: ApplicationCall = context
                if (!authorized(call)) return@post
                loadModel(call)
            }

            post("/v1/completions") {
                val call: ApplicationCall = context
                if (!authorized(call)) return@post
                completions(call)
            }

            post("/v1/chat/completions") {
                val call: ApplicationCall = context
                if (!authorized(call)) return@post
                chat(call)
            }

            // Conversation list / detail, so the browser can browse what is stored on the device.
            get("/v1/conversations") {
                val call: ApplicationCall = context
                if (!authorized(call)) return@get
                call.respondJson(conversationsJson())
            }

            get("/v1/conversations/{id}") {
                val call: ApplicationCall = context
                if (!authorized(call)) return@get
                val id = call.parameters["id"].orEmpty()
                val c = runCatching { ConversationStore(appContext).list() }
                    .getOrDefault(emptyList())
                    .firstOrNull { it.id == id }
                if (c == null) {
                    call.respondJson(errorJson("conversation not found"), HttpStatusCode.NotFound)
                } else {
                    call.respondJson(conversationJson(c))
                }
            }
        }
    }

    private suspend fun PipelineContext<Unit, ApplicationCall>.page(body: String) {
        val call: ApplicationCall = context
        call.html(body)
    }

    // ------------------------------------------------------------------ auth

    private suspend fun authorized(call: ApplicationCall): Boolean {
        val token = prefs.apiToken
        if (token.isBlank()) return true
        val raw = call.request.header("Authorization")?.trim().orEmpty()
        val bearer = raw.removePrefix("Bearer ").removePrefix("bearer ").trim()
        if (bearer == token || raw == token) return true
        call.respondJson(errorJson("invalid api key"), HttpStatusCode.Unauthorized)
        return false
    }

    // ------------------------------------------------------------------ routes

    /**
     * Unlike a hosted API, this lists what is actually on the device. The web UI uses it as the
     * model picker, and `loaded` tells the client which one is currently answering.
     */
    private fun modelsJson(): String {
        val installed = runCatching { ModelStore(appContext, prefs).installed() }.getOrDefault(emptyList())
        val loadedPath = LlmEngine.loadedPath
        val arr = JSONArray()
        installed.forEach { m ->
            arr.put(
                JSONObject()
                    .put("id", m.file.nameWithoutExtension)
                    .put("object", "model")
                    .put("owned_by", "local")
                    .put("label", m.name)
                    .put("params", m.params)
                    .put("quant", m.quant ?: "")
                    .put("size", m.sizeBytes)
                    .put("loaded", m.file.absolutePath == loadedPath)
            )
        }
        if (arr.length() == 0) {
            arr.put(
                JSONObject()
                    .put("id", LlmEngine.modelDesc.ifBlank { "local-model" })
                    .put("object", "model")
                    .put("owned_by", "local")
                    .put("loaded", true)
            )
        }
        return JSONObject().put("object", "list").put("data", arr).toString()
    }

    /** POST /v1/models/load {"id": "<file name or name without .gguf>"} — swap the live model. */
    private suspend fun loadModel(call: ApplicationCall) {
        val root = body(call) ?: return
        val id = root.optString("id", "").trim()
        if (id.isBlank()) {
            call.respondJson(errorJson("id is empty"), HttpStatusCode.BadRequest)
            return
        }
        val installed = runCatching { ModelStore(appContext, prefs).installed() }.getOrDefault(emptyList())
        val target = installed.firstOrNull {
            it.file.name.equals(id, true) ||
                it.file.nameWithoutExtension.equals(id, true) ||
                it.name.equals(id, true)
        }
        if (target == null) {
            call.respondJson(errorJson("model not found: $id"), HttpStatusCode.NotFound)
            return
        }
        if (LlmEngine.loadedPath != target.file.absolutePath) {
            val err = withContext(Dispatchers.IO) { switchModel(target.file.absolutePath) }
            if (err != null) {
                call.respondJson(errorJson("load failed: $err"), HttpStatusCode.InternalServerError)
                return
            }
        }
        call.respondJson(
            JSONObject()
                .put("ok", true)
                .put("id", target.file.nameWithoutExtension)
                .put("label", target.name)
                .toString()
        )
    }

    private suspend fun completions(call: ApplicationCall) {
        val root = body(call) ?: return
        val prompt = root.optString("prompt", "")
        if (prompt.isBlank()) {
            call.respondJson(errorJson("prompt is empty"), HttpStatusCode.BadRequest)
            return
        }
        val text = withContext(Dispatchers.IO) {
            LlmEngine.generate(listOf(ChatMessage("user", prompt)), paramsFrom(root), null)
        }
        val obj = JSONObject()
            .put("id", "cmpl-" + randomId())
            .put("object", "text_completion")
            .put("created", System.currentTimeMillis() / 1000)
            .put("model", LlmEngine.modelDesc.ifBlank { "local-model" })
            .put(
                "choices", JSONArray().put(
                    JSONObject().put("text", text).put("index", 0).put("finish_reason", "stop")
                )
            )
        call.respondJson(obj.toString())
    }

    private suspend fun chat(call: ApplicationCall) {
        val root = body(call) ?: return

        val messages = ArrayList<ChatMessage>()
        val arr = root.optJSONArray("messages") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val m = arr.getJSONObject(i)
            val role = m.optString("role", "user")
            val content = contentOf(m)
            if (content.isNotBlank()) messages.add(ChatMessage(role, content))
        }
        if (messages.isEmpty()) {
            call.respondJson(errorJson("messages is empty"), HttpStatusCode.BadRequest)
            return
        }

        val params = paramsFrom(root)
        val stream = root.optBoolean("stream", false)

        // Extension: {"deep_think": true} or {"deep_think": {"steps": 5}} splits the task into
        // parts and writes them one by one, same pipeline as the app's 深度思考 mode.
        val deepSteps = deepThinkSteps(root)
        if (deepSteps > 0) {
            deepThink(call, root, messages, deepSteps, stream)
            return
        }

        // Optional extension: {"web_search": true} makes the server fetch the web first and
        // hand the snippets to the model as reference material. Not part of the OpenAI spec.
        var hits: List<SearchHit> = emptyList()
        if (root.optBoolean("web_search", false)) {
            hits = withContext(Dispatchers.IO) { retrieve(messages, root) }
            if (hits.isNotEmpty()) {
                val merged = withRefs(messages.toList(), hits)
                messages.clear()
                messages.addAll(merged)
            }
        }
        val sourcesJson = sourcesJson(hits)

        if (!stream) {
            ApiState.generating = true
            val text = try {
                withContext(Dispatchers.IO) { LlmEngine.generate(messages, params, null) }
            } finally {
                ApiState.generating = false
            }
            val obj = JSONObject()
                .put("id", "chatcmpl-" + randomId())
                .put("object", "chat.completion")
                .put("created", System.currentTimeMillis() / 1000)
                .put("model", LlmEngine.modelDesc.ifBlank { "local-model" })
                .put(
                    "choices", JSONArray().put(
                        JSONObject()
                            .put("index", 0)
                            .put("message", JSONObject().put("role", "assistant").put("content", text))
                            .put("finish_reason", "stop")
                    )
                )
                .put("usage", usageJson())
            if (sourcesJson != null) obj.put("sources", sourcesJson)
            saveWebTurn(root, messages.lastOrNull { it.role == "user" }?.content.orEmpty(), text, false)
                ?.let { obj.put("conversation_id", it) }
            call.respondJson(obj.toString())
            return
        }

        val model = LlmEngine.modelDesc.ifBlank { "local-model" }
        val id = "chatcmpl-" + randomId()
        val created = System.currentTimeMillis() / 1000

        call.respondTextWriter(ContentType.Text.EventStream, HttpStatusCode.OK) {
            streamReply(this, root, messages, params, id, model, created, sourcesJson)
        }
    }

    /** 0 = off; otherwise how many steps the deep-think run may use. */
    private fun deepThinkSteps(root: JSONObject): Int {
        val v = root.opt("deep_think")
        val enabled = when (v) {
            null, JSONObject.NULL -> false
            is Boolean -> v
            is JSONObject -> true
            else -> false
        }
        if (!enabled) return 0
        val fromObj = (v as? JSONObject)?.optInt("steps", 0) ?: 0
        val direct = root.optInt("deep_think_steps", 0)
        val steps = listOf(fromObj, direct).firstOrNull { it > 0 } ?: prefs.bigTaskSteps
        return steps.coerceIn(2, 6)
    }

    /**
     * Deep think over HTTP. Stream mode sends `delta.reasoning_content` for the think block and
     * `delta.content` for the answer body; both are also returned in the non-stream response.
     */
    private suspend fun deepThink(
        call: ApplicationCall,
        root: JSONObject,
        messages: List<ChatMessage>,
        steps: Int,
        stream: Boolean
    ) {
        val question = messages.lastOrNull { it.role == "user" }?.content.orEmpty()
        if (question.isBlank()) {
            call.respondJson(errorJson("messages is empty"), HttpStatusCode.BadRequest)
            return
        }
        var snippets = ""
        var hits: List<SearchHit> = emptyList()
        if (root.optBoolean("web_search", false)) {
            hits = withContext(Dispatchers.IO) { retrieve(messages, root) }
            snippets = snippetBlock(hits, 500)
        }
        val sourcesJson = sourcesJson(hits)
        val model = LlmEngine.modelDesc.ifBlank { "local-model" }
        val id = "chatcmpl-" + randomId()
        val created = System.currentTimeMillis() / 1000
        val ctx = if (LlmEngine.nCtx > 0) LlmEngine.nCtx else prefs.contextSize

        if (!stream) {
            val sink = object : DeepThink.Sink {}
            val out = withContext(Dispatchers.IO) {
                DeepThink.Stopped.set(false)
                runCatching { DeepThink.run(question, steps, prefs.maxTokens, ctx, snippets, sink) }.getOrNull()
            }
            val text = out?.content.orEmpty()
            val obj = JSONObject()
                .put("id", id)
                .put("object", "chat.completion")
                .put("created", created)
                .put("model", model)
                .put(
                    "choices", JSONArray().put(
                        JSONObject()
                            .put("index", 0)
                            .put(
                                "message", JSONObject().put("role", "assistant").put("content", text)
                                    .put("reasoning_content", "")
                            )
                            .put("finish_reason", "stop")
                    )
                )
                .put("usage", JSONObject().put("total_tokens", out?.tokens ?: 0))
            if (sourcesJson != null) obj.put("sources", sourcesJson)
            val convId = saveWebTurn(root, question, text, deepThink = true)
            if (convId != null) obj.put("conversation_id", convId)
            call.respondJson(obj.toString())
            return
        }

        call.respondTextWriter(ContentType.Text.EventStream, HttpStatusCode.OK) {
            val out = this
            var shown = 0
            ApiState.generating = true
            val sink = object : DeepThink.Sink {
                override fun onReasoning(delta: String) {
                    out.write(sseReasonChunk(id, model, created, delta))
                    out.flush()
                }

                override fun onAnswer(text: String) {
                    // The pipeline reports the full answer so far; send only the new tail.
                    if (text.length > shown) {
                        val piece = text.substring(shown)
                        shown = text.length
                        out.write(sseChunk(id, model, created, piece))
                        out.flush()
                    }
                }
            }
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    DeepThink.Stopped.set(false)
                    DeepThink.run(question, steps, prefs.maxTokens, ctx, snippets, sink)
                }
            }.getOrNull()
            ApiState.generating = false
            val convId = saveWebTurn(root, question, result?.content.orEmpty(), deepThink = true)
            out.write(sseFinish(id, model, created, sourcesJson, convId))
            out.flush()
        }
    }

    /** How much of the growing answer the stream has already sent. */
    private var shownLen = 0

    // ------------------------------------------------------------ web sync

    private fun conversationsJson(): String {
        val arr = JSONArray()
        runCatching { ConversationStore(appContext).list() }.getOrDefault(emptyList()).forEach { c ->
            arr.put(
                JSONObject()
                    .put("id", c.id)
                    .put("title", c.title)
                    .put("updated_at", c.updatedAt / 1000)
                    .put("messages", c.messages.size)
            )
        }
        return JSONObject().put("object", "list").put("data", arr).toString()
    }

    private fun conversationJson(c: Conversation): String {
        val arr = JSONArray()
        c.messages.forEach { m ->
            arr.put(
                JSONObject()
                    .put("role", m.role)
                    .put("content", m.content)
                    .put("reasoning", m.reasoning)
                    .put("model", m.modelName)
                    .put("tokens", m.tokens)
            )
        }
        return JSONObject()
            .put("id", c.id)
            .put("title", c.title)
            .put("updated_at", c.updatedAt / 1000)
            .put("messages", arr)
            .toString()
    }

    /**
     * Appends one web Q&A pair to the local history (when sync is on) and returns the conversation
     * id, so the browser can keep writing into the same thread on the next turn.
     */
    private fun saveWebTurn(root: JSONObject, question: String, answer: String, deepThink: Boolean): String? {
        if (!prefs.webSync) return null
        return runCatching {
            val store = ConversationStore(appContext)
            val askedId = root.optString("conversation_id", "")
            val existing = store.list().firstOrNull { it.id == askedId }
            val now = System.currentTimeMillis()
            val msgs = (existing?.messages ?: emptyList()) + listOf(
                StoredMessage(role = "user", content = question),
                StoredMessage(
                    role = "assistant",
                    content = answer,
                    modelName = LlmEngine.modelDesc,
                    tokens = LlmEngine.liveTokens
                )
            )
            val conv = existing?.copy(messages = msgs, updatedAt = now)
                ?: Conversation(
                    id = java.util.UUID.randomUUID().toString(),
                    title = store.deriveTitle(msgs),
                    createdAt = now,
                    updatedAt = now,
                    messages = msgs,
                    modelName = LlmEngine.modelDesc
                )
            store.save(conv)
            conv.id
        }.getOrNull()
    }

    private fun snippetBlock(hits: List<SearchHit>, budget: Int): String {
        if (hits.isEmpty()) return ""
        val sb = StringBuilder(Str.get(R.string.apiweb_search_material_title))
        var left = budget
        hits.forEachIndexed { i, h ->
            val line = "[${i + 1}] ${h.title}\n${h.snippet}\n"
            if (line.length > left) return@forEachIndexed
            left -= line.length
            sb.append(line)
        }
        return sb.toString()
    }

    private fun retrieve(messages: List<ChatMessage>, root: JSONObject): List<SearchHit> {
        val lastUser = messages.lastOrNull { it.role == "user" }?.content.orEmpty()
        val prevUser = messages.filter { it.role == "user" }.dropLast(1).lastOrNull()?.content.orEmpty()
        val query = if (lastUser.length < 15 && prevUser.isNotBlank()) "$prevUser $lastUser" else lastUser
        return if (root.optBoolean("deep_search", false)) {
            DeepSearch.run(
                query, prefs.searchEngine, prefs.searxUrl, prefs.searchCount,
                "", prefs.pageReader, prefs.searchRounds
            ) {}.hits
        } else {
            WebSearch.search(query, prefs.searchEngine, prefs.searxUrl, prefs.searchCount)
        }
    }

    private suspend fun streamReply(
        out: Writer,
        root: JSONObject,
        messages: List<ChatMessage>,
        params: GenParams,
        id: String,
        model: String,
        created: Long,
        sources: JSONArray?
    ) {
        ApiState.generating = true
        val seen = StringBuilder()
        val failure = withContext(Dispatchers.IO) {
            runCatching {
                LlmEngine.generate(messages, params) { piece ->
                    seen.append(piece)
                    out.write(sseChunk(id, model, created, piece))
                    out.flush()
                }
            }.exceptionOrNull()
        }
        ApiState.generating = false
        if (failure != null) {
            out.write(sseError(failure.message ?: "generation failed"))
        } else {
            val convId = saveWebTurn(
                root, messages.lastOrNull { it.role == "user" }?.content.orEmpty(), seen.toString(), false
            )
            out.write(sseFinish(id, model, created, sources, convId))
        }
        out.flush()
    }

    // --------------------------------------------------------------- payloads

    private suspend fun body(call: ApplicationCall): JSONObject? {
        val raw = runCatching { call.receiveText() }.getOrNull().orEmpty()
        return try {
            if (raw.isBlank()) JSONObject() else JSONObject(raw)
        } catch (e: Exception) {
            call.respondJson(errorJson("invalid json body"), HttpStatusCode.BadRequest)
            null
        }
    }

    private fun withRefs(messages: List<ChatMessage>, hits: List<SearchHit>): List<ChatMessage> {
        val block = StringBuilder()
        block.append(Str.get(R.string.apiweb_material_note))
        var budget = 2400
        hits.forEachIndexed { i, h ->
            val line = "[${i + 1}] ${h.title}\n${h.snippet}\n"
            if (line.length > budget) return@forEachIndexed
            budget -= line.length
            block.append(line)
        }
        block.append(Str.get(R.string.apiweb_answer_rule))
        val head = messages.first()
        return if (head.role == "system") {
            listOf(head.copy(content = head.content + "\n\n" + block)) + messages.drop(1)
        } else {
            listOf(ChatMessage("system", block.toString())) + messages
        }
    }

    private fun sourcesJson(hits: List<SearchHit>): JSONArray? {
        if (hits.isEmpty()) return null
        val arr = JSONArray()
        hits.forEach {
            arr.put(JSONObject().put("title", it.title).put("url", it.url).put("snippet", it.snippet))
        }
        return arr
    }

    private fun contentOf(m: JSONObject): String {
        val c = m.opt("content") ?: return ""
        return when (c) {
            is String -> c
            is JSONArray -> {
                val sb = StringBuilder()
                for (i in 0 until c.length()) {
                    val part = c.optJSONObject(i) ?: continue
                    if (part.optString("type") == "text") sb.append(part.optString("text"))
                }
                sb.toString()
            }
            else -> c.toString()
        }
    }

    private fun paramsFrom(root: JSONObject): GenParams {
        val maxTok = root.optInt("max_tokens", prefs.maxTokens).coerceIn(1, 8192)
        val temp = root.optDouble("temperature", prefs.temperature.toDouble()).toFloat().coerceIn(0f, 2f)
        val topP = root.optDouble("top_p", prefs.topP.toDouble()).toFloat().coerceIn(0.01f, 1f)
        val topK = root.optInt("top_k", prefs.topK).coerceIn(1, 500)
        return GenParams(maxTok, temp, topP, topK, prefs.repeatPenalty)
    }

    // ------------------------------------------------------------------- sse

    private fun sseChunk(id: String, model: String, created: Long, piece: String): String {
        val obj = JSONObject()
            .put("id", id)
            .put("object", "chat.completion.chunk")
            .put("created", created)
            .put("model", model)
            .put(
                "choices", JSONArray().put(
                    JSONObject().put("index", 0)
                        .put("delta", JSONObject().put("content", piece))
                        .put("finish_reason", JSONObject.NULL)
                )
            )
        return "data: $obj\n\n"
    }

    private fun sseReasonChunk(id: String, model: String, created: Long, piece: String): String {
        val obj = JSONObject()
            .put("id", id)
            .put("object", "chat.completion.chunk")
            .put("created", created)
            .put("model", model)
            .put(
                "choices", JSONArray().put(
                    JSONObject().put("index", 0)
                        .put("delta", JSONObject().put("reasoning_content", piece))
                        .put("finish_reason", JSONObject.NULL)
                )
            )
        return "data: $obj\n\n"
    }

    private fun sseFinish(
        id: String,
        model: String,
        created: Long,
        sources: JSONArray?,
        conversationId: String? = null
    ): String {
        val obj = JSONObject()
            .put("id", id)
            .put("object", "chat.completion.chunk")
            .put("created", created)
            .put("model", model)
            .put(
                "choices", JSONArray().put(
                    JSONObject().put("index", 0).put("delta", JSONObject()).put("finish_reason", "stop")
                )
            )
        if (sources != null) obj.put("sources", sources)
        if (conversationId != null) obj.put("conversation_id", conversationId)
        return "data: $obj\n\ndata: [DONE]\n\n"
    }

    private fun sseError(message: String): String {
        val obj = JSONObject().put("error", JSONObject().put("message", message).put("type", "server_error"))
        return "data: $obj\n\n"
    }

    private fun errorJson(message: String): String =
        JSONObject().put("error", JSONObject().put("message", message).put("type", "invalid_request_error")).toString()

    private fun usageJson(): JSONObject = JSONObject()
        .put("prompt_tokens", 0).put("completion_tokens", 0).put("total_tokens", 0)

    private fun randomId(): String {
        val b = ByteArray(8)
        java.security.SecureRandom().nextBytes(b)
        return b.joinToString("") { String.format("%02x", it) }
    }

    private suspend fun ApplicationCall.respondJson(
        body: String,
        status: HttpStatusCode = HttpStatusCode.OK
    ) = respondText(body, ContentType.Application.Json.withCharset(Charsets.UTF_8), status)

    private suspend fun ApplicationCall.html(body: String) =
        respondText(body, ContentType.Text.Html.withCharset(Charsets.UTF_8), HttpStatusCode.OK)

    // ------------------------------------------------------------------ docs

    private fun indexHtml(): String {
        val model = LlmEngine.modelDesc.ifBlank { Str.get(R.string.model_not_loaded) }
        val ctx = LlmEngine.nCtx
        val title = Str.get(R.string.apiweb_docs_title)
        val sub = Str.get(R.string.apiweb_sub)
        val kModel = Str.get(R.string.apiweb_label_model)
        val kCtx = Str.get(R.string.apiweb_label_context)
        val kEndpoints = Str.get(R.string.apiweb_endpoints_title)
        val kCurl = Str.get(R.string.apiweb_curl_title)
        val epChat = Str.get(R.string.apiweb_ep_chat)
        val epCompletion = Str.get(R.string.apiweb_ep_completion)
        val epModels = Str.get(R.string.apiweb_ep_models)
        val epSwitch = Str.get(R.string.apiweb_ep_switch)
        val epHealth = Str.get(R.string.apiweb_ep_health)
        val epWeb = Str.get(R.string.apiweb_ep_web)
        val hello = Str.get(R.string.sample_hello)
        return """
<!doctype html><html lang="zh-CN"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>$title</title>
<style>
:root{color-scheme:dark}
body{margin:0;padding:32px 20px;background:#0b0f14;color:#e6edf6;
font:15px/1.65 -apple-system,"Segoe UI","PingFang SC","Microsoft YaHei",sans-serif}
.wrap{max-width:720px;margin:0 auto}
h1{font-size:22px;margin:0 0 4px}
.sub{color:#8b9bb0;font-size:13px;margin-bottom:24px}
.card{background:#111922;border:1px solid #1e2a38;border-radius:16px;padding:18px 20px;margin-bottom:14px}
.row{display:flex;justify-content:space-between;gap:16px;padding:5px 0;font-size:14px}
.k{color:#8b9bb0}
code{background:#1b2531;padding:2px 6px;border-radius:6px;font-size:13px;
font-family:ui-monospace,SFMono-Regular,Menlo,monospace}
pre{background:#0e1620;border:1px solid #1e2a38;border-radius:12px;padding:14px;
overflow:auto;font-size:12.5px;line-height:1.6}
.dot{display:inline-block;width:8px;height:8px;border-radius:50%;background:#3ddc97;margin-right:6px}
h2{font-size:13px;letter-spacing:.08em;text-transform:uppercase;color:#8b9bb0;margin:26px 0 8px;font-weight:600}
a{color:#6da8ff}
</style></head><body><div class="wrap">
<h1>Mikan</h1>
<div class="sub"><span class="dot"></span>$sub</div>
<div class="card">
  <div class="row"><span class="k">$kModel</span><span>$model</span></div>
  <div class="row"><span class="k">$kCtx</span><span>$ctx tokens</span></div>
  <div class="row"><span class="k">Base URL</span><code>/v1</code></div>
</div>
<h2>$kEndpoints</h2>
<div class="card" style="font-size:14px;line-height:2">
  <code>POST /v1/chat/completions</code> $epChat<br>
  <code>POST /v1/completions</code> $epCompletion<br>
  <code>GET /v1/models</code> $epModels<br>
  <code>POST /v1/models/load</code> $epSwitch<br>
  <code>GET /health</code> $epHealth<br>
  <a href="/">GET /</a> $epWeb
</div>
<h2>$kCurl</h2>
<pre>curl http://HOST:PORT/v1/chat/completions \
  -H "Content-Type: application/json" \
  -d '{"messages":[{"role":"user","content":"$hello"}]}'</pre>
<h2>Python</h2>
<pre>from openai import OpenAI
client = OpenAI(base_url="http://HOST:PORT/v1", api_key="none")
print(client.chat.completions.create(
    model="local",
    messages=[{"role": "user", "content": "$hello"}]
).choices[0].message.content)</pre>
</div></body></html>
        """.trimIndent()
    }
}
