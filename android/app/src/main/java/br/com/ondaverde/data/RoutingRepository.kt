package br.com.ondaverde.data

import br.com.ondaverde.BuildConfig
import br.com.ondaverde.nav.Geo
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Rotas curva a curva via Valhalla (auto-hospedado, mapa OSM).
 * Valhalla gera instruções em pt-BR e rotas alternativas.
 * Limitação: sem trânsito em tempo real (ver docs/03-semaforos-e-transito.md).
 */
class RoutingRepository(private val baseUrl: String = BuildConfig.VALHALLA_URL) {

    /** Retorna a rota principal seguida das alternativas (até 2). */
    suspend fun route(from: GeoPoint, to: GeoPoint, heading: Double? = null): List<Route> {
        val body = buildJsonObject {
            putJsonArray("locations") {
                addJsonObject {
                    put("lat", from.lat); put("lon", from.lon)
                    heading?.let { put("heading", it.toInt()); put("heading_tolerance", 45) }
                }
                addJsonObject { put("lat", to.lat); put("lon", to.lon) }
            }
            put("costing", "auto")
            put("alternates", 2)
            putJsonObject("directions_options") {
                put("units", "kilometers")
                put("language", "pt-BR")
            }
        }
        val res = Http.post("$baseUrl/route", body.toString())
        val main = parseTrip(res["trip"]) ?: return emptyList()
        val alts = (res["alternates"] as? JsonArray).orEmpty().mapNotNull { parseTrip(it["trip"]) }
        return listOf(main) + alts
    }

    private fun parseTrip(trip: JsonElement?): Route? {
        val leg = (trip["legs"] as? JsonArray)?.firstOrNull() ?: return null
        val shape = leg["shape"].str ?: return null
        val maneuvers = (leg["maneuvers"] as? JsonArray).orEmpty().map { m ->
            Maneuver(
                type = m["type"].dbl?.toInt() ?: 0,
                instruction = m["instruction"].str.orEmpty(),
                verbalPre = m["verbal_pre_transition_instruction"].str,
                verbalAlert = m["verbal_transition_alert_instruction"].str,
                beginShapeIndex = m["begin_shape_index"].dbl?.toInt() ?: 0,
                street = (m["street_names"] as? JsonArray)?.firstOrNull().str,
            )
        }
        val summary = trip["summary"]
        return Route(
            points = Geo.decodePolyline6(shape),
            maneuvers = maneuvers,
            lengthM = (summary["length"].dbl ?: 0.0) * 1000,
            durationS = summary["time"].dbl ?: 0.0,
        )
    }
}
