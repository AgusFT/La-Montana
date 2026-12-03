package ar.com.lamontana.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.com.lamontana.mobile.model.MobileDestination
import ar.com.lamontana.mobile.model.PointSection
import ar.com.lamontana.mobile.ui.Blue
import ar.com.lamontana.mobile.ui.Ink
import kotlin.math.roundToInt

internal data class GuideStep(val title: String, val text: String, val target: String, val fallbackTarget: String? = null)
internal data class MobileGuide(val key: String, val title: String, val steps: List<GuideStep>)
internal fun mobileGuide(destination: MobileDestination, cashAccess: Boolean, admin: Boolean,
    pointSection: PointSection = PointSection.READY): MobileGuide? {
    val account = GuideStep("Tu espacio de trabajo", "Usá Actualizar para consultar novedades. El botón Ayuda vuelve a abrir esta guía cuando la necesites. Cerrá sesión al terminar si compartís el teléfono.", "header_actions")
    return when (destination) {
        MobileDestination.POINT -> when (pointSection) {
            PointSection.ARRIVING -> MobileGuide("punto-por-llegar", "Guía · Por llegar", listOf(
                GuideStep("Pedidos que vienen al punto", "Esta bandeja muestra los pedidos enviados al punto. El contador Por llegar refleja los pedidos que todavía no confirmaste como recibidos.", "point_arriving_count"),
                GuideStep("Encontrá el pedido", "Buscá por número PED, nombre del cliente o código. Compará la lista con lo que te entrega el repartidor.", "point_search"),
                GuideStep("Marcá sólo lo que llegó", "En cada pedido que tengas físicamente, marcá Incluir en la recepción. Si alguno falta, dejalo sin marcar.", "point_arriving_select", "point_orders_title"),
                GuideStep("Confirmá la recepción", "Cuando termines de marcar, tocá Confirmar recepción y revisá la confirmación. Los pedidos recibidos pasan a Para retirar.", "point_receive_button", "point_orders_title")))
            PointSection.READY -> MobileGuide("punto-para-retirar", "Guía · Para retirar", listOf(
                GuideStep("Pedidos listos", "Esta bandeja reúne los pedidos que ya están en tu punto. El contador Para retirar se actualiza a medida que recibís y entregás pedidos.", "point_ready_count"),
                GuideStep("Buscá al cliente", "Cuando llega la persona, buscá su nombre o el número PED. Abrí Ver pedido y revisá el cliente, el trabajo y el importe que indica la pantalla.", "point_search"),
                GuideStep("Pedí el código de entrega", "Tocá Ver pedido y pedile al cliente su código de entrega de ocho caracteres. Ingresalo y tocá Verificar código; recién entonces se habilitan los medios de pago.", "point_ready_open", "point_orders_title"),
                GuideStep("Registrá el cobro si corresponde", "Revisá el saldo a cobrar. Confirmá efectivo sólo cuando lo tengas. Para transferencia elegí la cuenta autorizada, cargá el número de operación y adjuntá una foto o PDF del comprobante.", "point_ready_balance", "point_orders_title"),
                GuideStep("Terminá la entrega", "Dentro de Ver pedido, con el código verificado y el cobro resuelto, confirmá la entrega. Si no hay deuda, entregalo con el código correcto sin registrar otro cobro.", "point_ready_open", "point_orders_title")))
            PointSection.DELIVERED -> MobileGuide("punto-entregados", "Guía · Entregados", listOf(
                GuideStep("Entregas registradas", "Acá aparecen los pedidos que ya entregaste. El contador superior muestra los entregados de hoy; la lista puede abarcar otros días.", "point_delivered_count"),
                GuideStep("Elegí el período", "Usá Hoy, Ayer o 7 días para acotar la lista por fecha de entrega. El total debajo de los filtros corresponde al período elegido.", "point_delivered_period"),
                GuideStep("Buscá una entrega", "También podés buscar por pedido o cliente dentro de la lista para encontrar una entrega puntual.", "point_search"),
                GuideStep("Consultá el detalle", "En Ver pedido podés consultar el cliente, el trabajo, el importe registrado y los pagos anteriores. La verificación bancaria posterior corresponde a la imprenta.", "point_delivered_open", "point_orders_title")))
            PointSection.FINANCE -> MobileGuide("punto-finanzas", "Guía · Finanzas", listOf(
                GuideStep("Cobros del punto", "Cobros resume el efectivo y las transferencias recibidas por el punto. Las transferencias directas a sucursal se muestran por separado.", "finance_collections"),
                GuideStep("Leé los importes", "El importe principal indica lo recibido por el punto en el período. Debajo se discriminan efectivo, transferencias al punto y dinero enviado directo a sucursal.", "finance_summary", "finance_collections"),
                GuideStep("Abrí Movimientos", "Movimientos muestra el detalle de cada operación: pedido o rendición, importe, medio de pago, destinatario y fecha.", "finance_movements"),
                GuideStep("Ingresos", "En Ingresos consultá los cobros y comprobantes asociados a pedidos. Podés elegir Hoy, Ayer o 7 días y tocar una fila para ver su detalle.", "finance_income", "finance_movements"),
                GuideStep("Filtrá las fechas", "Elegí Hoy, Ayer o 7 días para consultar los ingresos de ese período. El resumen de Cobros usa estos mismos filtros.", "finance_period", "finance_movements"),
                GuideStep("Egresos", "En Egresos ves las rendiciones y devoluciones. Para estas operaciones podés usar períodos más amplios: este mes, 6 meses o este año.", "finance_outgoing", "finance_movements"),
                GuideStep("Revisá cada movimiento", "La lista discrimina el importe, el medio, el destinatario y la fecha. Tocá una fila para ver referencia y estado; para el punto una rendición informada figura como rendida.", "finance_movement_list", "finance_movements"),
                GuideStep("Rendiciones", "En Rendiciones ves cuánto dinero del punto queda disponible para entregar a la imprenta y a qué destinatarios estás autorizado a rendir.", "finance_remittances"),
                GuideStep("Informá una rendición", "Cuando entregues el dinero, elegí el importe, el destinatario y el método. Cargá los datos de la entrega y el comprobante si corresponde; la imprenta verificará después la recepción.", "finance_remittance_button", "finance_remittances")))
        }
        MobileDestination.BRANCH -> {
            val steps = mutableListOf(account,
                GuideStep("Pedidos del mostrador", "Para retirar reúne los pedidos listos. Buscá por cliente o número PED. En camino muestra los pedidos que todavía están llegando a esta sucursal.", "branch_ready"),
                GuideStep("Cobrar y entregar", "Abrí el pedido desde Para retirar, revisá el saldo y seguí las indicaciones. Confirmá un cobro sólo después de recibir el efectivo o verificar la transferencia.", "branch_search"),
                GuideStep("Entregados por período", "Elegí Hoy, 7 días o Este mes en Entregados. El filtro usa la fecha real de entrega y se combina con la búsqueda. El historial completo está en la Web.", "branch_delivered"))
            if (cashAccess) steps.addAll(listOf(
                GuideStep("Caja ordenada", "En Caja, Ingresos y Egresos separan los movimientos. Movimientos muestra ambos. Cada registro indica origen, medio, referencia y estado.", "cash_tabs"),
                GuideStep("Validar lo recibido", "En Caja → Validaciones aparecen los ingresos pendientes. Abrí el detalle y el comprobante; corroborá el dinero en Mercado Pago, el banco o en efectivo antes de confirmar.", "cash_validations"),
                GuideStep("Si se corta la conexión", "En Caja, si no se pudo confirmar la respuesta al guardar, usá Recuperar esta validación. Se recupera el mismo registro para evitar duplicados.", "cash_tabs")))
            if (admin) steps.add(GuideStep("Historial y gestión", "La Web conserva las consultas completas, los arqueos y la configuración. Mobile permite resolver las tareas habituales del mostrador sin perder su registro.", "header_actions"))
            MobileGuide("sucursal-${if (cashAccess) "caja" else "entregas"}", "Guía de sucursal", steps)
        }
        MobileDestination.RIDER -> MobileGuide("rider", "Guía del repartidor", listOf(account,
            GuideStep("Revisar el recorrido", "Abrí el recorrido asignado y revisá los pedidos y sus destinos antes de salir. Los estados se comparten con las sucursales y los puntos.", "rider_current"),
            GuideStep("Registrar cada parada", "Entrá al pedido de la parada y elegí la acción que corresponda. Confirmá sólo lo que efectivamente ocurrió; si no pudiste entregar, registrá el intento y su motivo.", "rider_current"),
            GuideStep("Entregar en un punto", "En Puntos, presentá los pedidos al responsable para que pueda confirmar la recepción. Actualizá el recorrido para consultar los estados.", "rider_points")))
        MobileDestination.PRINTERS, MobileDestination.PAUSES -> MobileGuide("administracion", "Guía de administración", listOf(account,
            GuideStep("Cambiar de herramienta", "El menú de administración permite entrar al mostrador, las impresoras y la disponibilidad. Las opciones dependen de tu cuenta.", "admin_menu"),
            GuideStep("Impresoras", "En Impresoras, consultá el estado de cada equipo antes de cambiarlo. Confirmá sólo la situación que verificaste.", "admin_search"),
            GuideStep("Disponibilidad", "En Pausas, revisá las sucursales y puntos antes de pausarlos o reanudarlos. Leé el impacto que indica la pantalla.", "admin_search"),
            GuideStep("Caja y validaciones", "Desde el menú entrá a Mostrador y elegí la sucursal para consultar Caja. En Validaciones corroborá el dinero recibido antes de confirmar.", "admin_menu")))
        else -> null
    }
}

internal val LocalMobileHelp = staticCompositionLocalOf<(() -> Unit)?> { null }
internal val LocalGuideStep = staticCompositionLocalOf<GuideStep?> { null }
private val LocalGuideTargets = staticCompositionLocalOf<MutableMap<String, Rect>?> { null }

internal fun Modifier.guideTarget(id: String): Modifier = composed {
    val targets = LocalGuideTargets.current
    val requester = remember { BringIntoViewRequester() }
    val activeTarget = LocalGuideStep.current?.target
    DisposableEffect(targets, id) { onDispose { targets?.remove(id) } }
    LaunchedEffect(activeTarget, id) {
        if (activeTarget == id) requester.bringIntoView()
    }
    if (targets == null) this else this.bringIntoViewRequester(requester).onGloballyPositioned { targets[id] = it.boundsInRoot() }
}

@Composable
internal fun MobileTutorialHost(state: AppUiState, onNavigate: (GuideStep) -> Unit, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val guide = mobileGuide(state.destination, state.branchContext?.canSeeCash(state.branchId.orEmpty(), state.profile) == true,
        state.profile?.rol == "ADMIN_ADMIN", state.pointSection)
    val prefs = remember { context.getSharedPreferences("mobile-help", android.content.Context.MODE_PRIVATE) }
    val account = state.profile?.correo.orEmpty()
    val accountKey = remember(account) { java.security.MessageDigest.getInstance("SHA-256").digest(account.toByteArray()).joinToString("") { "%02x".format(it) } }
    val key = "$accountKey:${guide?.key}:v1"
    val firstPointGuideKey = "$accountKey:punto:v1"
    var show by remember(key) { mutableStateOf(false) }
    var step by remember(key) { mutableIntStateOf(prefs.getInt("$key:step", 0)) }
    // Ofrecer una sola vez; se puede reabrir siempre desde Ayuda.
    LaunchedEffect(key, state.loading, state.branchContext) {
        val ready = state.destination != MobileDestination.BRANCH || state.branchContext != null
        val offered = prefs.getBoolean(if (state.destination == MobileDestination.POINT) firstPointGuideKey else key, false)
        if (guide != null && ready && !state.loading && !offered) show = true
    }
    fun close() {
        val editor = prefs.edit().putBoolean(key, true).putInt("$key:step", step)
        if (state.destination == MobileDestination.POINT) editor.putBoolean(firstPointGuideKey, true)
        editor.apply()
        show = false
    }
    val activeStep = guide?.let { it.steps.getOrNull(step.coerceIn(0, it.steps.lastIndex)) }
    LaunchedEffect(show, activeStep, state.loading, state.destination) {
        if (show && !state.loading && activeStep != null) onNavigate(activeStep)
    }
    val targets = remember { mutableStateMapOf<String, Rect>() }
    var origin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.boundsInRoot().topLeft }) {
        CompositionLocalProvider(LocalMobileHelp provides guide?.let { { step = 0; show = true } },
            LocalGuideStep provides activeStep.takeIf { show }, LocalGuideTargets provides targets) { content() }
        if (show && guide != null) {
            val current = step.coerceIn(0, guide.steps.lastIndex)
            val page = guide.steps[current]
            BackHandler { close() }
            val focus = targets[page.target] ?: page.fallbackTarget?.let(targets::get)
            GuideSpotlight(guide, current, focus?.translate(-origin.x, -origin.y),
                onClose = { close() },
                onPrevious = { step = current - 1; prefs.edit().putInt("$key:step", step).apply() },
                onNext = { if (current == guide.steps.lastIndex) close() else { step = current + 1; prefs.edit().putInt("$key:step", step).apply() } })
        }
    }
}

@Composable
private fun GuideSpotlight(guide: MobileGuide, index: Int, focus: Rect?, onClose: () -> Unit,
    onPrevious: () -> Unit, onNext: () -> Unit) {
    val density = LocalDensity.current
    val margin = with(density) { 12.dp.toPx() }
    val gap = with(density) { 18.dp.toPx() }
    var cardHeight by remember { mutableIntStateOf(0) }
    val blocker = remember { MutableInteractionSource() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        val bounds = focus?.let { Rect(
            (it.left - 5.dp.toPx(density)).coerceIn(margin, width - margin),
            (it.top - 5.dp.toPx(density)).coerceIn(margin, height - margin),
            (it.right + 5.dp.toPx(density)).coerceIn(margin, width - margin),
            (it.bottom + 5.dp.toPx(density)).coerceIn(margin, height - margin)
        ) }?.takeIf { it.width > 0f && it.height > 0f }
        Canvas(Modifier.fillMaxSize().clickable(interactionSource = blocker, indication = null) { }) {
            val shade = Color(0xC9000C1B)
            if (bounds == null) drawRect(shade)
            else {
                drawRect(shade, size = androidx.compose.ui.geometry.Size(size.width, bounds.top))
                drawRect(shade, topLeft = androidx.compose.ui.geometry.Offset(0f, bounds.bottom),
                    size = androidx.compose.ui.geometry.Size(size.width, size.height - bounds.bottom))
                drawRect(shade, topLeft = androidx.compose.ui.geometry.Offset(0f, bounds.top),
                    size = androidx.compose.ui.geometry.Size(bounds.left, bounds.height))
                drawRect(shade, topLeft = androidx.compose.ui.geometry.Offset(bounds.right, bounds.top),
                    size = androidx.compose.ui.geometry.Size(size.width - bounds.right, bounds.height))
                drawRoundRect(Blue, topLeft = bounds.topLeft,
                    size = androidx.compose.ui.geometry.Size(bounds.width, bounds.height),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(14.dp.toPx()), style = Stroke(3.dp.toPx()))
            }
        }
        val cardWidth = (maxWidth - 32.dp).coerceAtMost(380.dp)
        val maxCardHeight = maxHeight - 24.dp
        val cardPixels = if (cardHeight == 0) with(density) { 240.dp.toPx() } else cardHeight.toFloat()
        val top = if (bounds == null) (height - cardPixels) / 2 else {
            val below = height - bounds.bottom - gap - margin
            val above = bounds.top - gap - margin
            if (below >= cardPixels || below >= above) bounds.bottom + gap else bounds.top - gap - cardPixels
        }
        Card(Modifier.width(cardWidth).offset {
            IntOffset(((width - with(density) { cardWidth.toPx() }) / 2).roundToInt(),
                top.coerceIn(margin, (height - cardPixels - margin).coerceAtLeast(margin)).roundToInt())
        }.onSizeChanged { cardHeight = it.height },
            shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFFF4EFF8)),
            elevation = CardDefaults.cardElevation(defaultElevation = 12.dp)) {
            Column(Modifier.heightIn(max = maxCardHeight).verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(guide.title, fontSize = 20.sp, color = Ink)
                Text("Paso ${index + 1} de ${guide.steps.size}", color = Blue, fontSize = 12.sp)
                LinearProgressIndicator(progress = { (index + 1f) / guide.steps.size }, modifier = Modifier.fillMaxWidth())
                Text(guide.steps[index].title, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(guide.steps[index].text, fontSize = 14.sp, lineHeight = 20.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    if (index > 0) TextButton(onClick = onPrevious) { Text("Anterior") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onClose) { Text("Cerrar") }
                    Button(onClick = onNext) { Text(if (index == guide.steps.lastIndex) "Entendido" else "Siguiente") }
                }
            }
        }
    }
}

private fun androidx.compose.ui.unit.Dp.toPx(density: androidx.compose.ui.unit.Density): Float = with(density) { toPx() }
