package br.com.ondaverde.nav

import br.com.ondaverde.data.GeoPoint
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object Geo {
    private const val R = 6_371_000.0

    fun distance(a: GeoPoint, b: GeoPoint): Double {
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val h = sin(dLat / 2).let { it * it } +
            cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2).let { it * it }
        return 2 * R * atan2(sqrt(h), sqrt(1 - h))
    }

    /** Azimute de a para b, em graus [0, 360). */
    fun bearing(a: GeoPoint, b: GeoPoint): Double {
        val la1 = Math.toRadians(a.lat)
        val la2 = Math.toRadians(b.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val y = sin(dLon) * cos(la2)
        val x = cos(la1) * sin(la2) - sin(la1) * cos(la2) * cos(dLon)
        return (Math.toDegrees(atan2(y, x)) + 360) % 360
    }

    data class SegmentProjection(val fraction: Double, val distanceM: Double, val point: GeoPoint)

    /** Projeta p no segmento a–b (aproximação plana local, ótima para < 1 km). */
    fun project(p: GeoPoint, a: GeoPoint, b: GeoPoint): SegmentProjection {
        val k = cos(Math.toRadians(p.lat))
        val ax = a.lon * k; val ay = a.lat
        val bx = b.lon * k; val by = b.lat
        val px = p.lon * k; val py = p.lat
        val dx = bx - ax; val dy = by - ay
        val len2 = dx * dx + dy * dy
        val t = if (len2 == 0.0) 0.0 else (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0.0, 1.0)
        val q = GeoPoint(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t)
        return SegmentProjection(t, distance(p, q), q)
    }

    /** Decodifica polyline com precisão 6 (formato do Valhalla). */
    fun decodePolyline6(encoded: String): List<GeoPoint> {
        val out = ArrayList<GeoPoint>()
        var i = 0; var lat = 0L; var lon = 0L
        while (i < encoded.length) {
            var shift = 0; var result = 0L; var b: Int
            do { b = encoded[i++].code - 63; result = result or ((b and 0x1f).toLong() shl shift); shift += 5 } while (b >= 0x20)
            lat += if (result and 1L != 0L) (result shr 1).inv() else result shr 1
            shift = 0; result = 0L
            do { b = encoded[i++].code - 63; result = result or ((b and 0x1f).toLong() shl shift); shift += 5 } while (b >= 0x20)
            lon += if (result and 1L != 0L) (result shr 1).inv() else result shr 1
            out.add(GeoPoint(lat / 1e6, lon / 1e6))
        }
        return out
    }
}
