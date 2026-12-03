package ar.com.lamontana.mobile

import android.content.Intent
import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import ar.com.lamontana.mobile.model.*
import ar.com.lamontana.mobile.ui.*
import java.io.File

internal fun cashTitle(entry: CashEntry): String = when (entry.type) {
    "RENDICION_PUNTO" -> "Rendición de ${entry.source}"
    "TRANSFERENCIA_INFORMADA" -> "Transferencia · ${entry.source}"
    "COBRO" -> "Cobro · ${entry.order?.let { "PED-$it" } ?: entry.source}"
    "DEVOLUCION" -> "Devolución"
    "PAGO_PROVEEDOR" -> "Pago a proveedor"
    "PAGO_EMPLEADO" -> "Pago a empleado"
    "PAGO_PUNTO_ENTREGA" -> "Pago a punto"
    "RENDICION" -> "Rendición a administración"
    else -> logisticsLabel(entry.type)
}

internal fun BranchCash.registeredCycleBalance(): String = current.toBigDecimal()
    .add(transfers.toBigDecimal()).subtract(transferOut.toBigDecimal()).toPlainString()

@Composable
internal fun BranchCashWorkspace(state: AppUiState, onLoad: (String, Int) -> Unit, onTab: (CashTab) -> Unit,
    onOpen: (CashEntry?) -> Unit, onEvidence: () -> Unit,
    onValidate: (Boolean, Boolean, String) -> Unit, onRetry: () -> Unit) {
    val cash = state.branchCash
    val cycleCash = state.branchCycleCash
    val ledger = state.cashLedger
    val enabled = !state.loading && !state.branchUncertain
    val guideStep = LocalGuideStep.current
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 16.dp)) {
        item {
            Card(Modifier.guideTarget("cash_balance"), colors = CardDefaults.cardColors(containerColor = Navy)) {
                Column(Modifier.fillMaxWidth().padding(18.dp)) {
                    Text("Saldo registrado desde el último arqueo", color = Color.White, fontSize = 14.sp)
                    Text(if (guideStep != null) "$ 1.800,00 · EJEMPLO" else cycleCash?.let { money(it.registeredCycleBalance()) }
                        ?: "Consultando…", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        item {
            Column(Modifier.guideTarget("cash_tabs")) {
                CashTab.entries.chunked(2).forEach { pair -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { tab -> FilterChip(modifier = Modifier.weight(1f).guideTarget(when (tab) {
                        CashTab.INCOME -> "cash_income"
                        CashTab.EXPENSE -> "cash_expense"
                        CashTab.MOVEMENTS -> "cash_movements"
                        CashTab.VALIDATIONS -> "cash_validations"
                    }), selected = state.cashTab == tab, enabled = enabled,
                        onClick = { onTab(tab) }, label = { Text(if (tab == CashTab.VALIDATIONS) "${tab.title} (${ledger?.pending ?: "…"})" else tab.title) }) }
                } }
            }
        }
        if (state.cashTab != CashTab.VALIDATIONS) {
            item {
                Row(Modifier.guideTarget("cash_period").horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("CICLO" to "Desde arqueo", "HOY" to "Hoy", "AYER" to "Ayer", "SEMANA" to "7 días").forEach { (key, label) ->
                        FilterChip(selected = state.branchCashPeriod == key, enabled = enabled,
                            onClick = { onLoad(key, 0) }, label = { Text(label) })
                    }
                }
            }
            if (cash != null || guideStep != null) item {
                val incoming = if (guideStep != null) "1800.00" else cash!!.incoming.toBigDecimal().add(cash.transfers.toBigDecimal()).toPlainString()
                val outgoing = if (guideStep != null) "0.00" else cash!!.outgoing.toBigDecimal().add(cash.transferOut.toBigDecimal()).toPlainString()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CashTotal("Ingresos confirmados", incoming, Green, Modifier.weight(1f))
                    CashTotal("Egresos confirmados", outgoing, Color(0xFFB3261E), Modifier.weight(1f))
                }
            }
            if (cash != null || guideStep != null) item {
                val incomingCash = if (guideStep != null) "1800.00" else cash!!.incoming
                val outgoingCash = if (guideStep != null) "0.00" else cash!!.outgoing
                val incomingTransfers = if (guideStep != null) "0.00" else cash!!.transfers
                val outgoingTransfers = if (guideStep != null) "0.00" else cash!!.transferOut
                val cycle = state.branchCashPeriod == "CICLO"
                val balance = incomingCash.toBigDecimal().add(incomingTransfers.toBigDecimal())
                    .subtract(outgoingCash.toBigDecimal()).subtract(outgoingTransfers.toBigDecimal())
                Card(Modifier.guideTarget("cash_period_balance"), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(if (cycle) "Composición del saldo · desde arqueo" else "Resultado neto · ${when (state.branchCashPeriod) { "AYER" -> "ayer"; "SEMANA" -> "7 días"; else -> "hoy" }}",
                            fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        CashCompositionLine("+", "Ingresos", incomingCash, incomingTransfers, Green)
                        CashCompositionLine("−", "Egresos", outgoingCash, outgoingTransfers, Color(0xFFB3261E))
                        Row(Modifier.fillMaxWidth().background(Color(0xFFEAF1FB), RoundedCornerShape(12.dp)).padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("=  ${if (cycle) "Saldo registrado" else "Resultado del período"}", color = Navy,
                                fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(money(balance.toPlainString()), color = Navy, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        }
                    }
                }
            }
        }
        item {
            Text(state.cashTab.title, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Text(when (state.cashTab) {
                CashTab.VALIDATIONS -> "Todos los ingresos por comprobar, incluidos los de fechas anteriores. Revisá Mercado Pago, el banco o el efectivo recibido antes de validar."
                CashTab.EXPENSE -> "Consultá los pagos y rendiciones registrados. El egreso se carga desde Caja Web después de entregar el efectivo o hacer la transferencia fuera de la app."
                else -> "Los pendientes son avisos y no se suman al dinero confirmado. El historial completo está en la Web."
            }, fontSize = 12.sp)
        }
        if (guideStep != null) item { BranchCashGuideExample(state.cashTab) }
        if (guideStep == null && ledger != null && ledger.entries.isEmpty()) item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Text(if (state.cashTab == CashTab.VALIDATIONS) "Todo al día. No hay ingresos pendientes de validación."
                    else "No hay movimientos en este período.", Modifier.fillMaxWidth().padding(20.dp))
            }
        }
        items(if (guideStep == null) ledger?.entries.orEmpty() else emptyList(), key = { it.kind + it.id }) { entry ->
            Card(onClick = { onOpen(entry) }, enabled = enabled, colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(cashTitle(entry), fontWeight = FontWeight.Bold)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(money(entry.amount), fontWeight = FontWeight.Bold, fontSize = 20.sp,
                            color = if (entry.amount.startsWith("-")) Color(0xFFB3261E) else Green)
                        CashStatus(entry.status)
                    }
                    Text("${logisticsLabel(entry.method)} · ${cashDate(entry.date)}", fontSize = 12.sp)
                    if (entry.reference.isNotBlank()) Text("Referencia: ${entry.reference}", fontSize = 13.sp)
                    Text(if (entry.status == "PENDIENTE" && entry.canValidate) "Revisar y validar →" else "Ver detalle →", color = Blue, fontSize = 13.sp)
                }
            }
        }
        if (guideStep == null && ledger != null && ledger.total > 25) item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(enabled = enabled && ledger.page > 0, onClick = { onLoad(state.branchCashPeriod, ledger.page - 1) }) { Text("Anterior") }
                Text("${ledger.page + 1} / ${(ledger.total + 24) / 25}")
                TextButton(enabled = enabled && (ledger.page + 1) * 25 < ledger.total, onClick = { onLoad(state.branchCashPeriod, ledger.page + 1) }) { Text("Siguiente") }
            }
        }
        if (guideStep == null && !state.loading && ledger == null) item { OutlinedButton(onClick = { onLoad(state.branchCashPeriod, 0) }) { Text("Volver a consultar") } }
    }
    state.cashDetail?.let { entry ->
        CashEntryDialog(entry, state, onOpen, onEvidence, onValidate, onRetry)
    }
}

@Composable
private fun BranchCashGuideExample(tab: CashTab) {
    Card(Modifier.fillMaxWidth().guideTarget("cash_example_entry"),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFF7FAFF)),
        border = androidx.compose.foundation.BorderStroke(1.dp, Blue)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text("EJEMPLO DE LA GUÍA · NO ES UN MOVIMIENTO REAL", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Blue)
            Text(when (tab) {
                CashTab.INCOME -> "Rendición de Punto Palermo"
                CashTab.EXPENSE -> "Pago a proveedor"
                CashTab.MOVEMENTS -> "Rendición de Punto Palermo"
                CashTab.VALIDATIONS -> "Rendición de Punto Palermo · Por validar"
            }, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(if (tab == CashTab.EXPENSE) "− $ 850,00" else "+ $ 1.000,00",
                color = if (tab == CashTab.EXPENSE) Color(0xFFB3261E) else Green,
                fontWeight = FontWeight.Bold, fontSize = 22.sp)
            Text("Transferencia · Referencia 12345678 · Hoy, 10:30", fontSize = 12.sp)
            if (tab == CashTab.VALIDATIONS) Text("Comprobante informado. Verificá la acreditación en la cuenta antes de confirmar.", fontSize = 12.sp)
            Text(if (tab == CashTab.VALIDATIONS) "Ver comprobante · Confirmar o rechazar recepción"
                else "Ver detalle", Modifier.fillMaxWidth().guideTarget("cash_example_action")
                .background(Blue, RoundedCornerShape(10.dp)).padding(12.dp),
                color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
    }
}

@Composable
private fun CashCompositionLine(symbol: String, label: String, cashAmount: String, transferAmount: String, color: Color) {
    val total = cashAmount.toBigDecimal().add(transferAmount.toBigDecimal()).toPlainString()
    Column(Modifier.fillMaxWidth().background(color.copy(alpha = 0.07f), RoundedCornerShape(12.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("$symbol  $label", color = color, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(money(total), color = color, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Efectivo", color = Navy, fontSize = 11.sp)
                Text(money(cashAmount), color = Navy, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
            Column(Modifier.weight(1f)) {
                Text("Transferencias", color = Navy, fontSize = 11.sp)
                Text(money(transferAmount), color = Navy, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun CashTotal(label: String, amount: String, color: Color, modifier: Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.padding(12.dp)) { Text(label, fontSize = 11.sp); Text(money(amount), color = color, fontWeight = FontWeight.Bold) }
    }
}
@Composable
private fun CashStatus(status: String) {
    val color = when (status) { "PENDIENTE" -> Color(0xFF8A5400); "RECHAZADO" -> Color(0xFFB3261E); else -> Green }
    Text(when (status) { "PENDIENTE" -> "Por validar"; "RECHAZADO" -> "Rechazado"; else -> "Confirmado" }, color = color, fontSize = 12.sp)
}

@Composable
private fun CashEntryDialog(entry: CashEntry, state: AppUiState, onOpen: (CashEntry?) -> Unit,
    onEvidence: () -> Unit, onValidate: (Boolean, Boolean, String) -> Unit, onRetry: () -> Unit) {
    var checked by remember(entry.id) { mutableStateOf(false) }
    var reject by remember(entry.id) { mutableStateOf(false) }
    var reason by remember(entry.id) { mutableStateOf("") }
    val locked = state.loading || state.branchUncertain
    Dialog(onDismissRequest = { if (!locked) onOpen(null) }, properties = DialogProperties(dismissOnBackPress = !locked, dismissOnClickOutside = !locked)) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = Canvas) {
            Column(Modifier.fillMaxWidth().heightIn(max = 680.dp).padding(20.dp)) {
                Text(cashTitle(entry), fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(money(entry.amount), fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Navy)
                    CashStatus(entry.status)
                    Text("${logisticsLabel(entry.method)} · ${cashDate(entry.date)}")
                    Text("Origen / destinatario: ${entry.source}")
                    entry.order?.let { Text("Pedido: PED-$it") }
                    if (entry.reference.isNotBlank()) Text("Referencia: ${entry.reference}")
                    Text("Informó: ${entry.reporter}")
                    entry.verifier?.takeIf { it.isNotBlank() }?.let { Text("${if (entry.status == "RECHAZADO") "Revisó" else "Confirmó recepción"}: $it") }
                    if (entry.note.isNotBlank()) Text(entry.note)
                    if (entry.attachment) {
                        if (state.cashEvidence == null) OutlinedButton(onClick = onEvidence, enabled = !locked) { Text("Ver comprobante") }
                        else CashEvidenceButton(state.cashEvidence)
                    } else Text("Sin comprobante adjunto", fontSize = 12.sp)
                    if (entry.status == "PENDIENTE") {
                        Text("La recepción todavía está pendiente de validar. El comprobante adjunto permite revisar el aviso; corroborá el ingreso en la cuenta de destino.", fontSize = 13.sp)
                        if (entry.canValidate) {
                            Row { Checkbox(checked, { checked = it }, enabled = !locked); Text("Revisé este ingreso en la cuenta de destino o conté el efectivo recibido.", Modifier.padding(top = 12.dp), fontSize = 13.sp) }
                            if (reject) OutlinedTextField(reason, { reason = it.take(300) }, label = { Text("Motivo del rechazo") }, enabled = !locked, modifier = Modifier.fillMaxWidth())
                        } else Text("Tu cuenta puede consultar este movimiento. La validación requiere permiso de recepción y, en rendiciones, otra persona distinta de quien la informó.", fontSize = 13.sp)
                    }
                    state.error?.let { Text(it, color = Color(0xFFB3261E)) }
                }
                if (state.branchUncertain) Button(onClick = onRetry, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) { Text("Recuperar esta validación") }
                else if (entry.canValidate) {
                    Button(onClick = { onValidate(!reject, checked, reason) }, enabled = !locked && checked && (!reject || reason.isNotBlank()), modifier = Modifier.fillMaxWidth()) {
                        Text(if (state.loading) "Guardando…" else if (reject) "Registrar rechazo" else "Confirmar que recibí el dinero")
                    }
                    TextButton(onClick = { reject = !reject }, enabled = !locked) { Text(if (reject) "Volver a confirmar recepción" else "No se recibió / rechazar aviso") }
                }
                TextButton(onClick = { onOpen(null) }, enabled = !locked) { Text("Cerrar") }
            }
        }
    }
}

@Composable
private fun CashEvidenceButton(evidence: CashEvidence) {
    val context = LocalContext.current
    var error by remember(evidence) { mutableStateOf<String?>(null) }
    val file = remember(evidence) {
        runCatching {
            val bytes = Base64.decode(evidence.base64, Base64.DEFAULT)
            require(bytes.size <= 2_097_152)
            val ext = when (evidence.type) { "application/pdf" -> "pdf"; "image/png" -> "png"; else -> "jpg" }
            File(context.cacheDir, "proofs").apply { mkdirs() }.let { File.createTempFile("caja-", ".$ext", it) }.apply { writeBytes(bytes) }
        }.getOrNull()
    }
    DisposableEffect(file) { onDispose { file?.delete() } }
    OutlinedButton(enabled = file != null, onClick = {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.proofs", file!!)
            context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, evidence.type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }.onFailure { error = "No hay una aplicación para abrir este comprobante. También podés verlo desde la Web." }
    }) { Text("Abrir comprobante") }
    if (file == null) Text("No pudimos abrir el archivo.")
    error?.let { Text(it, color = Color(0xFFB3261E), fontSize = 12.sp) }
}

private fun cashDate(value: String): String = runCatching { java.time.Instant.parse(value)
    .atZone(java.time.ZoneId.of("America/Argentina/Buenos_Aires"))
    .format(java.time.format.DateTimeFormatter.ofPattern("dd/MM · HH:mm")) }.getOrDefault(value)
