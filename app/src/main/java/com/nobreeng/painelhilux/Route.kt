package com.nobreeng.painelhilux

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Um trecho da rota com cor de trânsito (0 livre, 1 lento, 2 muito lento, 3 parado). */
class Seg(val from: Int, val to: Int, val level: Int)

class RouteInfo(
    val points: List<DoubleArray>,   // [lat, lon]
    val seconds: Int,                // tempo estimado (com trânsito se houver chave)
    val delaySeconds: Int,           // atraso por trânsito (0 se não souber)
    val meters: Int,
    val segs: List<Seg>,
    val withTraffic: Boolean,
    val approx: Boolean = false
)

/**
 * Rota e trânsito sem anúncios:
 *  - endereço -> coordenada: Nominatim (OpenStreetMap), grátis
 *  - rota: TomTom (com trânsito ao vivo, precisa de chave grátis) ou OSRM (sem trânsito)
 */
object Route {
    val err = StringBuilder()
    private val CLEAR_OK = listOf("router.project-osrm.org", "routing.openstreetmap.de", "valhalla1.openstreetmap.de")

    private fun causa(e: Throwable): String {
        val sb = StringBuilder()
        var x: Throwable? = e
        var n = 0
        while (x != null && n < 3) { sb.append(x.javaClass.simpleName).append(": ").append((x.message ?: "").take(60)).append(" < "); x = x.cause; n++ }
        return sb.toString()
    }

    private fun once(url: String, sf: javax.net.ssl.SSLSocketFactory?): String {
        val c = URL(url).openConnection() as HttpURLConnection
        if (sf != null && c is javax.net.ssl.HttpsURLConnection) c.sslSocketFactory = sf
        c.connectTimeout = 5000
        c.readTimeout = 9000
        c.setRequestProperty("User-Agent", "PainelHilux/1.0 (carro Hilux)")
        if (c.responseCode != 200) throw java.io.IOException("HTTP " + c.responseCode)
        return c.inputStream.bufferedReader().readText()
    }

    private fun get(url: String): String? {
        val hostFull = url.substringAfter("//").substringBefore("/")
        val host = hostFull.substringBefore(".").take(10)
        try { return once(url, null) } catch (e: Exception) {
            if (e !is javax.net.ssl.SSLException) { err.append(host + " " + causa(e) + "; "); return null }
            err.append(host + " " + causa(e) + "; ")
        }
        // 2a tentativa: só TLS 1.2
        Tls.f12?.let { try { return once(url, it) } catch (e: Exception) { if (e !is javax.net.ssl.SSLException) { err.append(host + " 1.2 " + causa(e) + "; "); return null } } }
        // 3a tentativa (só roteadores, só em último caso): sem criptografia
        if (url.startsWith("https://") && hostFull in CLEAR_OK) {
            try { return once("http://" + url.removePrefix("https://"), null) } catch (e: Exception) { err.append(host + " http " + causa(e) + "; ") }
        }
        return null
    }

    private fun nominatim(q: String, nearLat: Double, nearLon: Double, local: Boolean): DoubleArray? {
        var u = "https://nominatim.openstreetmap.org/search?format=json&limit=1&q=" + URLEncoder.encode(q, "UTF-8")
        if (local) {
            val dv = 1.0
            u += "&countrycodes=br&viewbox=" + (nearLon - dv) + "," + (nearLat + dv) + "," + (nearLon + dv) + "," + (nearLat - dv)
        }
        val body = get(u) ?: return null
        return try {
            val a = org.json.JSONArray(body)
            if (a.length() == 0) null else {
                val o = a.getJSONObject(0)
                doubleArrayOf(o.getString("lat").toDouble(), o.getString("lon").toDouble())
            }
        } catch (e: Exception) { null }
    }

    private fun photon(q: String, nearLat: Double, nearLon: Double): DoubleArray? {
        val u = "https://photon.komoot.io/api/?limit=1&lat=" + nearLat + "&lon=" + nearLon + "&q=" + URLEncoder.encode(q, "UTF-8")
        val body = get(u) ?: return null
        return try {
            val f = JSONObject(body).getJSONArray("features")
            if (f.length() == 0) null else {
                val c = f.getJSONObject(0).getJSONObject("geometry").getJSONArray("coordinates")
                doubleArrayOf(c.getDouble(1), c.getDouble(0))
            }
        } catch (e: Exception) { null }
    }

    /** Aceita "lat,lon" direto; senão tenta Geocoder do Android (Google) e depois OpenStreetMap. */
    fun geocode(ctx: android.content.Context, text: String, nearLat: Double, nearLon: Double): DoubleArray? {
        val m = Regex("^\\s*(-?\\d+(\\.\\d+)?)\\s*,\\s*(-?\\d+(\\.\\d+)?)\\s*$").find(text)
        if (m != null) return doubleArrayOf(m.groupValues[1].toDouble(), m.groupValues[3].toDouble())
        val q = text.trim()
        fun km(p: DoubleArray): Double {
            val kx = 111.32 * Math.cos(Math.toRadians(nearLat))
            return Math.hypot((p[1] - nearLon) * kx, (p[0] - nearLat) * 110.54)
        }
        var gcand: DoubleArray? = null
        try {
            if (android.location.Geocoder.isPresent()) {
                val g = android.location.Geocoder(ctx, java.util.Locale("pt", "BR"))
                @Suppress("DEPRECATION")
                val l = g.getFromLocationName(q, 1, nearLat - 1.0, nearLon - 1.0, nearLat + 1.0, nearLon + 1.0)
                if (l != null && l.isNotEmpty()) return doubleArrayOf(l[0].latitude, l[0].longitude)
                // sem limite de área: escolhe o resultado mais perto do carro
                @Suppress("DEPRECATION")
                val l2 = g.getFromLocationName(q, 8)
                gcand = l2?.map { doubleArrayOf(it.latitude, it.longitude) }?.minByOrNull { km(it) }
                if (gcand != null && km(gcand) < 150) return gcand
            }
        } catch (e: Exception) { }
        nominatim(q, nearLat, nearLon, true)?.let { return it }
        photon(q, nearLat, nearLon)?.let { if (km(it) < 150) return it }
        nominatim(q, nearLat, nearLon, false)?.let { if (km(it) < 150) return it }
        gcand?.let { return it }
        photon(q, nearLat, nearLon)?.let { return it }
        // tenta de novo sem número/complemento: "Rua X, 123, apto 4" -> "Rua X"
        val simple = q.split(",").take(1).joinToString("").replace(Regex("\\d+"), "").trim()
        if (simple.length > 4 && simple != q) {
            nominatim(simple + ", " + q.split(",").drop(2).joinToString(","), nearLat, nearLon, true)?.let { return it }
            photon(simple, nearLat, nearLon)?.let { return it }
        }
        return null
    }

    fun route(from: DoubleArray, to: DoubleArray, tomtomKey: String): RouteInfo? {
        err.setLength(0)
        if (tomtomKey.isNotEmpty()) {
            val r = tomtom(from, to, tomtomKey)
            if (r != null) return r
        }
        osrm("https://router.project-osrm.org/route/v1/driving/", from, to)?.let { return it }
        osrm("https://routing.openstreetmap.de/routed-car/route/v1/driving/", from, to)?.let { return it }
        valhalla(from, to)?.let { return it }
        return straight(from, to)
    }

    private fun valhalla(from: DoubleArray, to: DoubleArray): RouteInfo? {
        val j = "{\"locations\":[{\"lat\":" + from[0] + ",\"lon\":" + from[1] + "},{\"lat\":" + to[0] + ",\"lon\":" + to[1] + "}],\"costing\":\"auto\",\"directions_options\":{\"units\":\"kilometers\"}}"
        val body = get("https://valhalla1.openstreetmap.de/route?json=" + URLEncoder.encode(j, "UTF-8")) ?: return null
        return try {
            val tr = JSONObject(body).getJSONObject("trip")
            val sm = tr.getJSONObject("summary")
            val enc = tr.getJSONArray("legs").getJSONObject(0).getString("shape")
            val pts = ArrayList<DoubleArray>()
            var i = 0; var lat = 0; var lon = 0
            while (i < enc.length) {
                var sh = 0; var res = 0; var b: Int
                do { b = enc[i++].code - 63; res = res or ((b and 31) shl sh); sh += 5 } while (b >= 32)
                lat += if (res and 1 != 0) (res shr 1).inv() else res shr 1
                sh = 0; res = 0
                do { b = enc[i++].code - 63; res = res or ((b and 31) shl sh); sh += 5 } while (b >= 32)
                lon += if (res and 1 != 0) (res shr 1).inv() else res shr 1
                pts.add(doubleArrayOf(lat / 1e6, lon / 1e6))
            }
            RouteInfo(pts, sm.getDouble("time").toInt(), 0, (sm.getDouble("length") * 1000).toInt(), emptyList(), false)
        } catch (e: Exception) { null }
    }

    /** Último recurso: linha reta com tempo estimado a 40 km/h, só para mostrar o destino no mapa. */
    private fun straight(from: DoubleArray, to: DoubleArray): RouteInfo {
        val dLat = Math.toRadians(to[0] - from[0])
        val dLon = Math.toRadians(to[1] - from[1])
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) + Math.cos(Math.toRadians(from[0])) * Math.cos(Math.toRadians(to[0])) * Math.sin(dLon / 2) * Math.sin(dLon / 2)
        val m = (6371000 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a)) * 1.3).toInt()
        return RouteInfo(listOf(from, to), (m / 11.1).toInt(), 0, m, emptyList(), false, true)
    }

    private fun osrm(base: String, from: DoubleArray, to: DoubleArray): RouteInfo? {
        val u = base + from[1] + "," + from[0] + ";" + to[1] + "," + to[0] +
            "?overview=full&geometries=geojson"
        val body = get(u) ?: return null
        return try {
            val r = JSONObject(body).getJSONArray("routes").getJSONObject(0)
            val cs = r.getJSONObject("geometry").getJSONArray("coordinates")
            val pts = ArrayList<DoubleArray>()
            for (i in 0 until cs.length()) {
                val c = cs.getJSONArray(i)
                pts.add(doubleArrayOf(c.getDouble(1), c.getDouble(0)))
            }
            RouteInfo(pts, r.getDouble("duration").toInt(), 0, r.getDouble("distance").toInt(), emptyList(), false)
        } catch (e: Exception) { null }
    }

    private fun tomtom(from: DoubleArray, to: DoubleArray, key: String): RouteInfo? {
        val u = "https://api.tomtom.com/routing/1/calculateRoute/" + from[0] + "," + from[1] + ":" + to[0] + "," + to[1] +
            "/json?key=" + URLEncoder.encode(key, "UTF-8") +
            "&traffic=true&travelMode=car&routeRepresentation=polyline&computeTravelTimeFor=all&sectionType=traffic"
        val body = get(u) ?: return null
        return try {
            val r = JSONObject(body).getJSONArray("routes").getJSONObject(0)
            val sum = r.getJSONObject("summary")
            val pts = ArrayList<DoubleArray>()
            val legs = r.getJSONArray("legs")
            for (l in 0 until legs.length()) {
                val ps = legs.getJSONObject(l).getJSONArray("points")
                for (i in 0 until ps.length()) {
                    val p = ps.getJSONObject(i)
                    pts.add(doubleArrayOf(p.getDouble("latitude"), p.getDouble("longitude")))
                }
            }
            val segs = ArrayList<Seg>()
            val secs = r.optJSONArray("sections")
            if (secs != null) for (i in 0 until secs.length()) {
                val s = secs.getJSONObject(i)
                if (s.optString("sectionType") != "TRAFFIC") continue
                val cat = s.optString("simpleCategory")
                if (cat != "JAM" && cat != "ROAD_WORK" && cat != "ROAD_CLOSURE") continue
                val mag = s.optInt("magnitudeOfDelay", 1)
                segs.add(Seg(s.getInt("startPointIndex"), s.getInt("endPointIndex"), if (mag >= 3) 3 else if (mag == 2) 2 else 1))
            }
            try { segs.addAll(0, flowSegs(pts, key)) } catch (e: Throwable) { }
            RouteInfo(pts, sum.getInt("travelTimeInSeconds"), sum.optInt("trafficDelayInSeconds", 0), sum.getInt("lengthInMeters"), segs, true)
        } catch (e: Exception) { null }
    }


    private fun tileBytes(url: String): ByteArray? {
        for (sf in listOf<javax.net.ssl.SSLSocketFactory?>(null, Tls.f12)) {
            try {
                val c = URL(url).openConnection() as HttpURLConnection
                if (sf != null && c is javax.net.ssl.HttpsURLConnection) c.sslSocketFactory = sf
                c.connectTimeout = 5000; c.readTimeout = 9000
                c.setRequestProperty("User-Agent", "PainelHilux/1.0 (carro Hilux)")
                if (c.responseCode != 200) return null
                return c.inputStream.readBytes()
            } catch (e: Exception) { if (e !is javax.net.ssl.SSLException) return null }
        }
        return null
    }

    /** Cor do trânsito em volta de cada ponto da rota, lida dos azulejos de fluxo da TomTom (como no Google). */
    private fun flowSegs(pts: List<DoubleArray>, key: String): List<Seg> {
        val z = 14
        val n = 1 shl z
        val cache = HashMap<String, android.graphics.Bitmap?>()
        fun tile(x: Int, y: Int): android.graphics.Bitmap? = cache.getOrPut("$x/$y") {
            val b = tileBytes("https://api.tomtom.com/traffic/map/4/tile/flow/relative/$z/$x/$y.png?key=" + URLEncoder.encode(key, "UTF-8") + "&thickness=12")
            if (b == null) null else android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size)
        }
        fun level(lat: Double, lon: Double): Int {
            val fx = (lon + 180.0) / 360.0 * n
            val rl = Math.toRadians(lat)
            val fy = (1.0 - Math.log(Math.tan(rl) + 1.0 / Math.cos(rl)) / Math.PI) / 2.0 * n
            val tx = fx.toInt(); val ty = fy.toInt()
            val bm = tile(tx, ty) ?: return 0
            val px = ((fx - tx) * bm.width).toInt(); val py = ((fy - ty) * bm.height).toInt()
            var worst = 0
            val hsv = FloatArray(3)
            for (dx in -3..3) for (dy in -3..3) {
                val x = px + dx; val y = py + dy
                if (x < 0 || y < 0 || x >= bm.width || y >= bm.height) continue
                val c = bm.getPixel(x, y)
                if ((c ushr 24) < 160) continue
                android.graphics.Color.colorToHSV(c, hsv)
                if (hsv[1] < 0.35f) continue
                val h = hsv[0]
                val lv = when {
                    h in 75f..170f -> 0
                    h in 40f..75f -> 1
                    h in 18f..40f -> 2
                    else -> 3
                }
                if (lv > worst) worst = lv
            }
            return worst
        }
        val out = ArrayList<Seg>()
        var curLv = 0; var start = 0; var acc = 0.0
        var lastSample = 0
        val lv = IntArray(pts.size)
        var i = 0
        while (i < pts.size) {
            lv[i] = level(pts[i][0], pts[i][1])
            // pula ~80 m entre amostras
            var j = i + 1; var d = 0.0
            while (j < pts.size && d < 80.0) { d += Math.hypot((pts[j][0] - pts[j-1][0]) * 110540.0, (pts[j][1] - pts[j-1][1]) * 111320.0 * Math.cos(Math.toRadians(pts[j][0]))); j++ }
            for (k in i + 1 until Math.min(j, pts.size)) lv[k] = lv[i]
            i = Math.max(j, i + 1)
        }
        for (k in pts.indices) {
            if (lv[k] != curLv) {
                if (curLv > 0 && k - 1 > start) out.add(Seg(start, k - 1, curLv))
                curLv = lv[k]; start = k
            }
        }
        if (curLv > 0 && pts.size - 1 > start) out.add(Seg(start, pts.size - 1, curLv))
        return out
    }

    /** Limite de velocidade (km/h) da via mais próxima, do OpenStreetMap. */
    fun speedLimit(lat: Double, lon: Double): Int? {
        val q = "[out:json][timeout:8];way(around:25," + lat + "," + lon + ")[highway][maxspeed];out tags 3;"
        val body = get("https://overpass-api.de/api/interpreter?data=" + URLEncoder.encode(q, "UTF-8")) ?: return null
        return try {
            val el = JSONObject(body).getJSONArray("elements")
            for (i in 0 until el.length()) {
                val ms = el.getJSONObject(i).getJSONObject("tags").optString("maxspeed")
                val n = Regex("\\d+").find(ms)?.value?.toIntOrNull()
                if (n != null && n in 10..130) return n
            }
            null
        } catch (e: Exception) { null }
    }
}
