package br.com.ondaverde.nav

/** Evento anônimo enviado ao backend (sem id de usuário/aparelho). */
data class ProbeEvent(val signalId: Long, val bearing: Double, val kind: String, val tSec: Double)

/**
 * Gera eventos de semáforo a partir do GPS, sem câmera:
 *  - "stop":        parou a até [frontOfQueueM] da linha de retenção (1º da fila) → sinal fechado
 *  - "green_start": o 1º da fila voltou a andar → início do verde (+ reação)
 *  - "pass":        cruzou o semáforo em movimento, sem ter parado → sinal aberto
 *
 * Obs.: a posição do nó OSM do semáforo nem sempre coincide com a faixa de retenção;
 * o backend tolera esse viés (é constante por aproximação).
 */
class ProbeDetector(
    private val frontOfQueueM: Double = 15.0,
    private val stopSpeed: Double = 0.8,
    private val moveSpeed: Double = 2.5,
    private val passSpeed: Double = 6.0,
) {
    private var currentId: Long? = null
    private var stoppedFront = false
    private var stoppedAnywhere = false
    private var stopEmitted = false
    private var moveStartMs: Long? = null
    private var lastDist = Double.NaN

    fun update(next: UpcomingSignal?, fix: Fix): List<ProbeEvent> {
        val out = mutableListOf<ProbeEvent>()
        if (next == null || next.distanceM > 120) { reset(null); return out }
        if (next.signal.id != currentId) reset(next.signal.id)

        val d = next.distanceM
        val v = fix.speedMps
        val t = fix.timeMs / 1000.0

        if (v < stopSpeed) {
            stoppedAnywhere = true
            moveStartMs = null
            if (d <= frontOfQueueM) {
                stoppedFront = true
                if (!stopEmitted) {
                    out += ProbeEvent(next.signal.id, next.approachBearing, "stop", t); stopEmitted = true
                }
            }
        } else {
            if (stoppedFront && moveStartMs == null) moveStartMs = fix.timeMs
            if (stoppedFront && v >= moveSpeed && moveStartMs != null) {
                out += ProbeEvent(next.signal.id, next.approachBearing, "green_start", moveStartMs!! / 1000.0)
                stoppedFront = false
            }
        }
        // cruzou o semáforo (a distância passou a ser ~0 vindo de positiva)
        if (!lastDist.isNaN() && lastDist > 3 && d <= 3 && !stoppedAnywhere && v >= passSpeed) {
            out += ProbeEvent(next.signal.id, next.approachBearing, "pass", t)
        }
        lastDist = d
        return out
    }

    private fun reset(id: Long?) {
        currentId = id; stoppedFront = false; stoppedAnywhere = false
        stopEmitted = false; moveStartMs = null; lastDist = Double.NaN
    }
}
