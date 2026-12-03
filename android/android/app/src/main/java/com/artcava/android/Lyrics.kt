package com.artcava.android

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt

private const val LRCLIB = "https://lrclib.net/api"
private const val USER_AGENT = "Artcava (https://github.com/kbhankins2012-crypto/Artcava)"

val TITLE_NOISE = Regex(
    """\s*[\(\[][^\)\]]*(official|lyric|video|audio|visuali[sz]er|\bhd\b|4k)[^\)\]]*[\)\]]""",
    RegexOption.IGNORE_CASE
)
private val LRC_TAG = Regex("""\[(\d+):(\d+(?:\.\d+)?)\]""")
private val LRC_WORD = Regex("""<(\d+):(\d+(?:\.\d+)?)>""")

class LrcLine(val time: Double, val text: String, val marks: List<Pair<Double, Int>>)
class LyricsData(val times: DoubleArray, val lines: List<String>, val marks: List<List<Pair<Double, Int>>>)

/** Port of parse_lrc_detailed(): line timestamps plus optional enhanced-LRC inline word times. */
fun parseLrc(text: String): List<LrcLine> {
    val out = ArrayList<LrcLine>()
    for (raw in text.lines()) {
        val tags = LRC_TAG.findAll(raw).toList()
        if (tags.isEmpty()) continue
        val content = LRC_TAG.replace(raw, "")
        val pieces = StringBuilder()
        val marks = ArrayList<Pair<Double, Int>>()
        var chars = 0
        var last = 0
        for (m in LRC_WORD.findAll(content)) {
            val part = content.substring(last, m.range.first)
            pieces.append(part)
            chars += part.length
            marks.add((m.groupValues[1].toInt() * 60 + m.groupValues[2].toDouble()) to chars)
            last = m.range.last + 1
        }
        pieces.append(content.substring(last))
        val rawLine = pieces.toString()
        val leading = rawLine.length - rawLine.trimStart().length
        val line = rawLine.trim()
        var mk: List<Pair<Double, Int>> = marks.map { (t, p) -> t to (p - leading).coerceIn(0, line.length) }
        if ((1 until mk.size).any { mk[it].first < mk[it - 1].first }) mk = emptyList()
        val first = tags[0].groupValues[1].toInt() * 60 + tags[0].groupValues[2].toDouble()
        for (tag in tags) {
            val lt = tag.groupValues[1].toInt() * 60 + tag.groupValues[2].toDouble()
            val delta = lt - first
            var shifted: List<Pair<Double, Int>> = mk.map { (t, p) -> (t + delta) to p }
            if (shifted.isNotEmpty() && shifted[0].second > 0) shifted = listOf(lt to 0) + shifted
            out.add(LrcLine(lt, line, shifted))
        }
    }
    return out.sortedBy { it.time }
}

object Lyrics {
    @Volatile var state = "idle"          // idle | loading | ok | none
    @Volatile var data: LyricsData? = null
    @Volatile var forKey: String? = null

    private var gen = 0
    private val lock = Any()
    private val pool = Executors.newCachedThreadPool { r -> Thread(r).apply { isDaemon = true } }

    /** Start (or drop) the lyric lookup so it matches the current track. Cheap to call every poll. */
    fun ensure(ctx: Context, t: Track?, wanted: Boolean) {
        synchronized(lock) {
            if (!wanted || t == null) {
                if (state != "idle" || forKey != null) {
                    gen++; state = "idle"; data = null; forKey = null
                }
                return
            }
            if (forKey == t.key) return
            gen++
            val g = gen
            forKey = t.key
            state = "loading"
            data = null
            val dir = File(ctx.cacheDir, "lyrics")
            pool.execute {
                val parsed = try { load(dir, t) } catch (e: Exception) { null }
                synchronized(lock) {
                    if (g != gen) return@execute
                    if (parsed != null && parsed.isNotEmpty()) {
                        data = LyricsData(
                            DoubleArray(parsed.size) { parsed[it].time },
                            parsed.map { it.text },
                            parsed.map { it.marks }
                        )
                        state = "ok"
                    } else {
                        state = "none"
                    }
                }
            }
        }
    }

    private fun sha1(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun load(dir: File, t: Track): List<LrcLine>? {
        val key = listOf(t.artist, t.title, t.album, t.length.roundToInt().toString()).joinToString("\u001f")
        val file = File(dir, sha1(key) + ".lrc")
        var text: String? = try { if (file.exists()) file.readText() else null } catch (e: Exception) { null }
        if (text == null) {
            text = fetchSynced(t.artist, t.title, t.album, t.length)
            if (text != null) {
                try { dir.mkdirs(); file.writeText(text) } catch (e: Exception) {}
            }
        }
        return text?.let { parseLrc(it) }
    }

    private fun httpJson(path: String, params: Map<String, String>): Any? {
        val q = params.entries.joinToString("&") {
            URLEncoder.encode(it.key, "UTF-8") + "=" + URLEncoder.encode(it.value, "UTF-8")
        }
        val conn = URL("$LRCLIB/$path?$q").openConnection() as HttpURLConnection
        conn.connectTimeout = 6000
        conn.readTimeout = 6000
        conn.setRequestProperty("User-Agent", USER_AGENT)
        try {
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            return JSONTokener(body).nextValue()
        } finally {
            conn.disconnect()
        }
    }

    private fun synced(o: JSONObject?): String? =
        if (o == null || o.isNull("syncedLyrics")) null else o.optString("syncedLyrics").takeIf { it.isNotBlank() }

    private fun fetchSynced(artistIn: String, title: String, album: String, length: Double): String? {
        val artist = artistIn.replace(Regex("\\s*-\\s*Topic$"), "").trim()
        val cands = ArrayList<Pair<String, String>>()
        fun add(a: String, t: String) {
            val tt = TITLE_NOISE.replace(t, "").trim()
            if (a.isNotEmpty() && tt.isNotEmpty() && (a to tt) !in cands) cands.add(a to tt)
        }
        add(artist, title)
        add(artist.split(",")[0].trim(), title)
        val dash = title.indexOf(" - ")
        if (dash >= 0) add(title.substring(0, dash).trim(), title.substring(dash + 3))
        if (cands.isEmpty()) return null

        if (album.isNotEmpty() && length > 0) {
            for ((a, t) in cands) {
                try {
                    val d = httpJson("get", mapOf(
                        "artist_name" to a, "track_name" to t,
                        "album_name" to album, "duration" to length.roundToInt().toString()
                    )) as? JSONObject
                    val s = synced(d)
                    if (s != null) return s
                } catch (e: Exception) {}
            }
        }
        for ((a, t) in cands) {
            for (params in listOf(mapOf("track_name" to t, "artist_name" to a), mapOf("q" to "$a $t"))) {
                val results = (try { httpJson("search", params) as? JSONArray } catch (e: Exception) { null }) ?: continue
                val ok = ArrayList<JSONObject>()
                for (k in 0 until results.length()) {
                    val o = results.optJSONObject(k) ?: continue
                    if (synced(o) != null) ok.add(o)
                }
                if (length > 0) {
                    ok.sortBy { abs(it.optDouble("duration", 0.0) - length) }
                    if (ok.isNotEmpty() && abs(ok[0].optDouble("duration", 0.0) - length) <= 10) return synced(ok[0])
                } else if (ok.isNotEmpty()) {
                    return synced(ok[0])
                }
            }
        }
        return null
    }
}
