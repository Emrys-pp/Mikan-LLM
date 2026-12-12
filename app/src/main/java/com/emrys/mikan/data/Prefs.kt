package com.emrys.mikan.data

import com.emrys.mikan.R
import com.emrys.mikan.Str

import android.content.Context
import android.content.SharedPreferences

class Prefs(context: Context) {

    private val sp: SharedPreferences =
        context.getSharedPreferences("mikan_prefs", Context.MODE_PRIVATE)

    var apiEnabled: Boolean
        get() = sp.getBoolean("api_enabled", false)
        set(v) = sp.edit().putBoolean("api_enabled", v).apply()

    var port: Int
        get() = sp.getInt("port", 8080)
        set(v) = sp.edit().putInt("port", v).apply()

    var apiToken: String
        get() = sp.getString("api_token", "") ?: ""
        set(v) = sp.edit().putString("api_token", v).apply()

    var contextSize: Int
        get() = sp.getInt("n_ctx", 8192)
        set(v) = sp.edit().putInt("n_ctx", v).apply()

    var threads: Int
        get() = sp.getInt("threads", 4)
        set(v) = sp.edit().putInt("threads", v).apply()

    var temperature: Float
        get() = sp.getFloat("temp", 0.7f)
        set(v) = sp.edit().putFloat("temp", v).apply()

    var topP: Float
        get() = sp.getFloat("top_p", 0.9f)
        set(v) = sp.edit().putFloat("top_p", v).apply()

    var topK: Int
        get() = sp.getInt("top_k", 40)
        set(v) = sp.edit().putInt("top_k", v).apply()

    var repeatPenalty: Float
        get() = sp.getFloat("repeat", 1.1f)
        set(v) = sp.edit().putFloat("repeat", v).apply()

    var maxTokens: Int
        get() = sp.getInt("max_tokens", 1024)
        set(v) = sp.edit().putInt("max_tokens", v).apply()

    /**
     * Older builds shipped a prompt that explicitly asked for one-line answers,
     * which made small models reply with a single sentence. Migrate it once.
     */
    var systemPrompt: String
        get() {
            val stored = sp.getString("system_prompt", null) ?: return defaultPrompt
            if (stored == LEGACY_PROMPT) {
                sp.edit().putString("system_prompt", defaultPrompt).commit()
                return defaultPrompt
            }
            return stored
        }
        set(v) {
            sp.edit().putString("system_prompt", v).commit()
        }

    /** 0 = short, 1 = normal, 2 = detailed */
    /** Web search before answering: off by default, toggled from the chat input bar. */
    var webSearch: Boolean
        get() = sp.getBoolean("web_search", false)
        set(v) = sp.edit().putBoolean("web_search", v).apply()

    /** Deep search: rewrite the query, verify the snippets, fetch page text. Costs a few extra seconds. */
    /** How many steps a big task is split into by default. */
    var bigTaskSteps: Int
        get() = sp.getInt("big_task_steps", 4)
        set(v) = sp.edit().putInt("big_task_steps", v).apply()

    /** Split a question into sub-tasks, answer them one by one, then merge. */
    var bigTask: Boolean
        get() = sp.getBoolean("big_task", false)
        set(v) = sp.edit().putBoolean("big_task", v).apply()

    var deepSearch: Boolean
        get() = sp.getBoolean("deep_search", false)
        set(v) = sp.edit().putBoolean("deep_search", v).apply()

    /** 0 = Bing (no key, works in mainland), 1 = self-hosted SearXNG */
    var searchEngine: Int
        get() = sp.getInt("search_engine", 0)
        set(v) = sp.edit().putInt("search_engine", v).apply()

    var searxUrl: String
        get() = sp.getString("searx_url", "") ?: ""
        set(v) = sp.edit().putString("searx_url", v).apply()

    /** How a result page is turned into text: 0 = local extraction, 1 = Jina Reader. */
    var pageReader: Int
        get() = sp.getInt("page_reader", 0)
        set(v) = sp.edit().putInt("page_reader", v).apply()

    var searchCount: Int
        get() = sp.getInt("search_count", 5)
        set(v) = sp.edit().putInt("search_count", v).apply()

    /** Upper bound on search rounds before giving up and answering from the model itself. */
    /** Load the last used model at launch. Off by default: on 8 GB it is 10-20 s of cold start. */
    var autoLoadModel: Boolean
        get() = sp.getBoolean("auto_load_model", false)
        set(v) = sp.edit().putBoolean("auto_load_model", v).apply()

    /** Master switch: when off the mic entry disappears and libvoice is never loaded. */
    var voiceEnabled: Boolean
        get() = sp.getBoolean("voice_enabled", false)
        set(v) = sp.edit().putBoolean("voice_enabled", v).apply()

    /** 0 = auto (system when online), 1 = system only, 2 = offline only. */
    var voiceMode: Int
        get() = sp.getInt("voice_mode", 0)
        set(v) = sp.edit().putInt("voice_mode", v.coerceIn(0, 3)).apply()

    /** Release to send the text straight away instead of dropping it into the input box. */
    var voiceAutoSend: Boolean
        get() = sp.getBoolean("voice_autosend", false)
        set(v) = sp.edit().putBoolean("voice_autosend", v).apply()

    var searchRounds: Int
        get() = sp.getInt("search_rounds", 2)
        set(v) = sp.edit().putInt("search_rounds", v.coerceIn(1, 4)).apply()

    /** Open an empty conversation on launch instead of resuming the last one. */
    var startNewChat: Boolean
        get() = sp.getBoolean("start_new_chat", true)
        set(v) = sp.edit().putBoolean("start_new_chat", v).apply()

    /** "file.gguf=28.672;other.gguf=57.3" – KV KB per token measured on real loads. */
    var kvCache: String
        get() = sp.getString("kv_cache", "") ?: ""
        set(v) = sp.edit().putString("kv_cache", v).apply()

    /** Soft cap on estimated model + KV memory, in MB. 0 = no cap. */
    var memLimitMb: Int
        get() = sp.getInt("mem_limit_mb", 0)
        set(v) = sp.edit().putInt("mem_limit_mb", v.coerceIn(0, 8192)).apply()

    /** First-launch battery-optimisation prompt; shown once, then never again. */
    var batteryPromptDone: Boolean
        get() = sp.getBoolean("battery_prompt_done", false)
        set(v) = sp.edit().putBoolean("battery_prompt_done", v).apply()

    var answerStyle: Int
        get() = sp.getInt("answer_style", 1)
        set(v) = sp.edit().putInt("answer_style", v).apply()

    /** Written synchronously so it survives the process being killed right after loading. */
    var activeModelPath: String
        get() = sp.getString("active_model", "") ?: ""
        set(v) {
            sp.edit().putString("active_model", v).commit()
        }

    var customModels: String
        get() = sp.getString("custom_models", "") ?: ""
        set(v) = sp.edit().putString("custom_models", v).apply()

    /** 0 = follow system, 1 = light, 2 = dark */
    /** In-app language: [Lang.SYSTEM] or a BCP-47 tag from [Lang.TAGS]. */
    var lang: String
        get() = sp.getString("lang", Lang.SYSTEM) ?: Lang.SYSTEM
        set(v) = sp.edit().putString("lang", v).apply()

    var themeMode: Int
        get() = sp.getInt("theme_mode", 0)
        set(v) = sp.edit().putInt("theme_mode", v).apply()

    /** legacy toggle kept for migration; new code uses hfSource */
    var useMirror: Boolean
        get() = sp.getBoolean("use_mirror", true)
        set(v) = sp.edit().putBoolean("use_mirror", v).apply()

    /** 0 = auto by IP, 1 = hf-mirror.com, 2 = huggingface.co, 3 = custom base. */
    var hfSource: Int
        get() = sp.getInt("hf_source", 0)
        set(v) = sp.edit().putInt("hf_source", v.coerceIn(0, 3)).apply()

    var hfCustomBase: String
        get() = sp.getString("hf_custom_base", "") ?: ""
        set(v) = sp.edit().putString("hf_custom_base", v).apply()

    /** Result of the last automatic detection, so startup does not need the network. */
    var hfAutoBase: String
        get() = sp.getString("hf_auto_base", "") ?: ""
        set(v) = sp.edit().putString("hf_auto_base", v).apply()

    /** Block screenshots and screen recording of the app window (FLAG_SECURE). */
    var secureScreen: Boolean
        get() = sp.getBoolean("secure_screen", false)
        set(v) = sp.edit().putBoolean("secure_screen", v).apply()

    /** Extreme mode: stop other apps through Shizuku before generating. */
    var extremeMode: Boolean
        get() = sp.getBoolean("extreme_mode", false)
        set(v) = sp.edit().putBoolean("extreme_mode", v).apply()

    /** Re-discover the wireless-debugging port and reconnect every time the app starts. */
    var adbAutoConnect: Boolean
        get() = sp.getBoolean("adb_auto_connect", true)
        set(v) = sp.edit().putBoolean("adb_auto_connect", v).apply()

    /** 0 = force-stop (safe), 1 = disable-user (stronger, restored afterwards). */
    var extremeMethod: Int
        get() = sp.getInt("extreme_method", 0)
        set(v) = sp.edit().putInt("extreme_method", v.coerceIn(0, 1)).apply()

    /** 0 = by name, 1 = memory high to low, 2 = memory low to high. */
    var extremeSort: Int
        get() = sp.getInt("extreme_sort", 0)
        set(v) = sp.edit().putInt("extreme_sort", v.coerceIn(0, 3)).apply()

    /** Packages the user switched on by hand (overrides the system-app default). */
    var extremeOn: Set<String>
        get() = sp.getStringSet("extreme_on", emptySet()) ?: emptySet()
        set(v) = sp.edit().putStringSet("extreme_on", v).apply()

    /** Packages the user switched off: exempt from extreme mode. */
    var extremeOff: Set<String>
        get() = sp.getStringSet("extreme_off", emptySet()) ?: emptySet()
        set(v) = sp.edit().putStringSet("extreme_off", v).apply()

    /** Old single-direction exempt list, kept only to migrate into [extremeOff] on first read. */
    var extremeWhitelist: Set<String>
        get() = sp.getStringSet("extreme_whitelist", emptySet()) ?: emptySet()
        set(v) = sp.edit().putStringSet("extreme_whitelist", v).apply()

    /** Web chats are written into the local conversation list. */
    var webSync: Boolean
        get() = sp.getBoolean("web_sync", true)
        set(v) = sp.edit().putBoolean("web_sync", v).apply()

    var hfAutoAt: Long
        get() = sp.getLong("hf_auto_at", 0L)
        set(v) = sp.edit().putLong("hf_auto_at", v).apply()

    companion object {
        const val LEGACY_PROMPT = "你是一个运行在本地设备上的中文助手，回答简洁、准确、有条理。"

        /** Localized fallback when the user has not entered a custom prompt. */
        private val defaultPrompt: String
            get() = Str.get(R.string.default_system_prompt)
    }
}
