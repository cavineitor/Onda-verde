package br.com.ondaverde.ui

import android.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import br.com.ondaverde.BuildConfig
import br.com.ondaverde.data.GeoPoint
import br.com.ondaverde.data.Route
import br.com.ondaverde.data.TrafficSignal
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineOpacity
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.layers.RasterLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.sources.RasterSource
import org.maplibre.android.style.sources.TileSet
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/** Encapsula as camadas desenhadas sobre o mapa base (OSM). */
class MapController(private val map: MapLibreMap, private val style: Style) {
    init {
        if (BuildConfig.TOMTOM_KEY.isNotBlank()) {
            // Camada opcional de fluxo de trânsito (serviço comercial, exige chave).
            val url = "https://api.tomtom.com/traffic/map/4/tile/flow/relative0/{z}/{x}/{y}.png?key=${BuildConfig.TOMTOM_KEY}"
            style.addSource(RasterSource("traffic", TileSet("2.1.0", url), 256))
            style.addLayer(RasterLayer("traffic-layer", "traffic"))
        }
        style.addSource(GeoJsonSource("alts"))
        style.addLayer(LineLayer("alts-line", "alts").withProperties(
            lineColor("#90A4AE"), lineWidth(6f), lineOpacity(0.8f),
            lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)))
        style.addSource(GeoJsonSource("route"))
        style.addLayer(LineLayer("route-casing", "route").withProperties(
            lineColor("#0B3D2E"), lineWidth(10f),
            lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)))
        style.addLayer(LineLayer("route-line", "route").withProperties(
            lineColor("#00C46A"), lineWidth(6.5f),
            lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)))
        style.addSource(GeoJsonSource("signals"))
        style.addLayer(CircleLayer("signals-dot", "signals").withProperties(
            circleRadius(5f), circleColor("#FFC107"),
            circleStrokeWidth(1.5f), circleStrokeColor("#212121")))
        style.addSource(GeoJsonSource("user"))
        style.addLayer(CircleLayer("user-dot", "user").withProperties(
            circleRadius(8f), circleColor("#2979FF"),
            circleStrokeWidth(3f), circleStrokeColor("#FFFFFF")))
    }

    private fun line(r: Route) = Feature.fromGeometry(LineString.fromLngLats(r.points.map { Point.fromLngLat(it.lon, it.lat) }))

    fun setRoutes(routes: List<Route>, selected: Int) {
        val main = routes.getOrNull(selected)
        style.getSourceAs<GeoJsonSource>("route")?.setGeoJson(
            FeatureCollection.fromFeatures(listOfNotNull(main?.let(::line))))
        style.getSourceAs<GeoJsonSource>("alts")?.setGeoJson(
            FeatureCollection.fromFeatures(routes.filterIndexed { i, _ -> i != selected }.map(::line)))
    }

    fun setSignals(list: List<TrafficSignal>) {
        style.getSourceAs<GeoJsonSource>("signals")?.setGeoJson(FeatureCollection.fromFeatures(
            list.map { Feature.fromGeometry(Point.fromLngLat(it.point.lon, it.point.lat)) }))
    }

    fun setUser(p: GeoPoint?) {
        style.getSourceAs<GeoJsonSource>("user")?.setGeoJson(FeatureCollection.fromFeatures(
            listOfNotNull(p?.let { Feature.fromGeometry(Point.fromLngLat(it.lon, it.lat)) })))
    }

    fun follow(p: GeoPoint, heading: Float) {
        map.animateCamera(CameraUpdateFactory.newCameraPosition(
            CameraPosition.Builder().target(LatLng(p.lat, p.lon)).zoom(17.0)
                .bearing(heading.toDouble()).tilt(50.0).build()), 900)
    }

    fun center(p: GeoPoint, zoom: Double = 14.0) {
        map.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(p.lat, p.lon), zoom))
    }

    fun fit(points: List<GeoPoint>) {
        if (points.size < 2) return
        val b = LatLngBounds.Builder().includes(points.map { LatLng(it.lat, it.lon) }).build()
        map.animateCamera(CameraUpdateFactory.newLatLngBounds(b, 140), 800)
    }
}

@Composable
fun MapLibreView(
    modifier: Modifier = Modifier,
    onReady: (MapController) -> Unit,
    onLongPress: (GeoPoint) -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val mapView = remember { MapView(context).apply { onCreate(null) } }

    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> Unit
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }

    AndroidView(modifier = modifier, factory = {
        mapView.setBackgroundColor(Color.BLACK)
        mapView.getMapAsync { map ->
            map.uiSettings.isCompassEnabled = true
            map.addOnMapLongClickListener { ll -> onLongPress(GeoPoint(ll.latitude, ll.longitude)); true }
            map.setStyle(Style.Builder().fromUri(BuildConfig.MAP_STYLE)) { style ->
                val c = MapController(map, style)
                c.center(GeoPoint(-15.7939, -47.8828), 12.0) // Brasília
                onReady(c)
            }
        }
        mapView
    })
}
