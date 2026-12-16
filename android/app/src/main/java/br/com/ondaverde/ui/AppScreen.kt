package br.com.ondaverde.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.TurnLeft
import androidx.compose.material.icons.filled.TurnRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Straight
import androidx.compose.material.icons.filled.UTurnLeft
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.ondaverde.data.Maneuver
import br.com.ondaverde.data.Route

private val Dark = Color(0xF2101418)
private val Accent = Color(0xFF00C46A)

@Composable
fun AppScreen(vm: MainViewModel) {
    val s by vm.state.collectAsStateWithLifecycle()
    var map by remember { mutableStateOf<MapController?>(null) }

    // Sincroniza estado → mapa
    LaunchedEffect(map, s.routes, s.selectedRoute) {
        map?.setRoutes(s.routes, s.selectedRoute)
        if (!s.navigating) s.routes.getOrNull(s.selectedRoute)?.let { map?.fit(it.points) }
    }
    LaunchedEffect(map, s.signals) { map?.setSignals(s.signals) }
    LaunchedEffect(map, s.location, s.navigating) {
        map?.setUser(s.progress?.snapped ?: s.location)
        if (s.navigating) (s.progress?.snapped ?: s.location)?.let { map?.follow(it, s.heading) }
    }

    Box(Modifier.fillMaxSize()) {
        MapLibreView(Modifier.fillMaxSize(), onReady = { map = it }, onLongPress = vm::chooseOnMap)

        Column(Modifier.safeDrawingPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (s.navigating) {
                val route = s.routes.firstOrNull()
                val m = route?.maneuvers?.getOrNull(s.progress?.maneuverIndex ?: 0)
                ManeuverBanner(m, s.progress?.distanceToManeuverM)
                // O contador é o elemento de maior destaque, logo abaixo da manobra.
                SignalTimerCard(s.progress?.nextSignal, s.timing, vm.signalsRepo::serverNowMs)
            } else {
                SearchPanel(s.query, s.results.isNotEmpty(), vm::onQuery, onClear = vm::clearRoute) {
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(s.results) { p ->
                            Column(Modifier.fillMaxWidth().clickable { vm.choose(p) }.padding(12.dp)) {
                                Text(p.name, color = Color.White, fontWeight = FontWeight.SemiBold)
                                if (p.detail.isNotBlank()) Text(p.detail, color = Color(0xFF90A4AE), fontSize = 12.sp)
                            }
                        }
                    }
                }
                if (s.loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Accent)
            }
            s.message?.let {
                Text(it, color = Color.White, fontSize = 13.sp,
                    modifier = Modifier.background(Color(0xE6B71C1C), RoundedCornerShape(10.dp))
                        .clickable { vm.dismissMessage() }.padding(10.dp))
            }
        }

        Column(Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(12.dp)) {
            if (!s.navigating) {
                SmallFloatingActionButton(onClick = { s.location?.let { map?.follow(it, 0f) } },
                    modifier = Modifier.align(Alignment.End)) { Icon(Icons.Default.MyLocation, "Minha localização") }
                Spacer(Modifier.size(8.dp))
            }
            when {
                s.navigating -> NavBottomBar(s.progress?.remainingM, s.routes.firstOrNull(), vm::stopNavigation)
                s.routes.isNotEmpty() -> RoutesSheet(s.routes, s.selectedRoute, s.signals.size, s.contribute,
                    vm::selectRoute, vm::setContribute, vm::startNavigation)
            }
        }
    }
}

@Composable
private fun SearchPanel(
    query: String, hasResults: Boolean, onQuery: (String) -> Unit, onClear: () -> Unit,
    results: @Composable () -> Unit,
) {
    Column(Modifier.background(Dark, RoundedCornerShape(18.dp))) {
        OutlinedTextField(
            value = query, onValueChange = onQuery, singleLine = true,
            placeholder = { Text("Para onde? (Brasília e entorno)") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = onClear) { Icon(Icons.Default.Close, "Limpar") } },
            modifier = Modifier.fillMaxWidth().padding(6.dp),
        )
        if (hasResults) results()
    }
}

@Composable
private fun RoutesSheet(
    routes: List<Route>, selected: Int, signalCount: Int, contribute: Boolean,
    onSelect: (Int) -> Unit, onContribute: (Boolean) -> Unit, onStart: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().background(Dark, RoundedCornerShape(22.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            routes.forEachIndexed { i, r ->
                FilterChip(selected = i == selected, onClick = { onSelect(i) },
                    label = { Text("${fmtTime(r.durationS)} · ${fmtDist(r.lengthM)}") })
            }
        }
        Text("$signalCount semáforos mapeados na área · tempos sem trânsito em tempo real",
            color = Color(0xFF90A4AE), fontSize = 12.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Contribuir com dados anônimos", color = Color.White, fontSize = 14.sp)
                Text("Paradas e arrancadas perto de semáforos, sem identificar você. Melhora as previsões.",
                    color = Color(0xFF90A4AE), fontSize = 11.sp)
            }
            Switch(checked = contribute, onCheckedChange = onContribute)
        }
        Button(onClick = onStart, modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
            Text("Iniciar navegação", fontWeight = FontWeight.Bold, color = Color.Black)
        }
    }
}

@Composable
private fun ManeuverBanner(m: Maneuver?, distanceM: Double?) {
    Row(Modifier.fillMaxWidth().background(Color(0xFF0B3D2E), RoundedCornerShape(20.dp)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(maneuverIcon(m?.type ?: 0), null, tint = Color.White, modifier = Modifier.size(44.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(distanceM?.let(::fmtDist) ?: "", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
            Text(m?.instruction ?: "Siga em frente", color = Color(0xFFE0F2F1), fontSize = 15.sp, maxLines = 2)
        }
    }
}

@Composable
private fun NavBottomBar(remainingM: Double?, route: Route?, onStop: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(Dark, RoundedCornerShape(22.dp)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            val rem = remainingM ?: route?.lengthM ?: 0.0
            val eta = route?.let { it.durationS * (rem / it.lengthM.coerceAtLeast(1.0)) } ?: 0.0
            Text(fmtTime(eta), color = Accent, fontSize = 22.sp, fontWeight = FontWeight.Black)
            Text("${fmtDist(rem)} restantes", color = Color(0xFFB0BEC5), fontSize = 13.sp)
        }
        Button(onClick = onStop, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB71C1C))) {
            Text("Encerrar")
        }
    }
}

/** Tipos de manobra do Valhalla → ícones. */
private fun maneuverIcon(type: Int): ImageVector = when (type) {
    9, 10, 11 -> Icons.Default.TurnRight
    14, 15, 16 -> Icons.Default.TurnLeft
    12, 13 -> Icons.Default.UTurnLeft
    4, 5, 6 -> Icons.Default.Flag
    8, 22 -> Icons.Default.Straight
    else -> Icons.AutoMirrored.Filled.ArrowForward
}

fun fmtDist(m: Double): String = if (m >= 1000) "%.1f km".format(m / 1000) else "${(m / 10).toInt() * 10} m"
fun fmtTime(s: Double): String = (s / 60).toInt().let { if (it >= 60) "${it / 60} h ${it % 60} min" else "${it.coerceAtLeast(1)} min" }
