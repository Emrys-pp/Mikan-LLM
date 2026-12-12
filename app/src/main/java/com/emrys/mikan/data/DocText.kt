package com.emrys.mikan.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import com.emrys.mikan.R
import com.emrys.mikan.Str
import java.io.InputStream
import java.util.zip.ZipInputStream

data class DocWord(val word: String, val count: Int)

/**
 * A file the user attached to the conversation: its plain text, plus the English vocabulary in it
 * so a small model does not have to scan the whole document to answer "list the words".
 */
data class DocAttachment(
    val name: String,
    val text: String,
    val chars: Int,
    val words: List<DocWord>,
    val note: String = ""
)

/**
 * Reads .docx / .txt / .md. A .docx is a zip with word/document.xml inside, so the whole thing
 * works with java.util.zip and XmlPullParser — no Office library, no extra megabytes.
 */
object DocText {

    private const val MAX_CHARS = 400_000
    private const val MAX_WORDS = 400

    fun attach(context: Context, uri: Uri): Result<DocAttachment> = runCatching {
        val name = displayName(context, uri)
        val lower = name.lowercase()
        val stream = context.contentResolver.openInputStream(uri)
            ?: error(Str.get(R.string.doc_err_open))
        stream.use { input ->
            val paragraphs = when {
                lower.endsWith(".docx") -> paragraphsOfDocx(input)
                lower.endsWith(".doc") ->
                    error(Str.get(R.string.doc_err_doc))
                lower.endsWith(".pdf") -> error(Str.get(R.string.doc_err_pdf))
                else -> paragraphsOfPlainText(input)
            }.map { it.trim() }.filter { it.isNotEmpty() }

            if (paragraphs.isEmpty()) error(Str.get(R.string.doc_err_empty))

            val full = paragraphs.joinToString("\n\n")
            val text = if (full.length > MAX_CHARS) full.take(MAX_CHARS) else full
            val note = if (full.length > MAX_CHARS) {
                Str.get(R.string.doc_truncated_note, MAX_CHARS / 1000, full.length / 1000)
            } else ""
            DocAttachment(
                name = name,
                text = text,
                chars = text.length,
                words = vocabulary(text),
                note = note
            )
        }
    }

    private fun displayName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c ->
                if (c.moveToFirst()) {
                    val n = c.getString(0)
                    if (!n.isNullOrBlank()) return n
                }
            }
        return uri.lastPathSegment?.substringAfterLast('/') ?: Str.get(R.string.doc_fallback_name)
    }

    // ------------------------------------------------------------------ docx

    private fun paragraphsOfDocx(raw: InputStream): List<String> {
        val zip = ZipInputStream(raw.buffered())
        var entry = zip.nextEntry
        while (entry != null) {
            if (entry.name == "word/document.xml") return parseWordXml(zip)
            entry = zip.nextEntry
        }
        error(Str.get(R.string.doc_err_no_body))
    }

    private fun parseWordXml(input: InputStream): List<String> {
        val out = ArrayList<String>()
        val parser = Xml.newPullParser()
        parser.setInput(input, null)
        val para = StringBuilder()
        var inText = false
        var total = 0
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name.substringAfter(':')) {
                    "p" -> para.setLength(0)
                    "t" -> inText = true
                    "tab" -> para.append('\t')
                    "br", "cr" -> para.append('\n')
                }
                XmlPullParser.TEXT -> if (inText) para.append(parser.text)
                XmlPullParser.END_TAG -> when (parser.name.substringAfter(':')) {
                    "t" -> inText = false
                    "p" -> {
                        val s = para.toString()
                        total += s.length
                        if (total > MAX_CHARS) return out
                        out.add(s)
                        para.setLength(0)
                    }
                }
            }
            event = parser.next()
        }
        return out
    }

    // ------------------------------------------------------------- plain text

    private fun paragraphsOfPlainText(input: InputStream): List<String> {
        val text = input.bufferedReader().use { it.readText().take(MAX_CHARS + 1) }
        return text.split(Regex("\\n\\s*\\n")).flatMap { it.split('\n') }.map { it.trim() }
    }

    // ------------------------------------------------------------- vocabulary

    private val STOP = (
        "the a an and or but if then than that this these those there here of to in on at by for with " +
            "from into onto over under about above below between among across after before during while " +
            "is are was were be been being am do does did done doing have has had having will would " +
            "shall should can could may might must not no nor so as such too very just only also even " +
            "it its they them their theirs we us our ours you your yours he him his she her hers " +
            "i me my mine who whom whose which what when where why how all any both each few more most " +
            "other some one two three first second new old same own up down out off again further once " +
            "because until unless though although whether per via etc eg ie vs mr mrs ms dr st " +
            "get got make made take taken give given go went come came say said see seen know known " +
            "use used using like want need keep let put set may many much every another before "
        ).split(' ').filter { it.isNotBlank() }.toHashSet()

    private fun vocabulary(text: String): List<DocWord> {
        val counts = HashMap<String, Int>()
        val re = Regex("[A-Za-z][A-Za-z'’-]{2,}")
        for (m in re.findAll(text)) {
            val w = m.value.lowercase().trim('\'', '’', '-')
            if (w.length < 3 || w in STOP) continue
            counts[w] = (counts[w] ?: 0) + 1
        }
        return counts.entries
            .map { DocWord(it.key, it.value) }
            .sortedWith(compareByDescending<DocWord> { it.count }.thenBy { it.word })
            .take(MAX_WORDS)
    }
}
