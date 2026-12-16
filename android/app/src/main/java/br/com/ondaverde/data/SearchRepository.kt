package br.com.ondaverde.data

import br.com.ondaverde.BuildConfig
import kotlinx.serialization.json.JsonArray
import java.net.URLEncoder

/**
 * Busca de endereços/lugares com Photon (geocodificador sobre dados OSM).
 * O servidor público photon.komoot.io serve para desenvolvimento; em produção,
 * hospede o seu (ver docs/02-arquitetura.md).
 */
class SearchRepository(private val baseUrl: String = BuildConfig.PHOTON_URL) {

    suspend fun search(query: String, near: GeoPoint?): List<Place> {
        if (query.isBlank()) return emptyList()
        val q = URLEncoder.encode(query, "UTF-8")
        val bias = near?.let { "&lat=${it.lat}&lon=${it.lon}" } ?: "&lat=-15.7939&lon=-47.8828"
        val res = Http.get("$baseUrl/api/?q=$q&limit=8$bias")
        val features = res["features"] as? JsonArray ?: return emptyList()
        return features.mapNotNull { f ->
            val coords = f["geometry"]["coordinates"] as? JsonArray ?: return@mapNotNull null
            val p = f["properties"]
            val name = p["name"].str ?: listOfNotNull(p["street"].str, p["housenumber"].str).joinToString(", ")
            if (name.isBlank()) return@mapNotNull null
            val detail = listOfNotNull(p["street"].str.takeIf { p["name"].str != null },
                p["district"].str, p["city"].str, p["state"].str).distinct().joinToString(" · ")
            Place(name, detail, GeoPoint(coords[1].dbl ?: return@mapNotNull null, coords[0].dbl ?: return@mapNotNull null))
        }
    }
}
