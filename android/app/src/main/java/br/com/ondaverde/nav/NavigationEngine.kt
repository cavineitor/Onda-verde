package br.com.ondaverde.nav

import br.com.ondaverde.data.GeoPoint
import br.com.ondaverde.data.Route
import br.com.ondaverde.data.TrafficSignal

data class Fix(val point: GeoPoint, val speedMps: Double, val timeMs: Long)

data class UpcomingSignal(
    val signal: TrafficSignal,
    /** distância ao longo da rota até o semáforo (m) */
    val distanceM: Double,
    /** direção de chegada (azimute do trecho da rota no semáforo) */
    val approachBearing: Double,
)

data class NavProgress(
    val snapped: GeoPoint,
    val alongM: Double,
    val remainingM: Double,
    val offRoute: Boolean,
    val maneuverIndex: Int,
    val distanceToManeuverM: Double,
    val nextSignal: UpcomingSignal?,
)

/**
 * Acompanha o progresso numa rota: encaixe no trajeto, próxima manobra,
 * desvio de rota e próximo semáforo à frente. Sem dependências Android.
 */
class NavigationEngine(
    val route: Route,
    signals: List<TrafficSignal>,
    private val offRouteToleranceM: Double = 40.0,
    private val offRouteFixes: Int = 3,
) {
    private val pts = route.points
    private val cum = DoubleArray(pts.size).also { c ->
        for (i in 1 until pts.size) c[i] = c[i - 1] + Geo.distance(pts[i - 1], pts[i])
    }
    val totalM: Double get() = cum.last()

    private val maneuverAlong = route.maneuvers.map { cum[it.beginShapeIndex.coerceIn(0, pts.lastIndex)] }

    /** Semáforos a até 20 m do traçado, com posição ao longo da rota. */
    val signalsOnRoute: List<UpcomingSignal> = signals.mapNotNull { s ->
        var best: Triple<Int, Double, Double>? = null // seg, dist, along
        for (i in 0 until pts.lastIndex) {
            val pr = Geo.project(s.point, pts[i], pts[i + 1])
            if (pr.distanceM < 20 && (best == null || pr.distanceM < best.second)) {
                best = Triple(i, pr.distanceM, cum[i] + pr.fraction * (cum[i + 1] - cum[i]))
            }
        }
        best?.let { (seg, _, along) ->
            UpcomingSignal(s, along, Geo.bearing(pts[seg], pts[seg + 1]))
        }
    }.sortedBy { it.distanceM }

    private var lastSeg = 0
    private var badFixes = 0

    fun update(fix: Fix): NavProgress {
        // busca o segmento mais próximo numa janela à frente do último (evita "pular" p/ trechos paralelos)
        var bestSeg = lastSeg
        var bestProj = Geo.project(fix.point, pts[lastSeg], pts[(lastSeg + 1).coerceAtMost(pts.lastIndex)])
        val end = (lastSeg + 60).coerceAtMost(pts.lastIndex - 1)
        for (i in (lastSeg - 2).coerceAtLeast(0)..end) {
            val pr = Geo.project(fix.point, pts[i], pts[i + 1])
            if (pr.distanceM < bestProj.distanceM) { bestProj = pr; bestSeg = i }
        }
        val off = bestProj.distanceM > offRouteToleranceM
        badFixes = if (off) badFixes + 1 else 0
        if (!off) lastSeg = bestSeg

        val along = cum[bestSeg] + bestProj.fraction * (cum[(bestSeg + 1).coerceAtMost(pts.lastIndex)] - cum[bestSeg])
        val mIdx = maneuverAlong.indexOfFirst { it > along + 5 }.let { if (it < 0) maneuverAlong.lastIndex else it }
        val next = signalsOnRoute.firstOrNull { it.distanceM > along - 5 }
            ?.let { it.copy(distanceM = it.distanceM - along) }

        return NavProgress(
            snapped = bestProj.point,
            alongM = along,
            remainingM = (totalM - along).coerceAtLeast(0.0),
            offRoute = badFixes >= offRouteFixes,
            maneuverIndex = mIdx,
            distanceToManeuverM = (maneuverAlong.getOrElse(mIdx) { totalM } - along).coerceAtLeast(0.0),
            nextSignal = next,
        )
    }
}
