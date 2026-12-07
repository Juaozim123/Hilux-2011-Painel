package com.nobreeng.painelhilux

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Letras sincronizadas pelo LRCLIB (gratuito, sem chave e sem anúncios). */
object Lyrics {
    class Line(val ms: Long, val text: String)

    fun fetch(artist: String, title: String): List<Line> {
        return try {
            val u = "https://lrclib.net/api/get?artist_name=" + URLEncoder.encode(artist, "UTF-8") +
                "&track_name=" + URLEncoder.encode(title, "UTF-8")
            val c = URL(u).openConnection() as HttpURLConnection
            c.connectTimeout = 6000
            c.readTimeout = 6000
            c.setRequestProperty("User-Agent", "PainelHilux/1.0")
            if (c.responseCode != 200) return emptyList()
            val j = JSONObject(c.inputStream.bufferedReader().readText())
            parse(j.optString("syncedLyrics", ""))
        } catch (e: Exception) { emptyList() }
    }

    private fun parse(s: String): List<Line> {
        val out = ArrayList<Line>()
        val re = Regex("\\[(\\d+):(\\d+)(?:[.:](\\d+))?\\](.*)")
        for (l in s.lines()) {
            val m = re.matchEntire(l.trim()) ?: continue
            val min = m.groupValues[1].toLong()
            val sec = m.groupValues[2].toLong()
            val fr = m.groupValues[3]
            val ms = if (fr.isEmpty()) 0L else (fr.padEnd(3, '0').take(3).toLong())
            val t = m.groupValues[4].trim()
            if (t.isNotEmpty()) out.add(Line((min * 60 + sec) * 1000 + ms, t))
        }
        return out
    }

    fun at(lines: List<Line>, pos: Long): String {
        var cur = ""
        for (l in lines) { if (l.ms <= pos) cur = l.text else break }
        return cur
    }
}
