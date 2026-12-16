package br.com.ondaverde.ui

import android.app.Application
import android.content.Context
import android.location.Location
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import br.com.ondaverde.data.GeoPoint
import br.com.ondaverde.data.Place
import br.com.ondaverde.data.Route
import br.com.ondaverde.data.RoutingRepository
import br.com.ondaverde.data.SearchRepository
import br.com.ondaverde.data.SignalRepository
import br.com.ondaverde.data.SignalTiming
import br.com.ondaverde.data.TrafficSignal
import br.com.ondaverde.location.LocationProvider
import br.com.ondaverde.nav.Fix
import br.com.ondaverde.nav.NavProgress
import br.com.ondaverde.nav.NavigationEngine
import br.com.ondaverde.nav.ProbeDetector
import br.com.ondaverde.nav.ProbeEvent
import br.com.ondaverde.nav.VoiceGuide
import br.com.ondaverde.nav.VoiceScheduler
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class UiState(
    val location: GeoPoint? = null,
    val heading: Float = 0f,
    val query: String = "",
    val results: List<Place> = emptyList(),
    val destination: Place? = null,
    val routes: List<Route> = emptyList(),
    val selectedRoute: Int = 0,
    val signals: List<TrafficSignal> = emptyList(),
    val navigating: Boolean = false,
    val progress: NavProgress? = null,
    val timing: SignalTiming? = null,
    val timingSignalId: Long? = null,
    val loading: Boolean = false,
    val message: String? = null,
    val contribute: Boolean = false,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val search = SearchRepository()
    private val routing = RoutingRepository()
    val signalsRepo = SignalRepository()
    private val locations = LocationProvider(app)
    private val voice = VoiceGuide(app)
    private val prefs = app.getSharedPreferences("ondaverde", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(UiState(contribute = prefs.getBoolean("contribute", false)))
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var engine: NavigationEngine? = null
    private var scheduler: VoiceScheduler? = null
    private val probe = ProbeDetector()
    private val pending = ArrayList<ProbeEvent>()
    private var searchJob: Job? = null
    private var locationJob: Job? = null
    private var timingJob: Job? = null
    private var lastReroute = 0L

    fun onLocationPermission(granted: Boolean) {
        if (!granted) {
            _state.update { it.copy(message = "Permissão de localização necessária para navegar.") }
            return
        }
        if (locationJob != null) return
        locationJob = viewModelScope.launch { locations.updates().collect(::onLocation) }
    }

    fun onQuery(q: String) {
        _state.update { it.copy(query = q) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(350)
            val res = runCatching { search.search(q, _state.value.location) }
            _state.update {
                it.copy(results = res.getOrDefault(emptyList()),
                    message = res.exceptionOrNull()?.let { e -> "Busca indisponível: ${e.message}" })
            }
        }
    }

    fun choose(place: Place) {
        _state.update { it.copy(destination = place, results = emptyList(), query = place.name) }
        computeRoutes()
    }

    fun chooseOnMap(p: GeoPoint) = choose(Place("Ponto no mapa", "%.5f, %.5f".format(p.lat, p.lon), p))

    fun selectRoute(i: Int) = _state.update { it.copy(selectedRoute = i) }

    fun setContribute(on: Boolean) {
        prefs.edit().putBoolean("contribute", on).apply()
        _state.update { it.copy(contribute = on) }
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    fun clearRoute() {
        stopNavigation()
        _state.update { it.copy(destination = null, routes = emptyList(), signals = emptyList(), query = "") }
    }

    private fun computeRoutes(reroute: Boolean = false) {
        val from = _state.value.location ?: run {
            _state.update { it.copy(message = "Aguardando sinal de GPS…") }; return
        }
        val to = _state.value.destination?.point ?: return
        viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            val res = runCatching { routing.route(from, to, _state.value.heading.toDouble().takeIf { reroute }) }
            val routes = res.getOrDefault(emptyList())
            if (routes.isEmpty()) {
                _state.update { it.copy(loading = false,
                    message = "Não foi possível calcular a rota: ${res.exceptionOrNull()?.message ?: "sem rota"}") }
                return@launch
            }
            val signals = runCatching { loadSignals(routes) }.getOrDefault(_state.value.signals)
            _state.update { it.copy(loading = false, routes = routes, selectedRoute = 0, signals = signals) }
            if (reroute) startEngine(routes[0], signals)
        }
    }

    private suspend fun loadSignals(routes: List<Route>): List<TrafficSignal> {
        val pts = routes.flatMap { it.points }
        val m = 0.003
        return signalsRepo.signalsIn(pts.minOf { it.lat } - m, pts.minOf { it.lon } - m,
            pts.maxOf { it.lat } + m, pts.maxOf { it.lon } + m)
    }

    fun startNavigation() {
        val s = _state.value
        val route = s.routes.getOrNull(s.selectedRoute) ?: return
        _state.update { it.copy(navigating = true) }
        startEngine(route, s.signals)
        timingJob?.cancel()
        timingJob = viewModelScope.launch { timingLoop() }
    }

    private fun startEngine(route: Route, signals: List<TrafficSignal>) {
        engine = NavigationEngine(route, signals)
        scheduler = VoiceScheduler(route)
        _state.update { it.copy(routes = listOf(route), selectedRoute = 0) }
    }

    fun stopNavigation() {
        timingJob?.cancel()
        engine = null; scheduler = null
        flushProbes(force = true)
        _state.update { it.copy(navigating = false, progress = null, timing = null, timingSignalId = null) }
    }

    private fun onLocation(loc: Location) {
        val p = GeoPoint(loc.latitude, loc.longitude)
        _state.update { it.copy(location = p, heading = if (loc.hasBearing()) loc.bearing else it.heading) }
        val eng = engine ?: return
        val fix = Fix(p, if (loc.hasSpeed()) loc.speed.toDouble() else 0.0, loc.time)
        val prog = eng.update(fix)
        _state.update { it.copy(progress = prog) }

        scheduler?.next(prog)?.let(voice::say)

        if (_state.value.contribute && loc.accuracy <= 15f) {
            pending += probe.update(prog.nextSignal, fix)
            flushProbes()
        }
        if (prog.remainingM < 25) {
            voice.say("Você chegou ao destino.")
            stopNavigation()
            return
        }
        if (prog.offRoute && System.currentTimeMillis() - lastReroute > 10_000) {
            lastReroute = System.currentTimeMillis()
            voice.say("Recalculando a rota.")
            computeRoutes(reroute = true)
        }
    }

    private fun flushProbes(force: Boolean = false) {
        if (pending.isEmpty() || (!force && pending.size < 10)) return
        val batch = pending.toList(); pending.clear()
        viewModelScope.launch {
            runCatching { signalsRepo.sendProbes(batch) }.onFailure { pending.addAll(0, batch.takeLast(100)) }
        }
    }

    /** Consulta o tempo do próximo semáforo a até 800 m; reconsulta quando expira. */
    private suspend fun timingLoop() {
        while (viewModelScope.isActive) {
            val next = _state.value.progress?.nextSignal
            if (next == null || next.distanceM > 800) {
                if (_state.value.timingSignalId != null) _state.update { it.copy(timing = null, timingSignalId = null) }
            } else {
                val cur = _state.value.timing
                val expired = cur !is SignalTiming.Known || signalsRepo.serverNowMs() > cur.validUntilMs
                if (next.signal.id != _state.value.timingSignalId || expired) {
                    val t = runCatching { signalsRepo.state(next.signal.id, next.approachBearing) }
                        .getOrElse { SignalTiming.Unavailable("sem conexão com o servidor") }
                    _state.update { it.copy(timing = t, timingSignalId = next.signal.id) }
                }
            }
            delay(2_000)
        }
    }

    override fun onCleared() {
        voice.shutdown()
        super.onCleared()
    }
}
