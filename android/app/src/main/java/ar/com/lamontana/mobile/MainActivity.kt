package ar.com.lamontana.mobile

import android.os.Bundle
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ar.com.lamontana.mobile.model.MobileDestination
import ar.com.lamontana.mobile.model.isAdministrator
import androidx.compose.runtime.CompositionLocalProvider
import ar.com.lamontana.mobile.model.PointContext
import ar.com.lamontana.mobile.model.PointOrder
import ar.com.lamontana.mobile.model.PointOrderDetail
import ar.com.lamontana.mobile.model.PointPayment
import ar.com.lamontana.mobile.model.PointPage
import ar.com.lamontana.mobile.model.PointSection
import ar.com.lamontana.mobile.model.FinanceTab
import ar.com.lamontana.mobile.model.BranchSection
import ar.com.lamontana.mobile.model.CashTab
import ar.com.lamontana.mobile.model.AdminSection
import ar.com.lamontana.mobile.model.MovementDirection
import ar.com.lamontana.mobile.ui.Blue
import ar.com.lamontana.mobile.ui.Canvas
import ar.com.lamontana.mobile.ui.Green
import ar.com.lamontana.mobile.ui.Ink
import ar.com.lamontana.mobile.ui.LaMontanaTheme
import ar.com.lamontana.mobile.ui.Navy
import ar.com.lamontana.mobile.ui.Orange
import ar.com.lamontana.mobile.data.PointCommand
import java.io.ByteArrayOutputStream
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { LaMontanaTheme { LaMontanaApp() } }
    }
}

@Composable
fun LaMontanaApp(vm: AppViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val admin = state.profile?.takeIf { it.isAdministrator }?.let {
        AdminNavigation(it, state.destination, state.loading || state.branchUncertain || state.adminUncertain, vm::selectAdminSection)
    }
    MobileTutorialHost(state, onNavigate = { step ->
        when (step.target) {
            "finance_collections", "finance_movements", "finance_income", "finance_outgoing", "finance_remittances" -> {
                if (state.pointSection == PointSection.FINANCE) {
                    val tab = when (step.target) {
                        "finance_collections" -> FinanceTab.COLLECTIONS
                        "finance_remittances" -> FinanceTab.REMITTANCES
                        else -> FinanceTab.MOVEMENTS
                    }
                    if (state.financeTab != tab) vm.loadFinance(tab, state.financePeriod, 0)
                    else if (tab == FinanceTab.MOVEMENTS) {
                        val direction = if (step.target == "finance_outgoing") MovementDirection.OUTGOING else MovementDirection.INCOME
                        if (step.target in setOf("finance_income", "finance_outgoing") && state.movementDirection != direction)
                            vm.selectMovementDirection(direction)
                    }
                }
            }
            "cash_income", "cash_expense", "cash_movements", "cash_validations" -> {
                if (state.branchSection == BranchSection.CASH) {
                    val tab = when (step.target) {
                        "cash_income" -> CashTab.INCOME
                        "cash_expense" -> CashTab.EXPENSE
                        "cash_movements" -> CashTab.MOVEMENTS
                        else -> CashTab.VALIDATIONS
                    }
                    if (state.cashTab != tab) vm.selectCashTab(tab)
                }
            }
            "branch_dispatch_prepare", "branch_dispatch_list", "branch_dispatch_rider", "branch_dispatch_action" -> {
                if (state.branchSection == BranchSection.DISPATCH) {
                    val phase = if (step.target == "branch_dispatch_prepare")
                        ar.com.lamontana.mobile.model.DispatchPhase.PREPARE else ar.com.lamontana.mobile.model.DispatchPhase.HANDOFF
                    if (state.branchDispatchPhase != phase) vm.loadBranchDispatch(phase)
                }
            }
            "admin_search" -> {
                val section = if (step.title == "Impresoras") AdminSection.PRINTERS else AdminSection.PAUSES
                if (state.destination != section.destination) vm.selectAdminSection(section)
            }
        }
    }) {
    CompositionLocalProvider(LocalAdminNavigation provides admin) {
    when (state.destination) {
        MobileDestination.LINK -> LinkScreen(state.loading, state.error, vm::linkPrinter)
        MobileDestination.LOGIN -> LoginScreen(state.loading, state.error, state.printerUrl, vm::login, vm::changePrinter)
        MobileDestination.POINT -> PointDeskScreen(
            state, vm::refreshPoint, vm::loadPointOrders, vm::openPointOrder,
            vm::closePointOrder, vm::receivePointOrders, vm::deliverPointOrder, vm::logout, vm::loadFinance,vm::sendPoint,vm::retryPoint,vm::releasePointOrderWithNotice,
            vm::validatePointCode,vm::transferAndDeliverPointOrder,
            vm::selectDeliveredPeriod,
            vm::selectMovementDirection,
        )
        MobileDestination.RIDER -> RiderDesk(state, vm::refreshRider, vm::presentRiderOrders, vm::riderAction, vm::logout, vm::selectRiderSection)
        MobileDestination.BRANCH -> BranchDeskScreen(
            state = state, onRefresh = vm::refreshBranch, onSelectBranch = vm::selectBranch,
            onLoad = vm::loadBranchOrders, onOpen = vm::openBranchOrder, onClose = vm::closeBranchOrder,
            onCash = vm::loadBranchCash,
            onAction = vm::branchAction, onRetry = vm::retryBranchOperation, onLogout = vm::logout,
            onDeliveredPeriod = vm::selectBranchDeliveredPeriod, onCashTab = vm::selectCashTab,
            onCashEntry = vm::openCashEntry, onCashEvidence = vm::loadCashEvidence, onCashValidate = vm::validateCash,
            onDispatchPhase = { vm.loadBranchDispatch(it) }, onDispatchPage = { vm.loadBranchDispatch(state.branchDispatchPhase, it) },
            onDispatchOpen = vm::openBranchDispatch, onDispatchClose = vm::closeBranchDispatch,
            onDispatchConfirm = vm::confirmBranchDispatch, onDispatchRetry = vm::retryBranchDispatch,
        )
        MobileDestination.PRINTERS, MobileDestination.PAUSES -> AdminWorkspace(state, vm::refreshAdmin, vm::logout,
            vm::changePrinter, vm::changeAvailability, vm::retryAdminOperation)
        MobileDestination.UNSUPPORTED -> PendingRoleScreen(
            title = "Acceso no disponible",
            message = state.error ?: "Esta cuenta no tiene una experiencia Android habilitada.",
            onLogout = vm::logout,
        )
    }
    }
    }
}

@Composable
private fun LinkScreen(loading: Boolean, error: String?, onLink: (String) -> Unit) {
    var address by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().background(Canvas).padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Brand(dark = false)
        Spacer(Modifier.height(32.dp))
        Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.padding(24.dp)) {
                Text("Vinculá tu imprenta", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text("Pedile a la imprenta la dirección de su web. La comprobaremos antes de iniciar sesión.",
                    color = Color(0xFF52677E), modifier = Modifier.padding(top = 8.dp, bottom = 16.dp))
                OutlinedTextField(value = address, onValueChange = { address = it.trim().take(240) },
                    modifier = Modifier.fillMaxWidth(), label = { Text("Dirección de la web") },
                    placeholder = { Text("https://imprenta.ejemplo.com") }, singleLine = true, enabled = !loading)
                if (error != null) Text(error, color = Color(0xFFB3261E), modifier = Modifier.padding(top = 12.dp))
                Button(onClick = { onLink(address) }, enabled = !loading && address.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().padding(top = 18.dp).height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Blue)) {
                    if (loading) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
                    else Text("Comprobar y vincular", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun LoginScreen(loading: Boolean, error: String?, printerUrl: String?,
                        onLogin: (String, String) -> Unit, onChangePrinter: () -> Unit) {
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxSize().background(Canvas).padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Brand(dark = false)
        Spacer(Modifier.height(34.dp))
        Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.padding(24.dp)) {
                Text("Ingresá a tu espacio", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text("Usá la cuenta que te entregó la imprenta.", color = Color(0xFF52677E), modifier = Modifier.padding(top = 6.dp, bottom = 20.dp))
                printerUrl?.let { Text("Imprenta vinculada: $it", color = Blue, fontSize = 12.sp) }
                TextButton(onClick = onChangePrinter, enabled = !loading) { Text("Cambiar imprenta") }
                OutlinedTextField(
                    value = user,
                    onValueChange = { user = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Usuario o correo") },
                    singleLine = true,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Contraseña") },
                    leadingIcon = { Icon(Icons.Default.Lock, null) },
                    trailingIcon = {
                        IconButton(onClick = { visible = !visible }) {
                            Icon(if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility, "Mostrar contraseña")
                        }
                    },
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                )
                if (error != null) Text(error, color = Color(0xFFB3261E), modifier = Modifier.padding(top = 12.dp))
                Button(
                    onClick = { onLogin(user, password) },
                    enabled = !loading,
                    modifier = Modifier.fillMaxWidth().padding(top = 20.dp).height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Orange),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    if (loading) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
                    else Text("Ingresar", fontWeight = FontWeight.Bold)
                }
            }
        }
        Text("Las cuentas se crean y administran desde la Web.", fontSize = 12.sp, color = Color(0xFF60758C), modifier = Modifier.padding(top = 20.dp))
    }
}

@Composable
private fun PointDeskScreen(
    state: AppUiState,
    onRefresh: () -> Unit,
    onLoadOrders: (PointSection, String, Int) -> Unit,
    onOpenOrder: (PointOrder) -> Unit,
    onCloseOrder: () -> Unit,
    onReceive: (Set<String>) -> Unit,
    onDeliver: (String, PointPayment?) -> Unit,
    onLogout: () -> Unit,
    onFinance:(FinanceTab,String,Int)->Unit = {_,_,_->},
    onCommand:(ar.com.lamontana.mobile.data.PointCommand)->Unit = {},
    onRetry:()->Unit = {},
    onRelease:(String,String,String?)->Unit = {_,_,_->},
    onValidateCode:(String)->Unit = {},
    onTransfer:(String,PointPayment,String)->Unit = {_,_,_->},
    onDeliveredPeriod:(String)->Unit = {},
    onMovementDirection:(MovementDirection)->Unit = {},
) {
    val section = state.pointSection
    val point = state.point
    val loading = state.loading || state.pointUncertain
    val page = state.pointPage
    LaunchedEffect(point?.punto) {
        if(point!=null)while(true){
            val zone=java.time.ZoneId.of("America/Argentina/Buenos_Aires")
            val now=java.time.ZonedDateTime.now(zone)
            val midnight=now.toLocalDate().plusDays(1).atStartOfDay(zone)
            kotlinx.coroutines.delay(java.time.Duration.between(now,midnight).toMillis().coerceAtLeast(1000L))
            onRefresh()
        }
    }
    Scaffold(
        topBar = { MobileHeader("RETIRO DE PEDIDOS", onRefresh, onLogout, loading) },
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                PointSection.entries.forEach { item ->
                    NavigationBarItem(
                        modifier = Modifier.guideTarget(when(item) {
                            PointSection.ARRIVING -> "point_arriving"
                            PointSection.READY -> "point_ready"
                            PointSection.DELIVERED -> "point_delivered"
                            PointSection.FINANCE -> "point_finance"
                        }),
                        selected = section == item,
                        enabled = !loading,
                        onClick = { if (item != section) onLoadOrders(item, "", 0) },
                        icon = { Icon(sectionIcon(item), null) },
                        label = { Text(item.title, fontSize = 10.sp) },
                    )
                }
            }
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        ) {
            Text("Tu punto de entrega", color = Blue, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(point?.nombre ?: "Consultando punto…", fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text("Responsable: ${point?.responsable ?: "—"}", color = Color(0xFF5F7288))
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Counter("Por llegar", point?.porLlegar, Orange, Modifier.weight(1f).guideTarget("point_arriving_count"))
                Counter("Para retirar", point?.disponibles, Green, Modifier.weight(1f).guideTarget("point_ready_count"))
                Counter("Entregados hoy", point?.entregados, Blue, Modifier.weight(1f).guideTarget("point_delivered_count"))
            }
            if (state.pointDetail == null) state.error?.let { Notice(it, Color(0xFFFFE9E7), Color(0xFF9B1C1C)) }
            state.message?.let { Notice(it, Color(0xFFE5F5EA), Green) }
            if(state.pointUncertain) Button(enabled=!state.loading,onClick=onRetry){Text("Recuperar registro")}
            if (state.loading) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(24.dp))
            if (section == PointSection.FINANCE) {
                PointFinanceScreen(state,onFinance,onCommand,onMovementDirection)
            } else {
                OrdersSection(section, page, state.pointQuery, state.deliveredPeriod, loading, onLoadOrders, onOpenOrder, onReceive, onDeliveredPeriod)
            }
        }
    }
    if(!state.pointUncertain)state.pointDetail?.let {
        PointOrderDialog(it, point?.nombre.orEmpty(), loading, state.error, state.validatedPointCode, onCloseOrder, onDeliver, onReceive, onCommand, onRelease,onValidateCode,onTransfer)
    }
}

@Composable
private fun OrdersSection(
    section: PointSection,
    page: PointPage,
    appliedQuery: String,
    deliveredPeriod: String,
    loading: Boolean,
    onSearch: (PointSection, String, Int) -> Unit,
    onOpen: (PointOrder) -> Unit,
    onReceive: (Set<String>) -> Unit,
    onDeliveredPeriod: (String) -> Unit,
) {
    val tutorialStep = LocalGuideStep.current?.target
    val showingExample = tutorialStep != null
    var query by remember(section, appliedQuery) { mutableStateOf(appliedQuery) }
    var selected by remember(section, page) { mutableStateOf(emptySet<String>()) }
    var confirming by remember(section, page) { mutableStateOf(false) }
    OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        modifier = Modifier.fillMaxWidth().padding(top = 20.dp).guideTarget("point_search"),
        label = { Text("Buscar pedido, cliente o código") },
        leadingIcon = { Icon(Icons.Default.Search, null) },
        trailingIcon = { IconButton(enabled = !loading, onClick = { onSearch(section, query, 0) }) { Icon(Icons.Default.Search, "Buscar") } },
        singleLine = true,
    )
    Text(section.title, modifier = Modifier.padding(top = 22.dp, bottom = 10.dp).guideTarget("point_orders_title"), fontWeight = FontWeight.Bold, fontSize = 18.sp)
    if (section == PointSection.DELIVERED) {
        Row(Modifier.guideTarget("point_delivered_period"), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            listOf("HOY" to "Hoy", "AYER" to "Ayer", "SEMANA" to "7 días").forEach { (value, label) ->
                FilterChip(selected = deliveredPeriod == value, enabled = !loading,
                    onClick = { onDeliveredPeriod(value) }, label = { Text(label) })
            }
        }
        Text("${page.total} entregas en este período · el contador superior muestra las de hoy",
            fontSize = 12.sp, color = Color(0xFF60758C))
    }
    if (showingExample) GuideSampleOrder(section, tutorialStep)
    if (page.orders.isEmpty() && !loading && !showingExample) EmptySection("Sin pedidos", if (section == PointSection.DELIVERED) "No hubo entregas en este período." else "No hay pedidos para esta búsqueda.")
    if (!showingExample && section == PointSection.ARRIVING && page.orders.isNotEmpty()) {
        Text("Seleccioná los pedidos que el rider ya dejó en el punto.", modifier = Modifier.padding(bottom = 8.dp))
        Button(modifier = Modifier.guideTarget("point_receive_button"), enabled = selected.isNotEmpty() && !loading, onClick = { confirming = true }) {
            Text("Confirmar recepción (${selected.size})")
        }
    }
    val firstReceivable = if (section == PointSection.ARRIVING) page.orders.indexOfFirst { it.puedeRecibir } else -1
    if (!showingExample) page.orders.forEachIndexed { index, order ->
        PointOrderCard(
            order = order,
            enabled = !loading,
            checked = order.pedido in selected,
            guideCard = if (index == 0) when (section) {
                PointSection.READY -> "point_ready_card"
                PointSection.DELIVERED -> "point_delivered_card"
                else -> null
            } else null,
            guideSelect = section == PointSection.ARRIVING && index == firstReceivable,
            onSelect = if (section == PointSection.ARRIVING && order.puedeRecibir) {
                { checked -> selected = if (checked) selected + order.pedido else selected - order.pedido }
            } else null,
            onOpen = { onOpen(order) },
        )
    }
    if (page.total > 25 && !showingExample) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(enabled = !loading && page.page > 0, onClick = { onSearch(section, appliedQuery, page.page - 1) }) { Text("Anterior") }
            TextButton(enabled = !loading && (page.page + 1) * 25 < page.total, onClick = { onSearch(section, appliedQuery, page.page + 1) }) { Text("Siguiente") }
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Confirmar recepción") },
            text = { Text("Confirmá que recibiste físicamente los ${selected.size} pedidos seleccionados. Pasarán a Para retirar.") },
            confirmButton = { Button(onClick = { confirming = false; onReceive(selected) }) { Text("Recibí los pedidos") } },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Volver") } },
        )
    }
}

@Composable
private fun GuideSampleOrder(section: PointSection, step: String) {
    Card(Modifier.fillMaxWidth().padding(bottom = 12.dp), shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFF7FAFF)),
        border = androidx.compose.foundation.BorderStroke(1.dp, Blue)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("EJEMPLO DE LA GUÍA · NO ES UN PEDIDO REAL", color = Blue, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("PED-EJEMPLO", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Ink)
                    Text("Cliente de ejemplo", color = Color(0xFF52677E), fontSize = 13.sp)
                }
                Text(when (section) {
                    PointSection.ARRIVING -> "Listo para recibir"
                    PointSection.READY -> "Para retirar"
                    PointSection.DELIVERED -> "Entregado"
                    PointSection.FINANCE -> ""
                }, color = Green, fontSize = 11.sp)
            }
            if (section == PointSection.ARRIVING) {
                Row(Modifier.guideTarget("point_arriving_select"), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = step == "point_receive_button", onCheckedChange = null, enabled = false)
                    Text("Incluir en la recepción", color = Ink)
                }
                Card(Modifier.guideTarget("point_receive_button"), colors = CardDefaults.cardColors(
                    containerColor = if (step == "point_receive_button") Blue else Color(0xFFE3E8F0)),
                    shape = RoundedCornerShape(10.dp)) {
                    Text("Confirmar recepción (${if (step == "point_receive_button") 1 else 0})",
                        Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        color = if (step == "point_receive_button") Color.White else Color(0xFF52677E))
                }
            }
            if (section == PointSection.READY) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("Saldo pendiente", fontSize = 11.sp, color = Color(0xFF60758C))
                        Text("$ 1.802,00", fontWeight = FontWeight.Bold, color = Ink)
                    }
                    Text("Ver pedido", color = Blue, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                val showCode = step in setOf("point_ready_code", "point_ready_payment", "point_ready_finish")
                val verified = step in setOf("point_ready_payment", "point_ready_finish")
                if (showCode) Column(Modifier.fillMaxWidth().guideTarget("point_ready_code"), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    HorizontalDivider()
                    Text("Código de entrega", fontWeight = FontWeight.Bold, color = Ink, fontSize = 13.sp)
                    Text("AB12CD34", Modifier.fillMaxWidth().border(1.dp, Blue, RoundedCornerShape(8.dp)).padding(10.dp), color = Ink)
                    Text(if (verified) "Código verificado ✓" else "Verificar código", color = if (verified) Green else Blue, fontSize = 12.sp)
                }
                if (verified) Column(Modifier.fillMaxWidth().guideTarget("point_ready_payment"), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("¿Cómo recibís $ 1.802,00?", fontWeight = FontWeight.Bold, color = Ink, fontSize = 13.sp)
                    Text("Transferencia · Cuenta autorizada: Casa Matriz", color = Ink, fontSize = 12.sp)
                    Text("N.º de operación: 12345678", color = Ink, fontSize = 12.sp)
                    Text("Comprobante: foto de ejemplo adjunta", color = Green, fontSize = 12.sp)
                }
                if (step == "point_ready_finish") Card(Modifier.guideTarget("point_ready_finish"),
                    colors = CardDefaults.cardColors(containerColor = Blue), shape = RoundedCornerShape(10.dp)) {
                    Text("Enviar comprobante y entregar", Modifier.padding(horizontal = 14.dp, vertical = 10.dp), color = Color.White)
                }
            }
            if (section == PointSection.DELIVERED) {
                Text("Entrega registrada · Transferencia · $ 1.802,00", color = Ink, fontSize = 12.sp)
                Text("Ver pedido y pagos anteriores", Modifier.guideTarget("point_delivered_open"), color = Blue, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun PointOrderCard(
    order: PointOrder, enabled: Boolean, checked: Boolean, guideCard: String? = null, guideSelect: Boolean = false,
    onSelect: ((Boolean) -> Unit)?, onOpen: () -> Unit,
) {
    val status = if (order.puedeRecibir) "Listo para recibir" else logisticsLabel(order.recorrido)
    Card(
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).then(guideCard?.let { Modifier.guideTarget(it) } ?: Modifier),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("PED-${order.numero}", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text(order.cliente, color = Color(0xFF52677E))
                }
                Box(Modifier.clip(RoundedCornerShape(50)).background(Color(0xFFE5F5EA)).padding(horizontal = 10.dp, vertical = 5.dp)) {
                    Text(status, color = Color(0xFF087532), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.then(if (guideCard == "point_ready_card") Modifier.guideTarget("point_ready_balance") else Modifier)) {
                    if (order.estado == "ENTREGADO" || order.estado == "CERRADO") {
                        Text(if (order.entregaDocumentada) "Entrega y comprobante registrados" else "Entrega completada", fontWeight = FontWeight.Bold, color = Green, fontSize = 12.sp)
                    } else if (order.saldo.toBigDecimalOrNull()?.signum() == 0) {
                        Text("Sin deuda pendiente", fontWeight = FontWeight.Bold)
                    } else {
                        Text("Saldo pendiente", fontSize = 11.sp, color = Color(0xFF6A7B8E))
                        Text(money(order.saldo), fontWeight = FontWeight.Bold)
                    }
                }
                Button(onClick = onOpen, enabled = enabled,
                    modifier = Modifier.then(when (guideCard) {
                        "point_ready_card" -> Modifier.guideTarget("point_ready_open")
                        "point_delivered_card" -> Modifier.guideTarget("point_delivered_open")
                        else -> Modifier
                    })) {
                    Text("Ver pedido", fontSize = 12.sp)
                }
            }
            if (onSelect != null) Row(Modifier.then(if (guideSelect) Modifier.guideTarget("point_arriving_select") else Modifier),
                verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked, onSelect, enabled = enabled)
                Text("Incluir en la recepción")
            }
        }
    }
}

@Composable
private fun PointOrderDialog(
    detail: PointOrderDetail,
    pointName: String,
    loading: Boolean,
    error: String?,
    validatedCode: String?,
    onClose: () -> Unit,
    onDeliver: (String, PointPayment?) -> Unit,
    onReceive: (Set<String>) -> Unit,
    onCommand: (PointCommand) -> Unit,
    onRelease: (String,String,String?) -> Unit,
    onValidateCode: (String) -> Unit,
    onTransfer: (String,PointPayment,String) -> Unit,
) {
    val order = detail.order
    val collect = order.recorrido == "DISPONIBLE_PUNTO" && !detail.transferPending && detail.paymentMethods.isNotEmpty()
    val canDeliver = order.recorrido == "DISPONIBLE_PUNTO" && (detail.deliveryBlocks.isEmpty() || collect)

    var code by remember(order.pedido) { mutableStateOf("") }
    var pendingPdf by remember(order.pedido) { mutableStateOf<String?>(null) }
    val codeVerified=code.length==8 && validatedCode==code
    var method by remember(order.pedido, detail.paymentMethods) {
        mutableStateOf(order.medio.takeIf { it in detail.paymentMethods } ?: detail.paymentMethods.firstOrNull().orEmpty())
    }
    var destination by remember(order.pedido) { mutableStateOf(detail.accounts.firstOrNull()?.id.orEmpty()) }
    var reference by remember(order.pedido) { mutableStateOf("") }
    val transfer = collect && method == "TRANSFERENCIA"
    val balance = order.saldo.toBigDecimalOrNull()?.signum() == 1
    var showWork by remember(order.pedido) { mutableStateOf(false) }
    val action = if(transfer)"Enviar comprobante y entregar" else if (collect) "Confirmar cobro y entrega" else "Confirmar entrega"
    AlertDialog(
        onDismissRequest = onClose,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("PED-${order.numero}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Blue)
                Text(order.cliente, fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Ink)
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Navy).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(if (order.entregaDocumentada) "IMPORTE INFORMADO EN LA ENTREGA" else if (balance && order.recorrido == "DISPONIBLE_PUNTO") "IMPORTE A COBRAR" else "SALDO DEL PEDIDO", color = Color(0xFFB8D4EB), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(money(order.saldo), color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                    Text(if (order.recorrido != "DISPONIBLE_PUNTO") (if (order.entregaDocumentada) "Entrega registrada con comprobante" else "Pedido entregado") else if (balance) "Saldo pendiente para entregar este pedido" else "Sin deuda pendiente", color = Color(0xFFD9E8F5), fontSize = 12.sp)
                }
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(if (order.puedeRecibir) "Listo para confirmar recepción" else logisticsLabel(order.recorrido), fontWeight = FontWeight.SemiBold)
                    if (order.franja.isNotBlank()) Text(order.franja, color = Color(0xFF52677E), fontSize = 12.sp)
                }
                if (order.recorrido == "EN_VIAJE") {
                    Text(if (order.puedeRecibir) {
                        "El rider ya presentó el pedido. Confirmá la recepción después de verificar que lo tenés en el punto."
                    } else {
                        "El rider debe presentar este pedido antes de que puedas confirmar la recepción."
                    })
                }
                if(order.recorrido=="DISPONIBLE_PUNTO") {
                    OutlinedTextField(value=code,onValueChange={code=it.uppercase().trim().take(8)},
                        label={Text("Código de entrega")},enabled=!loading && !codeVerified,
                        singleLine=true,modifier=Modifier.fillMaxWidth())
                    if(codeVerified) Text("Código verificado. Elegí cómo se recibe el pago.",color=Green,fontSize=13.sp,fontWeight=FontWeight.SemiBold)
                    else Button(enabled=!loading && code.length==8,onClick={onValidateCode(code)}){Text(if(loading)"Verificando…" else "Verificar código")}
                }
                if (codeVerified && detail.transferPending) {
                    Text("Transferencia informada · pendiente de acreditación", color = Color(0xFF685223), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    detail.pendingNotice?.let { notice ->
                        if (!detail.proofReady) {
                            Text("Adjuntá una foto legible del comprobante que muestra el cliente. Se enviará a la sucursal.", fontSize = 12.sp)
                            ProofAttachmentPicker(enabled = !loading, onProof = { pendingPdf = it })
                            if(pendingPdf!=null) Text("Comprobante preparado para enviar con la entrega.",color=Green,fontSize=12.sp)
                        } else {
                            Text("Comprobante recibido. El pago seguirá pendiente hasta que la sucursal lo verifique.", fontSize = 12.sp)
                        }
                    }
                }
                else if (codeVerified && order.recorrido == "DISPONIBLE_PUNTO" && order.saldo.toBigDecimalOrNull()?.signum() == 1 &&
                    "TRANSFERENCIA" !in detail.paymentMethods && detail.accounts.isEmpty()) Text(
                    "Transferencia no disponible: Administración debe habilitar una cuenta del punto o de la sucursal de origen.",
                    color = Color(0xFF685223), fontSize = 13.sp)
                if (codeVerified && collect) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("¿Cómo recibís ${money(order.saldo)}?", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text("El cliente eligió ${logisticsLabel(order.medio)} al pedir. Podés registrar cualquiera de estos medios.", color = Color(0xFF52677E), fontSize = 12.sp)
                    }
                    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        detail.paymentMethods.forEach { option ->
                            PaymentOption(logisticsLabel(option), method == option, !loading) { method = option }
                        }
                    }
                    if (transfer) {
                        Text("Cuenta que recibe la transferencia", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            detail.accounts.forEach { account->
                                PaymentOption(account.name,destination==account.id,!loading){destination=account.id}
                            }
                        }
                        detail.accounts.find { it.id == destination }?.let { account ->
                            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Canvas).padding(12.dp)) {
                                Text("DATOS DE LA CUENTA", color = Color(0xFF52677E), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Text(account.instructions, fontSize = 13.sp, color = Ink)
                            }
                        }
                        OutlinedTextField(
                            value = reference,
                            onValueChange = { reference = it.take(160) },
                            label = { Text("Número de operación") },
                            enabled = !loading,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        ProofAttachmentPicker(enabled=!loading,onProof={pendingPdf=it})
                        if(pendingPdf!=null) Text("Comprobante preparado: se enviará a la sucursal.",color=Green,fontSize=12.sp)
                        Text("La foto o el PDF y la referencia informan el pago. La sucursal verificará la acreditación después de la entrega.", color = Color(0xFF685223), fontSize = 12.sp)
                    } else {
                        Text("Confirmá el cobro sólo cuando tengas el efectivo en el punto.", color = Color(0xFF52677E), fontSize = 12.sp)
                    }
                }
                if (order.recorrido == "DISPONIBLE_PUNTO" && !collect) {
                    detail.deliveryBlocks.forEach { Text(it, color = Color(0xFF685223), fontSize = 12.sp) }
                }
                if (detail.works.isNotEmpty() || detail.receipts.isNotEmpty()) {
                    TextButton(onClick = { showWork = !showWork }) { Text(if (showWork) "Ocultar trabajo y pagos" else "Ver trabajo y pagos anteriores") }
                    if (showWork) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        detail.works.forEach { Text("${it.nombre} · ${it.paginas} pág. · ${it.copias} copias", fontSize = 12.sp) }
                        detail.receipts.forEach { Text("${logisticsLabel(it.medio)} · ${money(it.importe)} · ${it.destino}", fontSize = 12.sp) }
                    }
                }
                error?.let { Text(it, color = Color(0xFFB3261E)) }
            }
        },
        confirmButton = {
            if(codeVerified && detail.transferPending && detail.pendingNotice!=null && order.recorrido=="DISPONIBLE_PUNTO")
                Button(enabled=!loading && (detail.proofReady||pendingPdf!=null),onClick={onRelease(code,detail.pendingNotice,pendingPdf)}){Text(if(loading)"Registrando…" else "Enviar y entregar")}
            if (order.puedeRecibir) Button(enabled = !loading, onClick = { onReceive(setOf(order.pedido)) }) {
                Text(if (loading) "Registrando…" else "Confirmar recepción")
            }
            if (canDeliver && codeVerified && !detail.transferPending) Button(
                enabled = !loading && (!transfer || destination.isNotBlank() && reference.isNotBlank() && pendingPdf!=null),
                onClick = {
                    if(transfer) onTransfer(code,PointPayment("TRANSFERENCIA",destination,reference.trim()),requireNotNull(pendingPdf))
                    else onDeliver(code,if(collect)PointPayment(method,"PUNTO_ENTREGA",null) else null)
                },
            ) {
                Text(if (loading) "Registrando…" else action)
            }
        },
        dismissButton = { TextButton(enabled = !loading, onClick = onClose) { Text("Cerrar") } },
    )
}

@Composable
internal fun ProofAttachmentPicker(enabled:Boolean,onProof:(String)->Unit){
    val context=LocalContext.current
    val resolver=context.contentResolver
    var error by remember { mutableStateOf("") }
    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    var cameraFile by remember { mutableStateOf<File?>(null) }
    fun prepare(uri:Uri){
        runCatching {
            val source=requireNotNull(resolver.openInputStream(uri)).use { it.readBytes() }
            require(source.isNotEmpty() && source.size<=10*1024*1024)
            if(source.size>=5 && source.copyOfRange(0,5).contentEquals("%PDF-".toByteArray())){
                require(source.size<=2097152)
                error="";onProof(Base64.encodeToString(source,Base64.NO_WRAP));return@runCatching
            }
            val options=BitmapFactory.Options().apply { inJustDecodeBounds=true }
            BitmapFactory.decodeByteArray(source,0,source.size,options)
            require(options.outWidth>0 && options.outHeight>0)
            val sample=generateSequence(1){it*2}.first{options.outWidth/it<=1200 && options.outHeight/it<=1600}
            val bitmap=requireNotNull(BitmapFactory.decodeByteArray(source,0,source.size,BitmapFactory.Options().apply{inSampleSize=sample}))
            val pdf=PdfDocument()
            try{
                val page=pdf.startPage(PdfDocument.PageInfo.Builder(595,842,1).create())
                val scale=minOf(555f/bitmap.width,802f/bitmap.height)
                val w=bitmap.width*scale;val h=bitmap.height*scale
                page.canvas.drawBitmap(bitmap,null,android.graphics.RectF((595-w)/2,(842-h)/2,(595+w)/2,(842+h)/2),null)
                pdf.finishPage(page)
                val output=ByteArrayOutputStream();pdf.writeTo(output)
                require(output.size() in 1..2097152)
                error="";onProof(Base64.encodeToString(output.toByteArray(),Base64.NO_WRAP))
            }finally{pdf.close();bitmap.recycle()}
        }.onFailure{error="No pudimos preparar el comprobante. Elegí una foto de hasta 10 MiB o un PDF de hasta 2 MiB."}
    }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->if(uri!=null)prepare(uri)}
    val camera=rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()){saved->
        val uri=cameraUri
        if(saved && uri!=null)prepare(uri)
        cameraFile?.delete();cameraFile=null;cameraUri=null
    }
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
        TextButton(enabled=enabled,onClick={runCatching {
            val dir=File(context.cacheDir,"proofs").apply{mkdirs()}
            val file=File.createTempFile("transferencia-",".jpg",dir)
            val uri=FileProvider.getUriForFile(context,"${context.packageName}.proofs",file)
            cameraFile=file;cameraUri=uri;camera.launch(uri)
        }.onFailure{error="No pudimos abrir la cámara."}}){Text("Sacar foto")}
        TextButton(enabled=enabled,onClick={picker.launch(arrayOf("image/*","application/pdf"))}){Text("Elegir foto o PDF")}
    }
    if(error.isNotBlank())Text(error,color=Color(0xFFB3261E),fontSize=12.sp)
}

@Composable
private fun PaymentOption(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) Color(0xFFEAF2FF) else Color.White)
            .border(1.dp, if (selected) Blue else Color(0xFFD8E2EE), RoundedCornerShape(10.dp))
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Text(label, color = Ink, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, fontSize = 13.sp)
    }
}

@Composable
private fun PendingRoleScreen(title: String, message: String, onLogout: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Canvas).padding(24.dp), verticalArrangement = Arrangement.Center) {
        Brand(false)
        Card(Modifier.fillMaxWidth().padding(top = 28.dp), shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(24.dp)) {
                Icon(Icons.Default.LocalShipping, null, tint = Blue, modifier = Modifier.size(44.dp))
                Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp))
                Text(message, color = Color(0xFF52677E), modifier = Modifier.padding(top = 8.dp))
                TextButton(onClick = onLogout, modifier = Modifier.padding(top = 18.dp)) { Text("Cerrar sesión") }
            }
        }
    }
}

@Composable
internal fun MobileHeader(section: String, onRefresh: () -> Unit, onLogout: () -> Unit, loading: Boolean) {
    Column(Modifier.fillMaxWidth().background(Navy).padding(horizontal = 12.dp, vertical = 6.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Brand(true, compact = true)
        Spacer(Modifier.weight(1f))
        Row(Modifier.guideTarget("header_actions"), verticalAlignment = Alignment.CenterVertically) {
        LocalMobileHelp.current?.let { help ->
            IconButton(enabled = !loading, onClick = help) { Icon(Icons.Default.HelpOutline, "Ayuda: tutorial de esta sección", tint = Color.White) }
        }
        IconButton(enabled = !loading, onClick = onRefresh) { Icon(Icons.Default.Refresh, "Actualizar", tint = Color.White) }
        IconButton(enabled = !loading, onClick = onLogout) { Icon(Icons.Default.Logout, "Cerrar sesión", tint = Color.White) }
        }
    }
        val admin = LocalAdminNavigation.current
        if (admin == null) Text(section, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        else AdminMenu(admin)
    }
}

@Composable
internal fun Brand(dark: Boolean, compact: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        MountainLogo(Modifier.size(if (compact) 38.dp else 58.dp))
        Spacer(Modifier.width(10.dp))
        Column {
            Text("La Montaña", color = if (dark) Color.White else Navy, fontWeight = FontWeight.ExtraBold, fontSize = if (compact) 17.sp else 25.sp)
            Text("IMPRESIONES", color = Orange, fontWeight = FontWeight.Bold, fontSize = if (compact) 8.sp else 11.sp, letterSpacing = 1.5.sp)
        }
    }
}

@Composable
private fun MountainLogo(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        drawCircle(Orange, radius = size.minDimension / 2)
        val mountain = Path().apply {
            moveTo(size.width * .08f, size.height * .78f)
            lineTo(size.width * .42f, size.height * .30f)
            lineTo(size.width * .57f, size.height * .52f)
            lineTo(size.width * .72f, size.height * .27f)
            lineTo(size.width * .94f, size.height * .78f)
            close()
        }
        drawPath(mountain, Navy)
        val snow = Path().apply {
            moveTo(size.width * .28f, size.height * .50f)
            lineTo(size.width * .42f, size.height * .30f)
            lineTo(size.width * .53f, size.height * .46f)
            lineTo(size.width * .61f, size.height * .39f)
            lineTo(size.width * .72f, size.height * .27f)
            lineTo(size.width * .80f, size.height * .46f)
            lineTo(size.width * .70f, size.height * .42f)
            lineTo(size.width * .59f, size.height * .59f)
            lineTo(size.width * .46f, size.height * .46f)
            lineTo(size.width * .36f, size.height * .58f)
            close()
        }
        drawPath(snow, Color.White)
    }
}

@Composable
private fun Counter(label: String, value: Int?, color: Color, modifier: Modifier) {
    Card(modifier, shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.padding(12.dp)) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(color))
            Text((value ?: 0).toString(), fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 5.dp))
            Text(label, fontSize = 11.sp, color = Color(0xFF5E7186))
        }
    }
}

@Composable
internal fun Notice(text: String, background: Color, foreground: Color) {
    Box(Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(12.dp)).background(background).padding(14.dp)) {
        Text(text, color = foreground, fontSize = 13.sp)
    }
}

@Composable
private fun EmptySection(title: String, description: String) {
    Card(Modifier.fillMaxWidth().padding(top = 20.dp), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(18.dp)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text(description, color = Color(0xFF52677E), modifier = Modifier.padding(top = 6.dp))
        }
    }
}

private fun sectionIcon(section: PointSection): ImageVector = when (section) {
    PointSection.ARRIVING -> Icons.Default.LocalShipping
    PointSection.READY -> Icons.Default.Inventory2
    PointSection.DELIVERED -> Icons.Default.CheckCircle
    PointSection.FINANCE -> Icons.Default.AccountBalanceWallet
}

internal fun logisticsLabel(value: String): String = when (value) {
    "EN_VIAJE" -> "En viaje"
    "DISPONIBLE_PUNTO", "LISTO_RETIRO" -> "Disponible para retirar"
    "ENTREGADO" -> "Entregado"
    else -> value.replace('_', ' ').lowercase().replaceFirstChar(Char::uppercase)
}

internal fun money(value: String): String = value.toBigDecimalOrNull()?.let { amount ->
    val parts = String.format(java.util.Locale.US, "%.2f", amount).split('.')
    "$ " + parts[0].reversed().chunked(3).joinToString(".").reversed() + "," + parts[1]
} ?: "$ 0,00"

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun LoginPreview() = LaMontanaTheme { LoginScreen(false, null, "https://imprenta.ejemplo.com", { _, _ -> }, {}) }

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun PointPreview() = LaMontanaTheme {
    PointDeskScreen(
        state = AppUiState(
            point = PointContext("1", "Punto Caballito", "Responsable Caballito", true, 3, 5, 18),
            pointPage = PointPage(listOf(
                PointOrder("1", 176, "Martín Gómez", "LISTO_PARA_ENTREGA", "DISPONIBLE_PUNTO", "1137.00", "EFECTIVO", "2026-11-02T12:00:00Z"),
                PointOrder("2", 143, "Sofía Rossi", "LISTO_PARA_ENTREGA", "DISPONIBLE_PUNTO", "0.00", "TRANSFERENCIA", "2026-11-02T12:00:00Z"),
            ), 2, 0),
        ),
        onRefresh = {},
        onLoadOrders = { _, _, _ -> },
        onOpenOrder = { _ -> },
        onCloseOrder = {},
        onReceive = { _ -> },
        onDeliver = { _, _ -> },
        onLogout = {},
    )
}
