package br.com.ondaverde.data

data class GeoPoint(val lat: Double, val lon: Double)

data class Place(val name: String, val detail: String, val point: GeoPoint)

data class Maneuver(
    val type: Int,
    val instruction: String,
    /** Frase falada antes da manobra (Valhalla: verbal_pre_transition_instruction). */
    val verbalPre: String?,
    /** Frase de alerta antecipado (Valhalla: verbal_transition_alert_instruction). */
    val verbalAlert: String?,
    val beginShapeIndex: Int,
    val street: String?,
)

data class Route(
    val points: List<GeoPoint>,
    val maneuvers: List<Maneuver>,
    val lengthM: Double,
    val durationS: Double,
)

data class TrafficSignal(val id: Long, val point: GeoPoint)

/** Estado de um semáforo como retornado pelo backend. Nunca é fabricado no app. */
sealed interface SignalTiming {
    data class Unavailable(val reason: String) : SignalTiming

    data class Known(
        /** epoch ms (relógio do servidor) de um início de verde */
        val nextGreenAtMs: Long,
        val cycleS: Double,
        /** null = duração do verde ainda não estimada */
        val greenS: Double?,
        val marginS: Double,
        val confidence: String,   // oficial | alta | media
        val source: String,       // oficial | colaborativo
        val validUntilMs: Long,
        val observations: Int,
    ) : SignalTiming {
        /** Projeta o estado para um instante (relógio do servidor). */
        fun at(nowMs: Long): Projection {
            val c = (cycleS * 1000).toLong()
            val phase = Math.floorMod(nowMs - nextGreenAtMs, c)   // ms desde o último verde
            val toGreen = c - phase
            val g = greenS?.let { (it * 1000).toLong() }
            return when {
                g == null -> Projection(LightState.UNKNOWN, toGreen / 1000.0, nowMs + toGreen)
                phase < g -> Projection(LightState.GREEN, (g - phase) / 1000.0, nowMs + (g - phase))
                else -> Projection(LightState.RED, toGreen / 1000.0, nowMs + toGreen)
            }
        }
    }
}

enum class LightState { GREEN, RED, UNKNOWN }

data class Projection(val state: LightState, val secondsToChange: Double, val changeAtMs: Long)
