package br.com.ondaverde

import br.com.ondaverde.data.GeoPoint
import br.com.ondaverde.data.LightState
import br.com.ondaverde.data.Maneuver
import br.com.ondaverde.data.Route
import br.com.ondaverde.data.SignalTiming
import br.com.ondaverde.data.TrafficSignal
import br.com.ondaverde.nav.Fix
import br.com.ondaverde.nav.Geo
import br.com.ondaverde.nav.NavigationEngine
import br.com.ondaverde.nav.ProbeDetector
import br.com.ondaverde.nav.UpcomingSignal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavLogicTest {
    // Trecho reto para leste (~1,07 km) a partir do Eixo Monumental, com um semáforo no meio.
    private val a = GeoPoint(-15.7900, -47.9000)
    private val b = GeoPoint(-15.7900, -47.8950)
    private val c = GeoPoint(-15.7900, -47.8900)
    private val route = Route(
        points = listOf(a, b, c),
        maneuvers = listOf(
            Maneuver(1, "Siga para leste", null, null, 0, null),
            Maneuver(4, "Você chegou", "Você chegou ao destino.", null, 2, null),
        ),
        lengthM = 1070.0, durationS = 120.0,
    )
    private val signal = TrafficSignal(1L, GeoPoint(-15.79005, -47.8950))

    @Test fun polyline6() {
        // Exemplo do formato de polyline (Google), escalado para precisão 6.
        val pts = Geo.decodePolyline6("_izlhA~rlgdF_{geC~ywl@_kwzCn`{nI")
        assertEquals(3, pts.size)
        assertEquals(38.5, pts[0].lat, 1e-6); assertEquals(-120.2, pts[0].lon, 1e-6)
        assertEquals(43.252, pts[2].lat, 1e-6); assertEquals(-126.453, pts[2].lon, 1e-6)
    }

    @Test fun distanciaEAzimute() {
        assertEquals(535.0, Geo.distance(a, b), 5.0)
        assertEquals(90.0, Geo.bearing(a, b), 0.5)
    }

    @Test fun progressoESemaforo() {
        val eng = NavigationEngine(route, listOf(signal))
        assertEquals(1, eng.signalsOnRoute.size)
        val p = eng.update(Fix(GeoPoint(-15.79002, -47.8980), 10.0, 0))
        assertTrue(!p.offRoute)
        val next = p.nextSignal!!
        assertEquals(321.0, next.distanceM, 10.0)
        assertEquals(90.0, next.approachBearing, 1.0)
        assertEquals(1, p.maneuverIndex)
    }

    @Test fun desvioDeRotaExigeVariasLeituras() {
        val eng = NavigationEngine(route, emptyList())
        val longe = Fix(GeoPoint(-15.7920, -47.8980), 10.0, 0)
        assertTrue(!eng.update(longe).offRoute)
        assertTrue(!eng.update(longe).offRoute)
        assertTrue(eng.update(longe).offRoute)
    }

    @Test fun detectorParadaEArrancada() {
        val det = ProbeDetector()
        val up = { d: Double -> UpcomingSignal(signal, d, 90.0) }
        assertTrue(det.update(up(60.0), Fix(a, 8.0, 0)).isEmpty())
        val stop = det.update(up(8.0), Fix(a, 0.2, 10_000))
        assertEquals("stop", stop.single().kind)
        assertTrue(det.update(up(8.0), Fix(a, 0.0, 40_000)).isEmpty())
        assertTrue(det.update(up(7.0), Fix(a, 1.2, 50_000)).isEmpty())   // começou a andar
        val go = det.update(up(4.0), Fix(a, 3.5, 51_000))
        assertEquals("green_start", go.single().kind)
        assertEquals(50.0, go.single().tSec, 1e-9)                         // instante da 1ª movimentação
    }

    @Test fun detectorPassagemSemParar() {
        val det = ProbeDetector()
        val up = { d: Double -> UpcomingSignal(signal, d, 90.0) }
        det.update(up(40.0), Fix(a, 12.0, 0))
        val ev = det.update(up(1.0), Fix(a, 12.0, 3_000))
        assertEquals("pass", ev.single().kind)
    }

    @Test fun projecaoDoContador() {
        val t = SignalTiming.Known(nextGreenAtMs = 1_000_000, cycleS = 100.0, greenS = 40.0,
            marginS = 2.0, confidence = "alta", source = "colaborativo", validUntilMs = 0, observations = 30)
        val v = t.at(1_010_000)               // 10 s após abrir
        assertEquals(LightState.GREEN, v.state); assertEquals(30.0, v.secondsToChange, 1e-9)
        val r = t.at(1_050_000)               // 50 s após abrir → vermelho
        assertEquals(LightState.RED, r.state); assertEquals(50.0, r.secondsToChange, 1e-9)
        val antes = t.at(995_000)             // instante anterior à âncora também funciona
        assertEquals(LightState.RED, antes.state); assertEquals(5.0, antes.secondsToChange, 1e-9)
        val semVerde = t.copy(greenS = null).at(1_010_000)
        assertEquals(LightState.UNKNOWN, semVerde.state)
    }

    @Test fun semSemaforoForaDaRota() {
        val longe = TrafficSignal(2L, GeoPoint(-15.7950, -47.8950))
        val eng = NavigationEngine(route, listOf(longe))
        assertNull(eng.update(Fix(a, 5.0, 0)).nextSignal)
    }
}
