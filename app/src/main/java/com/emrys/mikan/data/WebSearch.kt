package com.emrys.mikan.data

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** One web result, already reduced to the text we are going to feed the model. */
data class SearchHit(
    val title: String,
    val url: String,
    val snippet: String
) {
    val domain: String get() = runCatching { URL(url).host.removePrefix("www.") }.getOrDefault(url)
}

/**
 * Minimal, dependency-free web search. The model itself never goes online — we fetch the
 * results here and hand the snippets over as reference material in the prompt.
 *
 * Engines:
 *  - 0 Bing (cn.bing.com, reachable from mainland China without a key)
 *  - 1 self-hosted SearXNG (needs `format=json` enabled in its settings.yml)
 *
 * Bing is HTML, so parsing is regex based and intentionally forgiving: a layout change
 * degrades to fewer results rather than an exception.
 */
object WebSearch {

    private const val UA =
        "Mozilla/5.0 (Linux; Android 15; Xiaomi Pad 7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    fun search(query: String, engine: Int, searxUrl: String, limit: Int): List<SearchHit> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val n = limit.coerceIn(1, 10)

        val first = runCatching {
            if (engine == 1) searx(searxUrl, q, n) else bing(q, n)
        }.getOrDefault(emptyList())
        if (first.isNotEmpty()) return first

        // one retry on the other engine, so a blocked / renamed endpoint still returns something
        return runCatching {
            if (engine == 1) bing(q, n) else searx(searxUrl, q, n)
        }.getOrDefault(emptyList())
    }

    // ------------------------------------------------------------------ bing

    private fun bing(query: String, limit: Int): List<SearchHit> {
        val url = "https://cn.bing.com/search?q=" + URLEncoder.encode(query, "UTF-8") +
            "&count=$limit&setlang=zh-CN"
        val html = http(url) ?: return emptyList()
        val out = ArrayList<SearchHit>()

        val blocks = Regex("<li class=\"b_algo\".*?</li>", RegexOption.DOT_MATCHES_ALL)
            .findAll(html)
        for (b in blocks) {
            val block = b.value
            val link = Regex("<h2[^>]*>.*?<a[^>]+href=\"([^\"]+)\"", RegexOption.DOT_MATCHES_ALL)
                .find(block)?.groupValues?.get(1) ?: continue
            val title = Regex("<h2[^>]*>(.*?)</h2>", RegexOption.DOT_MATCHES_ALL)
                .find(block)?.groupValues?.get(1)
                ?.let { text(it) }.orEmpty()
            val snippet = Regex("<p[^>]*>(.*?)</p>", RegexOption.DOT_MATCHES_ALL)
                .find(block)?.groupValues?.get(1)
                ?.let { text(it) }.orEmpty()
            if (title.isBlank() || !link.startsWith("http")) continue
            out.add(SearchHit(title, link, snippet.take(320)))
            if (out.size >= limit) break
        }
        return out
    }

    // --------------------------------------------------------------- searxng

    private fun searx(base: String, query: String, limit: Int): List<SearchHit> {
        if (base.isBlank()) return emptyList()
        val root = base.trimEnd('/')
        val json = http(root + "/search?q=" + URLEncoder.encode(query, "UTF-8") + "&format=json")
            ?: return emptyList()
        return runCatching {
            val arr = org.json.JSONObject(json).optJSONArray("results") ?: return emptyList()
            val out = ArrayList<SearchHit>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val link = o.optString("url")
                if (link.isBlank()) continue
                out.add(
                    SearchHit(
                        o.optString("title").ifBlank { link },
                        link,
                        o.optString("content").take(320)
                    )
                )
                if (out.size >= limit) break
            }
            out
        }.getOrDefault(emptyList())
    }

    // ------------------------------------------------------------------ page

    /**
     * Grab readable text from a result page.
     *
     * mode 0 = local extraction: drop chrome (nav/footer/scripts), prefer <article>/<main>,
     *          then keep only paragraphs of real length — this alone beats "first 1100 chars
     *          of the raw page", which used to return menus and cookie banners.
     * mode 1 = Jina Reader (r.jina.ai/<url>), which renders the page and returns Markdown;
     *          much better on JS-heavy sites, at the cost of an extra network hop.
     */
    fun fetchPage(url: String, mode: Int = 0, maxChars: Int = 1100): String {
        if (mode == 1) {
            val md = http("https://r.jina.ai/" + url)
            if (md != null && md.length > 120) {
                val clean = md
                    .replace(Regex("!\\[[^\\]]*]\\([^)]*\\)"), " ")
                    .replace(Regex("\\[([^\\]]*)]\\([^)]*\\)"), "$1")
                    .replace(Regex("(?m)^#{1,6}\\s*"), "")
                    .replace(Regex("\\n{2,}"), "\n")
                    .trim()
                if (clean.length > 80) return clean.take(maxChars)
            }
            // fall through to local extraction when the reader is unreachable
        }
        val raw = http(url) ?: return ""
        if (raw.length < 200) return ""
        return readable(raw).take(maxChars)
    }

    private fun readable(raw: String): String {
        var s = Regex(
            "(?is)<(script|style|noscript|template|svg|nav|footer|header|aside|form|iframe)[^>]*>.*?</\\1>"
        ).replace(raw, " ")
        s = Regex("(?is)<!--.*?-->").replace(s, " ")
        Regex("(?is)<article[^>]*>(.*?)</article>").find(s)?.let { s = it.groupValues[1] }
            ?: Regex("(?is)<main[^>]*>(.*?)</main>").find(s)?.let { s = it.groupValues[1] }

        val paragraphs = Regex("(?is)<p[^>]*>(.*?)</p>").findAll(s)
            .map { text(it.groupValues[1]) }
            .filter { it.length >= 24 }
            .toList()
        val body = paragraphs.joinToString("\n").take(6000)
        return if (body.length >= 200) body else text(s).take(3000)
    }

    // ----------------------------------------------------------------- utils

    private fun http(url: String): String? = runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 7000
            readTimeout = 12000
            instanceFollowRedirects = true
            requestMethod = "GET"
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Accept", "text/html,application/json;q=0.9,*/*;q=0.8")
            setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.6")
        }
        try {
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    /** Strip tags + decode the handful of entities that show up in result snippets. */
    private fun text(raw: String): String {
        var s = raw.replace(Regex("<[^>]+>"), " ")
        s = s.replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
        s = Regex("&#(\\d+);").replace(s) { m ->
            m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: ""
        }
        return s.replace(Regex("\\s+"), " ").trim()
    }
}
