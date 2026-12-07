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
    val withTraffic: Boolean
)

/**
 * Rota e trânsito sem anúncios:
 *  - endereço -> coordenada: Nominatim (OpenStreetMap), grátis
 *  - rota: TomTom (com trânsito ao vivo, precisa de chave grátis) ou OSRM (sem trânsito)
 */
object Route {
    private fun get(url: String): String? {
        return try {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 8000
            c.readTimeout = 12000
            c.setRequestProperty("User-Agent", "PainelHilux/1.0")
            if (c.responseCode != 200) null else c.inputStream.bufferedReader().readText()
        } catch (e: Exception) { null }
    }

    /** Aceita "lat,lon" direto ou procura o endereço perto de [nearLat],[nearLon]. */
    fun geocode(text: String, nearLat: Double, nearLon: Double): DoubleArray? {
        val m = Regex("^\\s*(-?\\d+(\\.\\d+)?)\\s*,\\s*(-?\\d+(\\.\\d+)?)\\s*$").find(text)
        if (m != null) return doubleArrayOf(m.groupValues[1].toDouble(), m.groupValues[3].toDouble())
        val dv = 0.6
        val box = (nearLon - dv).toString() + "," + (nearLat + dv) + "," + (nearLon + dv) + "," + (nearLat - dv)
        val u = "https://nominatim.openstreetmap.org/search?format=json&limit=1&countrycodes=br&q=" +
            URLEncoder.encode(text, "UTF-8") + "&viewbox=" + box
        val body = get(u) ?: return null
        return try {
            val a = org.json.JSONArray(body)
            if (a.length() == 0) null else {
                val o = a.getJSONObject(0)
                doubleArrayOf(o.getString("lat").toDouble(), o.getString("lon").toDouble())
            }
        } catch (e: Exception) { null }
    }

    fun route(from: DoubleArray, to: DoubleArray, tomtomKey: String): RouteInfo? {
        if (tomtomKey.isNotEmpty()) {
            val r = tomtom(from, to, tomtomKey)
            if (r != null) return r
        }
        return osrm(from, to)
    }

    private fun osrm(from: DoubleArray, to: DoubleArray): RouteInfo? {
        val u = "https://router.project-osrm.org/route/v1/driving/" + from[1] + "," + from[0] + ";" + to[1] + "," + to[0] +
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
                if (cat != "JAM") continue
                val mag = s.optInt("magnitudeOfDelay", 1)
                segs.add(Seg(s.getInt("startPointIndex"), s.getInt("endPointIndex"), if (mag >= 3) 3 else if (mag == 2) 2 else 1))
            }
            RouteInfo(pts, sum.getInt("travelTimeInSeconds"), sum.optInt("trafficDelayInSeconds", 0), sum.getInt("lengthInMeters"), segs, true)
        } catch (e: Exception) { null }
    }
}
