package ar.com.lamontana.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.com.lamontana.mobile.model.MobileDestination
import ar.com.lamontana.mobile.ui.Blue

internal data class GuideStep(val title: String, val text: String)
internal data class MobileGuide(val key: String, val title: String, val steps: List<GuideStep>)
internal fun mobileGuide(destination: MobileDestination, cashAccess: Boolean, admin: Boolean): MobileGuide? {
    val account = GuideStep("Tu espacio de trabajo", "Usá Actualizar para consultar novedades. El botón Ayuda vuelve a abrir esta guía cuando la necesites. Cerrá sesión al terminar si compartís el teléfono.")
    return when (destination) {
        MobileDestination.POINT -> MobileGuide("punto", "Guía del punto de entrega", listOf(account,
            GuideStep("Recibir los pedidos", "En Por llegar revisá los pedidos que trae el repartidor y confirmá únicamente los que recibiste. Después pasan a Para retirar."),
            GuideStep("Entregar al cliente", "Buscá el pedido y revisá el importe a cobrar. Primero ingresá y validá el código de entrega del cliente; después elegí el medio de pago disponible."),
            GuideStep("Efectivo o transferencia", "En efectivo, confirmá cuando tengas el dinero. En transferencia, elegí la cuenta autorizada y adjuntá el comprobante: podés sacar una foto o elegir una imagen o PDF. Con el código correcto y el comprobante cargado podés informar y entregar."),
            GuideStep("Consultar las finanzas", "Cobros resume lo recibido. Movimientos separa ingresos y egresos con pedido, importe, medio y destino. Hoy, Ayer y 7 días sirven para los ingresos; los egresos tienen períodos más amplios."),
            GuideStep("Rendir el dinero", "En Rendiciones elegí el importe, el destinatario autorizado y el método. Registrá los datos de la entrega. Para el punto queda informado como rendido; la revisión de la cuenta la hace la imprenta."),
            GuideStep("Encontrar entregas anteriores", "Entregados permite filtrar por período. El contador de entregados corresponde a hoy y se renueva al comenzar el día; Por llegar y Para retirar muestran los pedidos actuales.")))
        MobileDestination.BRANCH -> {
            val steps = mutableListOf(account,
                GuideStep("Pedidos del mostrador", "Para retirar reúne los pedidos listos. Buscá por cliente o número PED. En camino muestra los pedidos que todavía están llegando a esta sucursal."),
                GuideStep("Cobrar y entregar", "Abrí el pedido, revisá el saldo y seguí las indicaciones. Confirmá un cobro sólo después de recibir el efectivo o verificar la transferencia. Si corresponde, pedí el código de entrega."),
                GuideStep("Entregados por período", "Elegí Hoy, 7 días o Este mes. El filtro usa la fecha real de entrega y se combina con la búsqueda por cliente o pedido. Consultá la Web para el historial completo."))
            if (cashAccess) steps.addAll(listOf(
                GuideStep("Caja ordenada", "Ingresos y Egresos separan los movimientos. Movimientos muestra ambos. Cada registro indica origen, medio, referencia, estado y quién lo informó. Los totales incluyen sólo dinero confirmado."),
                GuideStep("Validar lo recibido", "En Validaciones aparecen los ingresos pendientes, aunque sean de días anteriores. Abrí el detalle y el comprobante, revisá Mercado Pago o el banco y confirmá que recibiste el dinero. Para efectivo, contá lo recibido. Si no llegó, registrá el rechazo con su motivo. La acción depende de tus permisos y una rendición debe validarla otra persona distinta de quien la informó."),
                GuideStep("Si se corta la conexión", "Si no se pudo confirmar la respuesta al guardar, usá Recuperar esta validación. Se recupera el mismo registro para evitar duplicados.")))
            if (admin) steps.add(GuideStep("Historial y gestión", "La Web conserva las consultas completas, los arqueos y la configuración. Mobile permite resolver las tareas habituales del mostrador sin perder su registro."))
            MobileGuide("sucursal-${if (cashAccess) "caja" else "entregas"}", "Guía de sucursal", steps)
        }
        MobileDestination.RIDER -> MobileGuide("rider", "Guía del repartidor", listOf(account,
            GuideStep("Revisar el recorrido", "Abrí el recorrido asignado y revisá los pedidos y sus destinos antes de salir. Los estados se comparten con las sucursales y los puntos."),
            GuideStep("Registrar cada parada", "Entrá al pedido de la parada y elegí la acción que corresponda. Confirmá sólo lo que efectivamente ocurrió; si no pudiste entregar, registrá el intento y su motivo."),
            GuideStep("Entregar en un punto", "Al llegar, presentá los pedidos al responsable del punto para que pueda confirmar la recepción. Actualizá el recorrido para consultar los estados.")))
        MobileDestination.PRINTERS, MobileDestination.PAUSES -> MobileGuide("administracion", "Guía de administración", listOf(account,
            GuideStep("Cambiar de herramienta", "El menú de administración permite entrar al mostrador, las impresoras y la disponibilidad. Las opciones dependen de tu cuenta."),
            GuideStep("Impresoras", "Consultá el estado de cada equipo antes de cambiarlo. Registrá el motivo y confirmá sólo la situación que verificaste."),
            GuideStep("Disponibilidad", "Revisá las sucursales y puntos antes de pausarlos o reanudarlos. Leé el impacto que indica la pantalla y confirmá el cambio."),
            GuideStep("Caja y validaciones", "Entrá a Mostrador y elegí la sucursal para consultar Caja. En Validaciones corroborá el dinero en la cuenta o el efectivo recibido antes de confirmar. La Web conserva el historial y la gestión completa.")))
        else -> null
    }
}

internal val LocalMobileHelp = staticCompositionLocalOf<(() -> Unit)?> { null }

@Composable
internal fun MobileTutorialHost(state: AppUiState, content: @Composable () -> Unit) {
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
    CompositionLocalProvider(LocalMobileHelp provides guide?.let { { show = true } }) { content() }
    if (show && guide != null) {
        val current = step.coerceIn(0, guide.steps.lastIndex)
        val page = guide.steps[current]
        AlertDialog(onDismissRequest = { close() }, title = { Column {
            Text(guide.title, fontSize = 21.sp)
            Text("Paso ${current + 1} de ${guide.steps.size}", color = Blue, fontSize = 12.sp)
        } }, text = { Column(Modifier.heightIn(max = 370.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            LinearProgressIndicator(progress = { (current + 1f) / guide.steps.size }, modifier = Modifier.fillMaxWidth())
            Text(page.title, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text(page.text)
            if (current > 0) TextButton(onClick = { step = current - 1; prefs.edit().putInt("$key:step", step).apply() }) { Text("Anterior") }
            if (current == guide.steps.lastIndex) TextButton(onClick = { step = 0 }) { Text("Volver al inicio") }
        } }, confirmButton = { Button(onClick = {
            if (current == guide.steps.lastIndex) close() else { step = current + 1; prefs.edit().putInt("$key:step", step).apply() }
        }) { Text(if (current == guide.steps.lastIndex) "Entendido" else "Siguiente") } },
            dismissButton = { TextButton(onClick = { close() }) { Text("Cerrar guía") } })
    }
}
