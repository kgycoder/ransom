package com.xware.app

import android.content.Context
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.Charsets

/**
 * C# WebView2 백엔드를 대체하는 Android JavascriptInterface
 * JS에서 window.AndroidBridge.postMessage(json) 으로 호출
 */
class XWareBridge(
    private val context: Context,
    private val webView: WebView
) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    // ── 진입점: JS → Kotlin ───────────────────────────────────────
    @JavascriptInterface
    fun postMessage(json: String) {
        scope.launch {
            try {
                val msg  = JSONObject(json)
                val type = msg.getString("type")
                val id   = msg.optString("id", "0")

                when (type) {
                    "search"       -> handleSearch(msg.optString("query"), id)
                    "suggest"      -> handleSuggest(msg.optString("query"), id)
                    "fetchLyrics"  -> handleFetchLyrics(
                        msg.optString("title"),
                        msg.optString("channel"),
                        msg.optDouble("duration", 0.0),
                        id
                    )
                    "close"        -> withContext(Dispatchers.Main) {
                        (context as? android.app.Activity)?.moveTaskToBack(true)
                    }
                    // 안드로이드에서 불필요한 메시지는 무시
                    "drag", "minimize", "maximize",
                    "overlayMode", "overlayLyrics", "setTitle" -> Unit
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    // ════════════════════════════════════════════════════════════
    //  YouTube InnerTube 검색
    // ════════════════════════════════════════════════════════════
    private suspend fun handleSearch(query: String, callbackId: String) {
        try {
            val url  = "https://www.youtube.com/youtubei/v1/search" +
                       "?key=AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8&prettyPrint=false"
            val body = JSONObject().apply {
                put("context", JSONObject().apply {
                    put("client", JSONObject().apply {
                        put("clientName",    "WEB")
                        put("clientVersion", "2.20240101.00.00")
                        put("hl", "ko"); put("gl", "KR")
                    })
                })
                put("query",  query)
                put("params", "EgIQAQ==")
            }.toString()

            val response = httpPost(url, body, mapOf(
                "Content-Type"              to "application/json; charset=UTF-8",
                "X-YouTube-Client-Name"     to "1",
                "X-YouTube-Client-Version"  to "2.20240101.00.00",
                "Origin"                    to "https://www.youtube.com",
                "Referer"                   to "https://www.youtube.com/"
            ))

            val tracks = parseSearchResults(response)
            sendToJs(JSONObject().apply {
                put("type", "searchResult"); put("id", callbackId)
                put("success", true);        put("tracks", tracks)
            })
        } catch (e: Exception) {
            sendToJs(JSONObject().apply {
                put("type", "searchResult"); put("id", callbackId)
                put("success", false);       put("error", e.message ?: "검색 실패")
            })
        }
    }

    private fun parseSearchResults(json: String): JSONArray {
        val result = JSONArray()
        try {
            val doc      = JSONObject(json)
            val sections = doc
                .getJSONObject("contents")
                .getJSONObject("twoColumnSearchResultsRenderer")
                .getJSONObject("primaryContents")
                .getJSONObject("sectionListRenderer")
                .getJSONArray("contents")

            outer@ for (si in 0 until sections.length()) {
                val sec   = sections.getJSONObject(si)
                val items = sec.optJSONObject("itemSectionRenderer")
                              ?.optJSONArray("contents") ?: continue

                for (ii in 0 until items.length()) {
                    val vr = items.getJSONObject(ii).optJSONObject("videoRenderer") ?: continue
                    val id = vr.optString("videoId", "").ifEmpty { continue }

                    val title = vr.optJSONObject("title")
                        ?.optJSONArray("runs")?.optJSONObject(0)
                        ?.optString("text", "") ?: ""

                    val channel = runCatching {
                        (vr.optJSONObject("ownerText") ?: vr.optJSONObject("shortBylineText"))
                            ?.getJSONArray("runs")?.getJSONObject(0)?.getString("text") ?: ""
                    }.getOrDefault("")

                    val durStr = vr.optJSONObject("lengthText")?.optString("simpleText", "") ?: ""
                    val dur    = parseDuration(durStr)

                    if (!isMusicVideo(title, channel, dur)) continue

                    result.put(JSONObject().apply {
                        put("id",      id)
                        put("title",   title)
                        put("channel", channel)
                        put("dur",     dur)
                        put("thumb",   "https://i.ytimg.com/vi/$id/mqdefault.jpg")
                    })
                    if (result.length() >= 20) break@outer
                }
            }
        } catch (e: Exception) { e.printStackTrace() }
        return result
    }

    private fun isMusicVideo(title: String, channel: String, dur: Int): Boolean {
        val t = title.lowercase(); val c = channel.lowercase()
        return c.contains("vevo")   || c.contains("topic")  || c.contains("music")   ||
               c.contains("record") || c.contains("entert") || c.contains("official") ||
               t.contains("official") || t.contains("mv")   || t.contains("m/v") ||
               t.contains("music video") || t.contains("audio") ||
               t.contains("lyrics") || t.contains("lyric") ||
               t.contains("live")   || t.contains("performance") ||
               dur >= 60
    }

    private fun parseDuration(s: String): Int {
        if (s.isEmpty()) return 0
        val p = s.split(":")
        return runCatching {
            when (p.size) {
                3    -> p[0].toInt() * 3600 + p[1].toInt() * 60 + p[2].toInt()
                2    -> p[0].toInt() * 60   + p[1].toInt()
                else -> 0
            }
        }.getOrDefault(0)
    }

    // ════════════════════════════════════════════════════════════
    //  YouTube 자동완성 제안
    // ════════════════════════════════════════════════════════════
    private suspend fun handleSuggest(query: String, callbackId: String) {
        try {
            val enc = URLEncoder.encode(query, "UTF-8")
            val url = "https://suggestqueries.google.com/complete/search" +
                      "?client=firefox&ds=yt&q=$enc&hl=ko"
            val raw = httpGet(url)
            val arr         = JSONArray(raw)
            val suggestions = JSONArray()
            if (arr.length() > 1) {
                val items = arr.getJSONArray(1)
                for (i in 0 until minOf(items.length(), 8))
                    suggestions.put(items.getString(i))
            }
            sendToJs(JSONObject().apply {
                put("type", "suggestResult"); put("id", callbackId)
                put("success", true);         put("suggestions", suggestions)
            })
        } catch (e: Exception) {
            sendToJs(JSONObject().apply {
                put("type", "suggestResult"); put("id", callbackId)
                put("success", false);        put("suggestions", JSONArray())
            })
        }
    }

    // ════════════════════════════════════════════════════════════
    //  lrclib.net 가사 조회
    // ════════════════════════════════════════════════════════════
    private suspend fun handleFetchLyrics(
        title: String, channel: String, duration: Double, callbackId: String
    ) {
        try {
            val ct = cleanTitle(title)
            val ca = cleanArtist(channel)

            var results = searchLrclib("$ct $ca")
            if (results.length() == 0) results = searchLrclib(ct)

            if (results.length() == 0) {
                sendLyricsResult(callbackId, false, JSONArray()); return
            }

            // 재생 시간과 가장 비슷한 LRC 선택
            data class Cand(val lrc: String, val dur: Double)
            val candidates = mutableListOf<Cand>()
            for (i in 0 until results.length()) {
                val item = results.getJSONObject(i)
                val lrc  = item.optString("syncedLyrics", "").ifBlank { continue }
                val ld   = getLrcLastTimestamp(lrc).let { if (it <= 0) item.optDouble("duration", 0.0) else it }
                candidates += Cand(lrc, ld)
            }

            if (candidates.isEmpty()) { sendLyricsResult(callbackId, false, JSONArray()); return }

            val best = if (duration > 0)
                candidates.filter { it.dur > 0 }.minByOrNull { Math.abs(it.dur - duration) }?.lrc
                    ?: candidates[0].lrc
            else candidates[0].lrc

            sendLyricsResult(callbackId, true, parseLrc(best))

        } catch (e: Exception) {
            sendLyricsResult(callbackId, false, JSONArray())
        }
    }

    private fun sendLyricsResult(id: String, success: Boolean, lines: JSONArray) =
        sendToJs(JSONObject().apply {
            put("type", "lyricsResult"); put("id", id)
            put("success", success);     put("lines", lines)
        })

    private suspend fun searchLrclib(query: String): JSONArray = try {
        val enc = URLEncoder.encode(query, "UTF-8")
        JSONArray(httpGet("https://lrclib.net/api/search?q=$enc",
            mapOf("User-Agent" to "XWare Android/1.0")))
    } catch (e: Exception) { JSONArray() }

    private fun getLrcLastTimestamp(lrc: String): Double {
        val re = Regex("""^\[(\d+):(\d+)\.(\d+)\]""")
        return lrc.split("\n").mapNotNull { re.find(it.trim()) }
            .maxOfOrNull { m ->
                val ms = m.groupValues[3].padEnd(3, '0').take(3).toInt()
                m.groupValues[1].toInt() * 60.0 + m.groupValues[2].toInt() + ms / 1000.0
            } ?: 0.0
    }

    private fun parseLrc(lrc: String): JSONArray {
        val re   = Regex("""^\[(\d+):(\d+)\.(\d+)\](.*)""")
        val list = lrc.split("\n").mapNotNull { line ->
            val m = re.find(line.trim()) ?: return@mapNotNull null
            val ms = m.groupValues[3].padEnd(3, '0').take(3).toInt()
            val t  = m.groupValues[1].toInt() * 60.0 + m.groupValues[2].toInt() + ms / 1000.0
            val tx = m.groupValues[4].trim().ifEmpty { return@mapNotNull null }
            Pair(t, tx)
        }.sortedBy { it.first }

        val result = JSONArray()
        list.forEachIndexed { i, (start, text) ->
            val end = if (i + 1 < list.size) list[i + 1].first else start + 5.0
            result.put(JSONObject().apply {
                put("start", start); put("end", end); put("text", text)
            })
        }
        return result
    }

    // ── 제목 / 아티스트 정제 ──────────────────────────────────────
    private fun cleanTitle(t: String): String {
        var r = t
        r = r.replace(Regex("""\((?:official|mv|m/v|video|audio|lyrics?|visualizer|live|hd|4k)[^)]*\)""",
            RegexOption.IGNORE_CASE), "").trim()
        r = r.replace(Regex("""\[(?:official|mv|m/v|video|audio|lyrics?|visualizer|live|hd|4k)[^\]]*\]""",
            RegexOption.IGNORE_CASE), "").trim()
        r = r.replace(Regex("""\s*[-|]\s*(official|mv|lyrics?|audio|video)\s*$""",
            RegexOption.IGNORE_CASE), "").trim()
        r = r.replace(Regex("""\s*[\(\[]?feat\..*$""",
            RegexOption.IGNORE_CASE), "").trim()
        return r
    }

    private fun cleanArtist(c: String): String {
        var r = c
        r = r.replace(Regex("""\s*[-·]\s*Topic\s*$""",   RegexOption.IGNORE_CASE), "").trim()
        r = r.replace(Regex("""VEVO$""",                  RegexOption.IGNORE_CASE), "").trim()
        r = r.replace(Regex("""\s*(Records|Entertainment|Music|Official)\s*$""",
            RegexOption.IGNORE_CASE), "").trim()
        return r
    }

    // ════════════════════════════════════════════════════════════
    //  HTTP 유틸
    // ════════════════════════════════════════════════════════════
    private fun httpGet(url: String, headers: Map<String, String> = emptyMap()): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("User-Agent",
                "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 Chrome/120 Safari/537.36")
            setRequestProperty("Accept-Language", "ko-KR,ko;q=0.9")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
            connectTimeout = 15_000; readTimeout = 15_000
        }
        return BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
    }

    private fun httpPost(url: String, body: String, headers: Map<String, String>): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("User-Agent",
                "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 Chrome/120 Safari/537.36")
            setRequestProperty("Accept-Language", "ko-KR,ko;q=0.9")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
            connectTimeout = 15_000; readTimeout = 15_000
        }
        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body) }
        return BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
    }

    // ── Kotlin → JS 응답 전송 ──────────────────────────────────────
    private fun sendToJs(payload: JSONObject) {
        val encoded = Base64.encodeToString(
            payload.toString().toByteArray(Charsets.UTF_8),
            Base64.NO_WRAP
        )
        webView.post {
            webView.evaluateJavascript(
                "window.__xw && window.__xw(atob('$encoded'))", null)
        }
    }

    fun cleanup() { scope.cancel() }
}
