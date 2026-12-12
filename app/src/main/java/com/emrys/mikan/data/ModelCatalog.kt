package com.emrys.mikan.data

import com.emrys.mikan.Str

import com.emrys.mikan.R

/**
 * Built-in model catalog. Files are plain GGUF, served through a China-friendly mirror.
 * Any other GGUF can be imported from local storage or added by URL.
 */
data class ModelSpec(
    val id: String,
    val name: String,
    val params: String,
    val sizeBytes: Long,
    val url: String,
    val fileName: String,
    val note: String,
    val tag: String
) {
    val sizeLabel: String get() = humanSize(sizeBytes)
}

fun humanSize(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format("%.2f GB", bytes / 1073741824.0)
    bytes >= 1L shl 20 -> String.format("%.0f MB", bytes / 1048576.0)
    else -> String.format("%.0f KB", bytes / 1024.0)
}

object ModelCatalog {

    const val MIRROR = "https://hf-mirror.com"
    const val OFFICIAL = "https://huggingface.co"

    val builtin: List<ModelSpec> = listOf(
        ModelSpec(
            id = "qwen25-1.5b-q4km",
            name = "Qwen2.5 1.5B Instruct",
            params = "1.5B",
            sizeBytes = 1117320736L,
            url = "$MIRROR/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf",
            fileName = "qwen2.5-1.5b-instruct-q4_k_m.gguf",
            note = Str.get(R.string.model_note_fast),
            tag = Str.get(R.string.tag_light)
        ),
        ModelSpec(
            id = "ds-r1-1.5b-q4km",
            name = "DeepSeek-R1-Distill 1.5B",
            params = "1.5B",
            sizeBytes = 1117320800L,
            url = "$MIRROR/bartowski/DeepSeek-R1-Distill-Qwen-1.5B-GGUF/resolve/main/DeepSeek-R1-Distill-Qwen-1.5B-Q4_K_M.gguf",
            fileName = "DeepSeek-R1-Distill-Qwen-1.5B-Q4_K_M.gguf",
            note = Str.get(R.string.model_note_reasoning),
            tag = Str.get(R.string.tag_light)
        ),
        ModelSpec(
            id = "qwen25-3b-q4km",
            name = "Qwen2.5 3B Instruct",
            params = "3B",
            sizeBytes = 2104932768L,
            url = "$MIRROR/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/main/qwen2.5-3b-instruct-q4_k_m.gguf",
            fileName = "qwen2.5-3b-instruct-q4_k_m.gguf",
            note = Str.get(R.string.model_note_balanced),
            tag = Str.get(R.string.tag_recommended)
        ),
        ModelSpec(
            id = "qwen3-4b-q4km",
            name = "Qwen3 4B",
            params = "4B",
            sizeBytes = 2497280256L,
            url = "$MIRROR/Qwen/Qwen3-4B-GGUF/resolve/main/Qwen3-4B-Q4_K_M.gguf",
            fileName = "Qwen3-4B-Q4_K_M.gguf",
            note = Str.get(R.string.model_note_stronger),
            tag = Str.get(R.string.tag_advanced)
        ),
        ModelSpec(
            id = "qwen25-7b-q3km",
            name = "Qwen2.5 7B Instruct",
            params = "7B",
            sizeBytes = 3808391072L,
            url = "$MIRROR/Qwen/Qwen2.5-7B-Instruct-GGUF/resolve/main/qwen2.5-7b-instruct-q3_k_m.gguf",
            fileName = "qwen2.5-7b-instruct-q3_k_m.gguf",
            note = Str.get(R.string.model_note_chat),
            tag = Str.get(R.string.tag_large)
        ),
        ModelSpec(
            id = "ds-r1-7b-q3km",
            name = "DeepSeek-R1-Distill 7B",
            params = "7B",
            sizeBytes = 3808391136L,
            url = "$MIRROR/bartowski/DeepSeek-R1-Distill-Qwen-7B-GGUF/resolve/main/DeepSeek-R1-Distill-Qwen-7B-Q3_K_M.gguf",
            fileName = "DeepSeek-R1-Distill-Qwen-7B-Q3_K_M.gguf",
            note = Str.get(R.string.model_note_chain),
            tag = Str.get(R.string.tag_large)
        ),
        ModelSpec(
            id = "minicpm41-8b-q4km",
            name = "MiniCPM4.1 8B",
            params = "8B",
            sizeBytes = 4965526048L,
            url = "$MIRROR/openbmb/MiniCPM4.1-8B-GGUF/resolve/main/MiniCPM4.1-8B-Q4_K_M.gguf",
            fileName = "MiniCPM4.1-8B-Q4_K_M.gguf",
            note = Str.get(R.string.model_note_modelbest),
            tag = Str.get(R.string.tag_extreme)
        )
    )

    fun byFileName(fileName: String): ModelSpec? =
        builtin.firstOrNull { it.fileName.equals(fileName, true) }

    fun byId(id: String): ModelSpec? = builtin.firstOrNull { it.id == id }

    /** Rough parameter count guess from a GGUF file name, used when metadata is unavailable. */
    fun guessParams(fileName: String): String {
        val m = Regex("""(\d+\.?\d*)\s*[bB](?![a-zA-Z])""").find(fileName) ?: return "GGUF"
        return "${m.groupValues[1]}B"
    }

    /** Quantization tag such as Q4_K_M, Q5_0, IQ3_XS. */
    fun guessQuant(fileName: String): String? {
        val m = Regex("""(?i)\b(i?q\d+(?:_[a-z0-9]+)*)\b""").find(fileName) ?: return null
        return m.groupValues[1].uppercase()
    }
}
