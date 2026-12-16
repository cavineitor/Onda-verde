package br.com.ondaverde.data

import br.com.ondaverde.BuildConfig
import br.com.ondaverde.nav.ProbeEvent
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.math.ceil
import kotlin.math.min

/** Acesso à API Onda Verde (semáforos e tempos). */
class SignalRepository(private val baseUrl: String = BuildConfig.API_URL) {

    /** Diferença (ms) entre o relógio do servidor e o do aparelho. */
    @Volatile var serverOffsetMs: Long = 0
        private set

    fun serverNowMs(): Long = System.currentTimeMillis() + serverOffsetMs

    /** Semáforos no retângulo; divide em blocos de 0,5° (limite da API). */
    suspend fun signalsIn(s: Double, w: Double, n: Double, e: Double): List<TrafficSignal> {
        val out = LinkedHashMap<Long, TrafficSignal>()
        val rows = ceil((n - s) / 0.5).toInt().coerceAtLeast(1)
        val cols = ceil((e - w) / 0.5).toInt().coerceAtLeast(1)
        for (r in 0 until rows) for (c in 0 until cols) {
            val bs = s + r * 0.5; val bw = w + c * 0.5
            val res = Http.get("$baseUrl/v1/signals?s=$bs&w=$bw&n=${min(n, bs + 0.5)}&e=${min(e, bw + 0.5)}")
            (res["signals"] as? JsonArray).orEmpty().forEach { j ->
                val id = j["id"].dbl?.toLong() ?: return@forEach
                out[id] = TrafficSignal(id, GeoPoint(j["lat"].dbl ?: return@forEach, j["lon"].dbl ?: return@forEach))
            }
        }
        return out.values.toList()
    }

    suspend fun state(signalId: Long, approachBearing: Double): SignalTiming {
        val t0 = System.currentTimeMillis()
        val r = Http.get("$baseUrl/v1/signals/$signalId/state?bearing=${approachBearing.coerceIn(0.0, 359.9)}")
        val t1 = System.currentTimeMillis()
        r["server_now"].dbl?.let { serverOffsetMs = (it * 1000).toLong() - (t0 + t1) / 2 }

        if ((r["available"] as? JsonPrimitive)?.content != "true") {
            return SignalTiming.Unavailable(r["reason"].str ?: "sem dados")
        }
        return SignalTiming.Known(
            nextGreenAtMs = ((r["next_green_at"].dbl ?: return SignalTiming.Unavailable("resposta inválida")) * 1000).toLong(),
            cycleS = r["cycle_s"].dbl ?: return SignalTiming.Unavailable("resposta inválida"),
            greenS = r["green_s"].dbl,
            marginS = r["margin_s"].dbl ?: 0.0,
            confidence = r["confidence"].str ?: "media",
            source = r["source"].str ?: "colaborativo",
            validUntilMs = ((r["valid_until"].dbl ?: 0.0) * 1000).toLong(),
            observations = r["observations"].dbl?.toInt() ?: 0,
        )
    }

    suspend fun sendProbes(events: List<ProbeEvent>) {
        if (events.isEmpty()) return
        // Converte o horário do aparelho para o relógio do servidor antes de enviar.
        val off = serverOffsetMs / 1000.0
        val body = buildJsonObject {
            putJsonArray("events") {
                events.take(200).forEach { ev ->
                    addJsonObject {
                        put("signal_id", ev.signalId)
                        put("bearing", ev.bearing.coerceIn(0.0, 359.9))
                        put("kind", ev.kind)
                        put("t", ev.tSec + off)
                    }
                }
            }
        }
        Http.post("$baseUrl/v1/probes", body.toString())
    }
}
