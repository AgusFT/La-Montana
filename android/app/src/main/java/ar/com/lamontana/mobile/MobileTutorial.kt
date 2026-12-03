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
import ar.com.lamontana.mobile.model.BranchSection
import ar.com.lamontana.mobile.ui.Blue
import ar.com.lamontana.mobile.ui.Ink
import kotlin.math.roundToInt

internal data class GuideStep(val title: String, val text: String, val target: String, val fallbackTarget: String? = null)
internal data class MobileGuide(val key: String, val title: String, val steps: List<GuideStep>)
internal fun mobileGuide(destination: MobileDestination, cashAccess: Boolean, admin: Boolean,
    pointSection: PointSection = PointSection.READY, branchSection: BranchSection = BranchSection.READY,
    riderSection: RiderSection = RiderSection.CURRENT): MobileGuide? {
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
                GuideStep("Pedí el código de entrega", "Tocá Ver pedido y pedile al cliente su código de entrega de ocho caracteres. Ingresalo y tocá Verificar código; recién entonces se habilitan los medios de pago.", "point_ready_code", "point_orders_title"),
                GuideStep("Registrá el cobro si corresponde", "Revisá el saldo a cobrar. Confirmá efectivo sólo cuando lo tengas. Para transferencia elegí la cuenta autorizada, cargá el número de operación y adjuntá una foto o PDF del comprobante.", "point_ready_payment", "point_orders_title"),
                GuideStep("Terminá la entrega", "Con el código verificado y el cobro resuelto, confirmá la entrega. Si no hay deuda, entregalo con el código correcto sin registrar otro cobro.", "point_ready_finish", "point_orders_title")))
            PointSection.DELIVERED -> MobileGuide("punto-entregados", "Guía · Entregados", listOf(
                GuideStep("Entregas registradas", "Acá aparecen los pedidos que ya entregaste. El contador superior muestra los entregados de hoy; la lista puede abarcar otros días.", "point_delivered_count"),
                GuideStep("Elegí el período", "Usá Hoy, Ayer o 7 días para acotar la lista por fecha de entrega. El total debajo de los filtros corresponde al período elegido.", "point_delivered_period"),
                GuideStep("Buscá una entrega", "También podés buscar por pedido o cliente dentro de la lista para encontrar una entrega puntual.", "point_search"),
                GuideStep("Consultá el detalle", "En Ver pedido podés consultar el cliente, el trabajo, el importe registrado y los pagos anteriores. La verificación bancaria posterior corresponde a la imprenta.", "point_delivered_open", "point_orders_title")))
            PointSection.FINANCE -> MobileGuide("punto-finanzas", "Guía · Finanzas", listOf(
                GuideStep("Cobros del punto", "Cobros resume el efectivo y las transferencias recibidas por el punto. Las transferencias directas a sucursal se muestran por separado.", "finance_collections"),
                GuideStep("Total gestionado", "El importe principal reúne los cobros recibidos por el punto y las transferencias que el cliente hizo directo a sucursal en el período elegido.", "finance_summary", "finance_collections"),
                GuideStep("Cómo se forma el total", "El bloque verde separa efectivo y transferencias al punto. El azul muestra las transferencias directas a la imprenta. Debajo aparece el total; lo pendiente de clientes se informa aparte.", "finance_composition", "finance_collections"),
                GuideStep("Abrí Movimientos", "Movimientos muestra el detalle de cada operación: pedido o rendición, importe, medio de pago, destinatario y fecha.", "finance_movements"),
                GuideStep("Ingresos", "En Ingresos consultá los cobros y comprobantes asociados a pedidos. Podés elegir Hoy, Ayer o 7 días y tocar una fila para ver su detalle.", "finance_income", "finance_movements"),
                GuideStep("Filtrá las fechas", "Elegí Hoy, Ayer o 7 días para consultar los ingresos de ese período. El resumen de Cobros usa estos mismos filtros.", "finance_period", "finance_movements"),
                GuideStep("Egresos", "En Egresos ves las rendiciones y devoluciones. Para estas operaciones podés usar períodos más amplios: este mes, 6 meses o este año.", "finance_outgoing", "finance_movements"),
                GuideStep("Revisá cada movimiento", "La lista discrimina el importe, el medio, el destinatario y la fecha. Tocá una fila para ver referencia y estado; para el punto una rendición informada figura como rendida.", "finance_movement_list", "finance_movements"),
                GuideStep("Rendiciones", "En Rendiciones ves cuánto dinero del punto queda disponible para entregar a la imprenta y a qué destinatarios estás autorizado a rendir.", "finance_remittances"),
                GuideStep("Informá una rendición", "Cuando entregues el dinero, elegí el importe, el destinatario y el método. Cargá los datos de la entrega y el comprobante si corresponde; la imprenta verificará después la recepción.", "finance_remittance_button", "finance_remittances")))
        }
        MobileDestination.BRANCH -> when (branchSection) {
            BranchSection.READY -> MobileGuide("sucursal-para-retirar", "Guía · Para retirar", listOf(
                GuideStep("Pedidos del mostrador", "Acá están los pedidos listos en esta sucursal. Tocá el nombre de arriba para cambiar de sucursal si tenés acceso a más de una.", "branch_location"),
                GuideStep("Encontrá el pedido", "Buscá por cliente o número PED y abrí la tarjeta para consultar el saldo y la situación de entrega.", "branch_search"),
                GuideStep("Comprobá el código", "Abrí el pedido y pedile al cliente su código de entrega. Ingresalo y tocá Comprobar código antes de continuar. Si es un invitado que retira en mostrador, verificá nombre y número de pedido.", "branch_example_action", "branch_orders_title"),
                GuideStep("Revisá el saldo", "El pedido de ejemplo muestra un saldo. Si ya está pago, sólo corresponde confirmar la entrega; si falta cobrar, elegí el medio habilitado.", "branch_example_balance", "branch_orders_title"),
                GuideStep("Cobrá si corresponde", "Para efectivo, confirmá sólo cuando recibas el dinero. Para transferencia, corroborá la acreditación en la cuenta de la sucursal antes de registrarla.", "branch_example_payment", "branch_orders_title"),
                GuideStep("Confirmá la entrega", "Con el código comprobado y el cobro resuelto, verificá a la persona y registrá la entrega física del pedido.", "branch_example_action", "branch_orders_title")))
            BranchSection.ARRIVING -> MobileGuide("sucursal-en-camino", "Guía · En camino", listOf(
                GuideStep("Pedidos hacia la sucursal", "Esta bandeja reúne los pedidos enviados desde otra sucursal hacia esta sucursal. Si salen desde acá hacia puntos o domicilios, usá Despacho.", "branch_orders_title"),
                GuideStep("Identificá el pedido", "Buscá por cliente o número PED y compará los datos con el paquete que dejó el repartidor.", "branch_search"),
                GuideStep("Verificá lo recibido", "Abrí el pedido de ejemplo y comprobá que haya llegado realmente a la sucursal. Si todavía no llegó, no registres la llegada.", "branch_example_card", "branch_orders_title"),
                GuideStep("Confirmá la llegada", "Cuando lo tengas físicamente, marcá la confirmación y tocá Confirmar llegada. El pedido pasará a Para retirar.", "branch_example_action", "branch_orders_title")))
            BranchSection.DELIVERED -> MobileGuide("sucursal-entregados", "Guía · Entregados", listOf(
                GuideStep("Entregas de la sucursal", "Acá consultás los pedidos entregados. Los datos completos y el historial más amplio se encuentran en la Web.", "branch_orders_title"),
                GuideStep("Elegí el período", "Filtrá por Hoy, 7 días o Este mes según la fecha real de entrega.", "branch_delivered_period"),
                GuideStep("Buscá una entrega", "Combiná el filtro con el nombre del cliente o el número PED para encontrar un pedido.", "branch_search"),
                GuideStep("Consultá el detalle", "Abrí una entrega para revisar el cliente, el saldo, la fecha y los cobros registrados.", "branch_example_action", "branch_orders_title")))
            BranchSection.DISPATCH -> MobileGuide("sucursal-despacho", "Guía · Despacho", listOf(
                GuideStep("Prepará los pedidos", "En el paso 1 aparecen los pedidos de esta sucursal listos para preparar. Seleccioná los paquetes completos y confirmá su preparación.", "branch_dispatch_prepare"),
                GuideStep("Elegí lo que sale", "En el paso 2 se muestran los paquetes ya preparados. Marcá sólo los que estás entregando físicamente al Rider.", "branch_dispatch_list", "branch_dispatch_handoff"),
                GuideStep("Asigná un Rider", "Elegí al Rider activo que recibe los paquetes. El recorrido se genera al confirmar la entrega física.", "branch_dispatch_rider", "branch_dispatch_handoff"),
                GuideStep("Iniciá el reparto", "Al confirmar, los pedidos pasan a En viaje y aparecen en la app del Rider. En camino muestra los pedidos que vienen hacia esta sucursal.", "branch_dispatch_action", "branch_dispatch_handoff")))
            BranchSection.CASH -> if (!cashAccess) null else MobileGuide("sucursal-caja", "Guía · Caja", listOf(
                GuideStep("Saldo del ciclo actual", "La tarjeta principal muestra el saldo registrado desde el último arqueo. Al cerrar la caja en la Web comienza un ciclo nuevo en cero.", "cash_balance"),
                GuideStep("Ingresos", "En Ingresos ves los cobros y rendiciones recibidas. Cada movimiento indica origen, importe y medio.", "cash_income"),
                GuideStep("De dónde sale el saldo", "Ingresos en efectivo y por transferencia, menos egresos en efectivo y por transferencia: abajo ves el resultado. Con Hoy, Ayer o 7 días, el cálculo corresponde a ese período.", "cash_period_balance"),
                GuideStep("Egresos", "Egresos reúne pagos, devoluciones y rendiciones. La transferencia real se hace en Mercado Pago o el banco; después registrás el egreso en Caja Web. En la app podés consultarlo, sin crear pagos desde el teléfono.", "cash_expense"),
                GuideStep("Movimientos", "Acá consultás ingresos y egresos juntos, con su referencia, fecha y estado.", "cash_movements"),
                GuideStep("Filtrá el ciclo o las fechas", "Desde arqueo muestra los movimientos de todo el ciclo actual, incluso si comenzó hace más de 7 días. También podés consultar Hoy, Ayer o 7 días; Validaciones reúne los pendientes aunque sean anteriores.", "cash_period", "cash_tabs"),
                GuideStep("Validaciones", "Revisá los ingresos informados que todavía requieren corroboración. Un comprobante sirve para consultar el aviso, pero la recepción se confirma en Mercado Pago, el banco o en efectivo.", "cash_validations"),
                GuideStep("Abrí el aviso", "El movimiento de ejemplo indica de qué punto vino, el importe, el medio y la referencia. Abrilo para revisar el comprobante y los datos.", "cash_example_entry", "cash_validations"),
                GuideStep("Confirmá o rechazá", "Corroborá que llegó el dinero antes de confirmar. Si no llegó, registrá el rechazo y su motivo. En una rendición, debe validar otra persona distinta de quien la informó.", "cash_example_action", "cash_validations")))
        }
        MobileDestination.RIDER -> when (riderSection) {
            RiderSection.CURRENT -> MobileGuide("rider-actuales", "Guía · Repartos actuales", listOf(
                GuideStep("Tu jornada", "La tarjeta superior resume pedidos pendientes, entregas a domicilio y entregados hoy. Actualizá para ver nuevos cambios.", "rider_summary"),
                GuideStep("Encontrá una parada", "Buscá por cliente, destino o número PED para ubicar un pedido del recorrido.", "rider_search"),
                GuideStep("Abrí la próxima parada", "Las tarjetas muestran el destino y los pedidos. Abrí la parada que te toca para ver qué acción corresponde.", "rider_example_stop", "rider_list_title"),
                GuideStep("Registrá lo que ocurrió", "En una entrega a domicilio, pedí el código de ocho caracteres. Confirmá la entrega sólo al dejar el pedido; si no hay receptor, registrá Cliente ausente.", "rider_example_action", "rider_list_title")))
            RiderSection.POINTS -> MobileGuide("rider-puntos", "Guía · Puntos y sucursales", listOf(
                GuideStep("Paradas de puntos", "Acá ves las paradas en puntos de entrega y sucursales. Cada tarjeta indica el destino y los pedidos asociados.", "rider_list_title"),
                GuideStep("Encontrá un destino", "Buscá el punto, sucursal, cliente o pedido antes de salir hacia la parada.", "rider_search"),
                GuideStep("Presentá los pedidos", "Al llegar al punto, abrí la parada y marcá los pedidos que efectivamente dejaste con el responsable.", "rider_example_stop", "rider_list_title"),
                GuideStep("Esperá la recepción", "Tocá Confirmar que los dejé para registrar la presentación. El punto confirma después la recepción física; una sucursal confirma su propia llegada.", "rider_example_action", "rider_list_title")))
            RiderSection.HOME -> MobileGuide("rider-domicilio", "Guía · A domicilio", listOf(
                GuideStep("Entregas a domicilio", "Esta vista reúne los pedidos que tenés que llevar a la dirección del cliente.", "rider_list_title"),
                GuideStep("Buscá la dirección", "Usá la búsqueda y revisá la dirección antes de iniciar la parada.", "rider_search"),
                GuideStep("Pedí el código", "Al llegar, abrí la parada y solicitá al receptor el código de entrega de ocho caracteres.", "rider_example_code", "rider_example_stop"),
                GuideStep("Confirmá o registrá ausencia", "Confirmá la entrega sólo si dejaste el pedido. Si no encontraste a nadie, marcá Cliente ausente; el pedido podrá reintentarse según su estado.", "rider_example_action", "rider_example_stop")))
            RiderSection.DELIVERED -> MobileGuide("rider-entregados", "Guía · Entregados", listOf(
                GuideStep("Entregas de hoy", "Acá se muestran las paradas cuya entrega o recepción quedó confirmada hoy.", "rider_list_title"),
                GuideStep("Encontrá una entrega", "Buscá por pedido, cliente o destino para consultar una parada completada.", "rider_search"),
                GuideStep("Leé la tarjeta", "La parada de ejemplo muestra el destino, el pedido y el estado final.", "rider_example_stop", "rider_list_title"),
                GuideStep("Consultá el detalle", "Abrí Ver detalle para revisar qué pedidos quedaron confirmados. Esta vista es de consulta; el historial completo está en la Web.", "rider_example_action", "rider_list_title")))
        }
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
        state.profile?.rol == "ADMIN_ADMIN", state.pointSection, state.branchSection, state.riderSection)
    val prefs = remember { context.getSharedPreferences("mobile-help", android.content.Context.MODE_PRIVATE) }
    val account = state.profile?.correo.orEmpty()
    val accountKey = remember(account) { java.security.MessageDigest.getInstance("SHA-256").digest(account.toByteArray()).joinToString("") { "%02x".format(it) } }
    val key = "$accountKey:${guide?.key}:v1"
    val firstPointGuideKey = "$accountKey:punto:v1"
    val firstBranchGuideKey = "$accountKey:sucursal-onboarding:v1"
    val firstRiderGuideKey = "$accountKey:rider:v1"
    var show by remember(key) { mutableStateOf(false) }
    var step by remember(key) { mutableIntStateOf(prefs.getInt("$key:step", 0)) }
    // Ofrecer una sola vez; se puede reabrir siempre desde Ayuda.
    LaunchedEffect(key, state.loading, state.branchContext) {
        val ready = state.destination != MobileDestination.BRANCH || state.branchContext != null
        val offered = when (state.destination) {
            MobileDestination.POINT -> prefs.getBoolean(firstPointGuideKey, false)
            MobileDestination.RIDER -> prefs.getBoolean(firstRiderGuideKey, false)
            MobileDestination.BRANCH -> prefs.getBoolean(firstBranchGuideKey, false) ||
                prefs.getBoolean("$accountKey:sucursal-caja:v1", false) || prefs.getBoolean("$accountKey:sucursal-entregas:v1", false)
            else -> prefs.getBoolean(key, false)
        }
        if (guide != null && ready && !state.loading && !offered) show = true
    }
    fun close() {
        val editor = prefs.edit().putBoolean(key, true).putInt("$key:step", step)
        if (state.destination == MobileDestination.POINT) editor.putBoolean(firstPointGuideKey, true)
        if (state.destination == MobileDestination.BRANCH) editor.putBoolean(firstBranchGuideKey, true)
        if (state.destination == MobileDestination.RIDER) editor.putBoolean(firstRiderGuideKey, true)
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
