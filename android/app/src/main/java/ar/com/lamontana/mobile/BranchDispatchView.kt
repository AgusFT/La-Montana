package ar.com.lamontana.mobile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ar.com.lamontana.mobile.model.DispatchOrder
import ar.com.lamontana.mobile.model.DispatchPhase
import ar.com.lamontana.mobile.model.DispatchRider
import ar.com.lamontana.mobile.ui.Blue
import ar.com.lamontana.mobile.ui.Canvas
import ar.com.lamontana.mobile.ui.Ink

@Composable
internal fun BranchDispatchWorkspace(
    state: AppUiState, onPhase: (DispatchPhase) -> Unit, onPage: (Int) -> Unit,
    onOpen: (List<DispatchOrder>) -> Unit, onClose: () -> Unit,
    onConfirm: (String?) -> Unit, onRetry: () -> Unit,
) {
    val phase = state.branchDispatchPhase
    val page = state.branchDispatchPage
    val guide = LocalGuideStep.current != null
    val enabled = !state.loading && !state.branchUncertain && !guide
    var selected by remember(state.branchId, phase, page?.page, page?.orders) { mutableStateOf(emptySet<String>()) }
    Column(Modifier.fillMaxSize().padding(top = 12.dp)) {
        Text("Salida de pedidos", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Ink)
        Text("Desde esta sucursal hacia puntos, otras sucursales o domicilios.",
            fontSize = 12.sp, color = Color(0xFF5F7288), modifier = Modifier.padding(top = 3.dp, bottom = 10.dp))
        Row(Modifier.fillMaxWidth().guideTarget("branch_dispatch_phases"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DispatchPhase.entries.forEach { option ->
                FilterChip(modifier = Modifier.weight(1f).guideTarget(if (option == DispatchPhase.PREPARE)
                    "branch_dispatch_prepare" else "branch_dispatch_handoff"), selected = phase == option,
                    enabled = !state.loading && !state.branchUncertain && !guide,
                    onClick = { if (phase != option) onPhase(option) }, label = { Text(option.title, fontSize = 12.sp) })
            }
        }
        Text(if (phase == DispatchPhase.PREPARE) "Primero confirmá que los pedidos están completos y listos para salir."
            else "Elegí los paquetes preparados y al Rider que los recibió físicamente.",
            fontSize = 12.sp, color = Color(0xFF5F7288), modifier = Modifier.padding(bottom = 8.dp))
        if (guide) {
            Column(Modifier.weight(1f)) { DispatchGuideExample(phase) }
        } else {
            if (page != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("${page.total} pedidos disponibles", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    if (page.orders.size > 1) TextButton(enabled = enabled, onClick = {
                        selected = if (selected.size == page.orders.size) emptySet() else page.orders.map { it.id }.toSet()
                    }) { Text(if (selected.size == page.orders.size) "Quitar todos" else "Seleccionar página") }
                }
            }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp),
                contentPadding = PaddingValues(bottom = 12.dp)) {
                if (page != null) {
                    items(page.orders, key = { it.id }) { order ->
                        Card(Modifier.fillMaxWidth().clickable(enabled = enabled) {
                            selected = if (order.id in selected) selected - order.id else selected + order.id
                        }, colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, if (order.id in selected) Blue else Color(0xFFDDE6F1))) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = order.id in selected, enabled = enabled,
                                    onCheckedChange = { checked -> selected = if (checked) selected + order.id else selected - order.id })
                                Column(Modifier.weight(1f).padding(start = 6.dp)) {
                                    Text("PED-${order.number}", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ink)
                                    Text(order.destination.ifBlank { "Destino acordado" }, fontSize = 12.sp, color = Color(0xFF52677E))
                                }
                            }
                        }
                    }
                    if (page.orders.isEmpty() && !state.loading) item {
                        Text(if (phase == DispatchPhase.PREPARE) "No hay pedidos para preparar en esta sucursal."
                            else "No hay paquetes preparados para entregar al Rider.",
                            modifier = Modifier.padding(vertical = 18.dp), color = Color(0xFF52677E))
                    }
                    if (page.total > 25) item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { onPage(page.page - 1) }, enabled = enabled && page.page > 0) { Text("Anterior") }
                            Text("${page.page + 1}")
                            TextButton(onClick = { onPage(page.page + 1) }, enabled = enabled && (page.page + 1) * 25 < page.total) { Text("Siguiente") }
                        }
                    }
                } else if (!state.loading && !state.branchUncertain) item {
                    OutlinedButton(onClick = { onPhase(phase) }) { Text("Volver a consultar") }
                }
            }
            Button(modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp).guideTarget("branch_dispatch_action"),
                enabled = enabled && selected.isNotEmpty() && page != null,
                onClick = { onOpen(page!!.orders.filter { it.id in selected }) }) {
                Text(if (phase == DispatchPhase.PREPARE) "Confirmar preparación (${selected.size})"
                    else "Entregar al Rider (${selected.size})")
            }
        }
    }
    state.branchDispatchDraft?.let { draft ->
        BranchDispatchDialog(draft, phase, state.branchDispatchRiders, state.loading, state.branchUncertain,
            state.error, onClose, onConfirm, onRetry)
    }
}

@Composable
private fun BranchDispatchDialog(
    orders: List<DispatchOrder>, phase: DispatchPhase, riders: List<DispatchRider>,
    loading: Boolean, uncertain: Boolean, error: String?, onClose: () -> Unit,
    onConfirm: (String?) -> Unit, onRetry: () -> Unit,
) {
    var rider by remember(orders, phase) { mutableStateOf<String?>(null) }
    var checked by remember(orders, phase) { mutableStateOf(false) }
    val locked = loading || uncertain
    Dialog(onDismissRequest = { if (!locked) onClose() },
        properties = DialogProperties(dismissOnBackPress = !locked, dismissOnClickOutside = !locked)) {
        Surface(shape = RoundedCornerShape(22.dp), color = Canvas) {
            Column(Modifier.fillMaxWidth().heightIn(max = 700.dp).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (phase == DispatchPhase.PREPARE) "Preparar pedidos" else "Entregar al Rider",
                    fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text("${orders.size} ${if (orders.size == 1) "pedido" else "pedidos"} seleccionados",
                    color = Color(0xFF52677E), fontSize = 13.sp)
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    orders.forEach { order ->
                        Text("PED-${order.number} · ${order.destination.ifBlank { "Destino acordado" }}",
                            fontSize = 13.sp, color = Ink)
                    }
                    if (phase == DispatchPhase.HANDOFF) {
                        HorizontalDivider()
                        Text("¿Qué Rider recibió los paquetes?", fontWeight = FontWeight.Bold, color = Ink)
                        if (riders.isEmpty()) Text("No hay Riders activos. Habilitá uno desde Administración → Empleados.",
                            color = Color(0xFF76521B), fontSize = 12.sp)
                        riders.forEach { option ->
                            Row(Modifier.fillMaxWidth().clickable(enabled = !locked) { rider = option.id },
                                verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = rider == option.id, enabled = !locked,
                                    onClick = { rider = option.id })
                                Text(option.name, fontSize = 14.sp, color = Ink)
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = checked, enabled = !locked, onCheckedChange = { checked = it })
                        Text(if (phase == DispatchPhase.HANDOFF) "Le entregué físicamente estos pedidos al Rider elegido."
                            else "Verifiqué que estos pedidos están completos y preparados.",
                            fontSize = 13.sp, color = Ink)
                    }
                    error?.let { Text(it, color = Color(0xFF9B1C1C), fontSize = 13.sp) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically) {
                    if (!uncertain) TextButton(enabled = !loading, onClick = onClose) { Text("Volver") }
                    Button(enabled = !loading && (uncertain || checked && (phase == DispatchPhase.PREPARE || rider != null)),
                        onClick = { if (uncertain) onRetry() else onConfirm(rider) }) {
                        Text(when {
                            loading -> "Guardando…"
                            uncertain -> "Recuperar registro"
                            phase == DispatchPhase.PREPARE -> "Confirmar preparación"
                            else -> "Asignar e iniciar reparto"
                        }, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun DispatchGuideExample(phase: DispatchPhase) {
    Card(Modifier.fillMaxWidth().guideTarget("branch_dispatch_list"), shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White), border = BorderStroke(1.dp, Blue)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("EJEMPLO DE LA GUÍA · NO ES UN PEDIDO REAL", color = Blue, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text("PED-EJEMPLO · Punto de entrega", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(if (phase == DispatchPhase.PREPARE) "Seleccioná sólo los paquetes completos."
                else "Elegí al Rider que recibe físicamente los paquetes.", fontSize = 12.sp)
            if (phase == DispatchPhase.HANDOFF) Text("Rider de ejemplo", Modifier.guideTarget("branch_dispatch_rider"),
                color = Blue, fontSize = 12.sp)
            Text(if (phase == DispatchPhase.PREPARE) "Confirmar preparación (1)" else "Entregar al Rider (1)",
                Modifier.fillMaxWidth().guideTarget("branch_dispatch_action"),
                color = Blue, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}
