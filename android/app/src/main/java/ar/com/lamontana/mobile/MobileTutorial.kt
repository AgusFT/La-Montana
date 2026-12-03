package ar.com.lamontana.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import ar.com.lamontana.mobile.ui.Blue
import ar.com.lamontana.mobile.ui.Ink
import kotlin.math.roundToInt

internal data class GuideStep(val title: String, val text: String, val target: String)
internal data class MobileGuide(val key: String, val title: String, val steps: List<GuideStep>)
internal fun mobileGuide(destination: MobileDestination, cashAccess: Boolean, admin: Boolean): MobileGuide? {
    val account = GuideStep("Tu espacio de trabajo", "Usá Actualizar para consultar novedades. El botón Ayuda vuelve a abrir esta guía cuando la necesites. Cerrá sesión al terminar si compartís el teléfono.", "header_actions")
    return when (destination) {
        MobileDestination.POINT -> MobileGuide("punto", "Guía del punto de entrega", listOf(account,
            GuideStep("Recibir los pedidos", "En Por llegar revisá los pedidos que trae el repartidor y confirmá únicamente los que recibiste. Después pasan a Para retirar.", "point_arriving"),
            GuideStep("Entregar al cliente", "Buscá el pedido y revisá el importe a cobrar. Primero ingresá y validá el código de entrega del cliente; después elegí el medio de pago disponible.", "point_search"),
            GuideStep("Efectivo o transferencia", "En Para retirar, abrí el pedido. En efectivo, confirmá cuando tengas el dinero. En transferencia, elegí la cuenta autorizada y adjuntá una foto o PDF del comprobante para informar y entregar.", "point_ready"),
            GuideStep("Consultar las finanzas", "En Finanzas, Cobros resume lo recibido. Movimientos separa ingresos y egresos con pedido, importe, medio y destino. Podés filtrar por períodos.", "finance_collections"),
            GuideStep("Rendir el dinero", "En Finanzas → Rendiciones elegí el importe, el destinatario autorizado y el método. Para el punto queda informado como rendido; la revisión de la cuenta la hace la imprenta.", "finance_remittances"),
            GuideStep("Encontrar entregas anteriores", "Entregados permite filtrar por período. El contador de entregados corresponde a hoy y se renueva al comenzar el día; Por llegar y Para retirar muestran los pedidos actuales.", "point_delivered")))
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
    DisposableEffect(targets, id) { onDispose { targets?.remove(id) } }
    if (targets == null) this else this.onGloballyPositioned { targets[id] = it.boundsInRoot() }
}

@Composable
internal fun MobileTutorialHost(state: AppUiState, onNavigate: (GuideStep) -> Unit, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val guide = mobileGuide(state.destination, state.branchContext?.canSeeCash(state.branchId.orEmpty(), state.profile) == true,
        state.profile?.rol == "ADMIN_ADMIN")
    val prefs = remember { context.getSharedPreferences("mobile-help", android.content.Context.MODE_PRIVATE) }
    val account = state.profile?.correo.orEmpty()
    val key = remember(account, guide?.key) { java.security.MessageDigest.getInstance("SHA-256").digest(account.toByteArray()).joinToString("") { "%02x".format(it) } + ":${guide?.key}:v1" }
    var show by remember(key) { mutableStateOf(false) }
    var step by remember(key) { mutableIntStateOf(prefs.getInt("$key:step", 0)) }
    // Ofrecer una sola vez; se puede reabrir siempre desde Ayuda.
    LaunchedEffect(key, state.loading, state.branchContext) {
        val ready = state.destination != MobileDestination.BRANCH || state.branchContext != null
        if (guide != null && ready && !state.loading && !prefs.getBoolean(key, false)) show = true
    }
    fun close() { prefs.edit().putBoolean(key, true).putInt("$key:step", step).apply(); show = false }
    val activeStep = guide?.let { it.steps.getOrNull(step.coerceIn(0, it.steps.lastIndex)) }
    LaunchedEffect(show, activeStep, state.loading, state.destination) {
        if (show && !state.loading && activeStep != null) onNavigate(activeStep)
    }
    val targets = remember { mutableStateMapOf<String, Rect>() }
    var origin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.boundsInRoot().topLeft }) {
        CompositionLocalProvider(LocalMobileHelp provides guide?.let { { show = true } },
            LocalGuideStep provides activeStep.takeIf { show }, LocalGuideTargets provides targets) { content() }
        if (show && guide != null) {
            val current = step.coerceIn(0, guide.steps.lastIndex)
            val page = guide.steps[current]
            BackHandler { close() }
            GuideSpotlight(guide, current, targets[page.target]?.translate(-origin.x, -origin.y),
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
