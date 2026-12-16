package br.com.ondaverde.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.ondaverde.data.LightState
import br.com.ondaverde.data.SignalTiming
import br.com.ondaverde.nav.UpcomingSignal
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil

private val Green = Color(0xFF00C46A)
private val Red = Color(0xFFE53935)
private val Amber = Color(0xFFFFB300)
private val Grey = Color(0xFF607D8B)
private val Panel = Color(0xF2101418)

/** Tolerância após o fim da validade antes de esconder a contagem (ex.: sem internet). */
private const val STALE_GRACE_MS = 60_000L

/**
 * Contador semafórico. Regras de honestidade:
 *  - só mostra número quando o backend devolveu uma previsão com evidência;
 *  - sempre mostra a fonte e o nível de confiança;
 *  - se a previsão expira sem atualização, a contagem some.
 */
@Composable
fun SignalTimerCard(
    next: UpcomingSignal?,
    timing: SignalTiming?,
    serverNowMs: () -> Long,
    modifier: Modifier = Modifier,
) {
    if (next == null || next.distanceM > 800) return

    var now by remember { mutableLongStateOf(serverNowMs()) }
    LaunchedEffect(Unit) { while (true) { now = serverNowMs(); delay(200) } }

    val known = (timing as? SignalTiming.Known)?.takeIf { now <= it.validUntilMs + STALE_GRACE_MS }
    val proj = known?.at(now)

    val color by animateColorAsState(
        when (proj?.state) {
            LightState.GREEN -> Green
            LightState.RED -> Red
            LightState.UNKNOWN -> Amber
            null -> Grey
        }, label = "cor-sinal")

    Row(
        modifier
            .fillMaxWidth()
            .background(Panel, RoundedCornerShape(22.dp))
            .border(2.dp, color.copy(alpha = 0.7f), RoundedCornerShape(22.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(92.dp).background(color.copy(alpha = 0.18f), CircleShape)
                .border(5.dp, color, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (proj != null) {
                val approx = if (known?.source == "oficial") "" else "≈"
                Text("$approx${ceil(proj.secondsToChange).toInt()}", color = Color.White,
                    fontSize = 38.sp, fontWeight = FontWeight.Black)
            } else {
                Text("—", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            val dist = "Semáforo a ${(next.distanceM / 10).toInt() * 10} m"
            if (proj == null) {
                Text("Sem dados de tempo", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(dist, color = Color(0xFFB0BEC5), fontSize = 14.sp)
                val why = (timing as? SignalTiming.Unavailable)?.reason
                    ?: if (timing is SignalTiming.Known) "previsão desatualizada" else "consultando…"
                Text(why, color = Color(0xFF90A4AE), fontSize = 12.sp)
                return@Column
            }
            val title = when (proj.state) {
                LightState.GREEN -> "VERDE · fecha em"
                LightState.RED -> "VERMELHO · abre em"
                LightState.UNKNOWN -> "Próximo verde em"
            }
            Text(title, color = color, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            Text(dist, color = Color.White, fontSize = 14.sp)
            val nextName = when (proj.state) {
                LightState.GREEN -> "vermelho"
                else -> "verde"
            }
            Text("Muda p/ $nextName às ${hhmmss(proj.changeAtMs)}", color = Color(0xFFCFD8DC), fontSize = 13.sp)
            known?.let { ConfidenceChip(it.confidence, it.marginS, it.observations) }
        }
    }
}

@Composable
private fun ConfidenceChip(confidence: String, marginS: Double, n: Int) {
    val (label, c) = when (confidence) {
        "oficial" -> "Fonte oficial" to Green
        "alta" -> "Estimativa · confiança alta" to Color(0xFF64DD17)
        else -> "Estimativa · confiança média" to Amber
    }
    val extra = if (confidence == "oficial") "" else " · ±${"%.0f".format(Locale.US, marginS.coerceAtLeast(1.0))} s · $n obs."
    Text(label + extra, color = c, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.background(c.copy(alpha = 0.15f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp))
}

private fun hhmmss(ms: Long): String = SimpleDateFormat("HH:mm:ss", Locale("pt", "BR")).format(Date(ms))
