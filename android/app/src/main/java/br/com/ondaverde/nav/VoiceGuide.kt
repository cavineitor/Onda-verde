package br.com.ondaverde.nav

import android.content.Context
import android.speech.tts.TextToSpeech
import br.com.ondaverde.data.Route
import java.util.Locale

/** Decide O QUE falar e QUANDO (lógica pura, testável). */
class VoiceScheduler(private val route: Route) {
    private val spoken = HashSet<String>()

    fun next(p: NavProgress): String? {
        val m = route.maneuvers.getOrNull(p.maneuverIndex) ?: return null
        val d = p.distanceToManeuverM
        val key: String
        val text: String
        when {
            d in 250.0..600.0 -> {
                key = "${p.maneuverIndex}:far"
                text = "Em ${roundDistance(d)}, " + (m.verbalAlert ?: m.instruction).replaceFirstChar { it.lowercase() }
            }
            d < 70 -> {
                key = "${p.maneuverIndex}:now"
                text = m.verbalPre ?: m.instruction
            }
            else -> return null
        }
        return if (spoken.add(key)) text else null
    }

    private fun roundDistance(d: Double): String =
        if (d >= 1000) "%.1f quilômetros".format(Locale("pt", "BR"), d / 1000)
        else "${(d / 50).toInt() * 50} metros"
}

class VoiceGuide(context: Context) : TextToSpeech.OnInitListener {
    private val tts = TextToSpeech(context.applicationContext, this)
    private var ready = false

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts.language = Locale("pt", "BR")
            ready = true
        }
    }

    fun say(text: String) {
        if (ready) tts.speak(text, TextToSpeech.QUEUE_ADD, null, text.hashCode().toString())
    }

    fun shutdown() = tts.shutdown()
}
