package ar.com.lamontana.mobile.data

import ar.com.lamontana.mobile.model.*
import org.json.JSONArray
import org.json.JSONObject

/** Usa los mismos retiros, pagos y caja que la web; siempre dentro de la sucursal autorizada. */
class BranchDeskApi(private val read: (String) -> String, private val post: (String, String) -> String) {
    fun context(): BranchContext {
        val json = JSONObject(read("/api/operacion/contexto"))
        return BranchContext(json.getJSONArray("sucursales").objects().map {
            Branch(it.getString("codigoPublico"), it.getString("nombre"),
                "${it.optString("calle")} ${it.optString("numero")}, ${it.optString("localidad")}")
        }, json.getJSONArray("permisos").strings().toSet(), json.textOrNull("cajaSucursal"))
    }

    fun orders(branch: String, section: BranchSection, text: String, page: Int, period: String = "HOY"): BranchPage {
        require(section != BranchSection.CASH && section != BranchSection.DISPATCH && page >= 0)
        require(period in setOf("HOY", "SEMANA", "MES"))
        val query = java.net.URLEncoder.encode(text.trim().take(160), java.nio.charset.StandardCharsets.UTF_8)
        val window = if (section == BranchSection.DELIVERED) "&periodo=$period" else ""
        val json = JSONObject(read("${base(branch)}?bandeja=${section.query}&texto=$query&pagina=$page$window"))
        return BranchPage(json.getJSONArray("pedidos").objects().map {
            BranchOrder(it.getString("pedido"), it.getLong("numero"), it.getString("cliente"),
                it.getBoolean("invitado"), it.getString("estado"), it.getString("saldo"), it.getString("medio"))
        }, json.getInt("total"), json.getInt("pagina"))
    }

    fun dispatchOrders(branch: String, phase: DispatchPhase, page: Int): DispatchPage {
        require(page >= 0)
        val json = JSONObject(read("/api/operacion/sucursales/${uuid(branch)}/pedidos?pagina=$page&estado=LISTO_PARA_ENTREGA&orden=MOVIMIENTO_ASC&despacho=${phase.action}"))
        require(json.getBoolean("puedeGestionarEntregas"))
        return DispatchPage(json.getJSONArray("elementos").objects().map { order ->
            require(order.getString("accionEntrega") == phase.action)
            DispatchOrder(uuid(order.getString("codigoPublico")), order.getLong("numero"), order.getLong("version"),
                order.optString("destino", "Destino acordado"))
        }, json.getInt("total"), json.getInt("pagina"))
    }

    fun dispatchRiders(): List<DispatchRider> = JSONArray(read("/api/operacion/repartidores")).objects().map {
        DispatchRider(uuid(it.getString("codigoPublico")), it.getString("nombre"))
    }

    fun dispatchCommand(phase: DispatchPhase, orders: List<DispatchOrder>, riderId: String?, operation: String): DispatchCommand {
        require(orders.size in 1..25 && orders.map { it.id }.distinct().size == orders.size)
        require(orders.all { it.version > 0 })
        val rider = if (phase == DispatchPhase.HANDOFF) uuid(requireNotNull(riderId)) else {
            require(riderId == null)
            null
        }
        val items = JSONArray().apply { orders.forEach { put(JSONObject().put("pedido", uuid(it.id)).put("version", it.version)) } }
        return DispatchCommand(JSONObject().put("operacion", uuid(operation)).put("accion", phase.action)
            .put("pedidos", items).put("repartidor", rider ?: JSONObject.NULL).toString(), phase, orders.size)
    }

    fun executeDispatch(command: DispatchCommand): DispatchResult {
        val json = JSONObject(post("/api/operacion/entregas/lotes", command.body))
        require(json.getInt("cantidad") == command.count && json.getString("accion") == command.phase.action)
        val rider = json.optJSONObject("repartidor")?.getString("nombre")
        require(command.phase != DispatchPhase.HANDOFF || !rider.isNullOrBlank())
        return DispatchResult(json.getInt("cantidad"), rider)
    }

    fun detail(branch: String, order: BranchOrder, financial: Boolean): BranchOrderDetail {
        val path = "${base(branch)}/${uuid(order.id)}"
        val json = JSONObject(read(path))
        val cash = json.optJSONObject("cobroEfectivo")
        val receipt = json.optJSONObject("entrega")
        val delivery = BranchDelivery(json.getLong("version"), json.getString("estadoPedido"),
            json.getString("estadoLogistico"), json.getString("saldo"), json.getBoolean("puedeGestionar"),
            json.getJSONArray("acciones").objects().any { it.getString("accion") == "LLEGAR_PUNTO" && it.getBoolean("habilitada") },
            json.getJSONArray("bloqueosEntrega").strings(), cash?.optBoolean("habilitado") == true,
            cash?.textOrNull("importe"), cash?.optBoolean("puedeCerrar") == true,
            receipt?.textOrNull("fecha"), receipt?.textOrNull("responsable"))
        // Una cuenta de entrega sin permisos financieros puede entregar pedidos ya abonados.
        val payment = if (!financial || delivery.balance.toBigDecimal().signum() == 0 || delivery.status != "LISTO_PARA_ENTREGA" ||
            delivery.logistics !in listOf("LISTO_RETIRO", "DISPONIBLE_PUNTO")) null else {
            val data = JSONObject(read("$path/pagos"))
            val permissions = data.getJSONArray("permisos").strings()
            val methods = data.getJSONArray("mediosRecepcion").strings().filter {
                if (it == "EFECTIVO") "REGISTRAR_COBRO" in permissions else it == "TRANSFERENCIA" && "ACREDITAR_PAGO" in permissions
            }
            val payments = data.getJSONArray("pagos").objects()
            BranchPaymentOptions(data.getString("pendiente"), data.getString("sucursal"), methods,
                payments.any { it.getString("disponible").toBigDecimal().signum() > 0 },
                data.getJSONArray("intentos").objects().filter { it.getString("estado") == "PENDIENTE" }.map {
                    BranchTransfer(it.getString("codigoPublico"), it.getString("importe"), it.getString("referencia"))
                }, payments.map { BranchReceipt(it.getString("medio"), it.getString("importe"),
                    it.getString("referencia"), it.getString("recibidoEn")) })
        }
        return BranchOrderDetail(order.copy(customer = json.getString("cliente"), status = delivery.status, balance = delivery.balance), delivery, payment)
    }

    fun validateCode(branch: String, detail: BranchOrderDetail, code: String, operation: String): BranchCommandResult {
        require(detail.ready && detail.needsCode && detail.validCode(code))
        val body = JSONObject().put("operacion", uuid(operation)).put("version", detail.delivery.version)
            .put("codigo", code).toString()
        val json = JSONObject(post("${base(branch)}/${uuid(detail.order.id)}/validar-codigo", body))
        return BranchCommandResult(json.getBoolean("aceptado"), json.getString("mensaje"))
    }

    fun command(branch: String, detail: BranchOrderDetail, action: BranchAction, operation: String,
                code: String = "", method: String = "", reference: String = ""): BranchCommand {
        val path = "${base(branch)}/${uuid(detail.order.id)}"
        val body = JSONObject().put("operacion", uuid(operation))
        val endpoint = when (action) {
            BranchAction.RECEIVE -> { require(detail.delivery.canReceive); "llegada" }
            BranchAction.DELIVER -> { require(detail.canDeliver && detail.validCode(code)); "entregar" }
            BranchAction.CASH_DELIVERY -> {
                require(detail.canCollectAndDeliver(method) && detail.validCode(code))
                body.put("importe", detail.delivery.cashAmount).put("cerrar", detail.delivery.cashCanClose)
                "cobrar-efectivo"
            }
            BranchAction.RECEIPT -> {
                require(detail.canCollect(method) && reference.length <= 160)
                require(method != "TRANSFERENCIA" || reference.isNotBlank())
                val matching = detail.payment!!.transfers.filter {
                    it.reference.trim().equals(reference.trim(), ignoreCase = true) &&
                        it.amount.toBigDecimal().compareTo(detail.delivery.balance.toBigDecimal()) == 0
                }
                require(matching.size <= 1) { "Hay varios avisos con esa referencia. Revisalos desde la web." }
                body.put("medio", method).put("importe", detail.delivery.balance).put("verificado", true)
                    .put("aplicarAlPedido", true).put("referencia", reference.trim().ifBlank { null })
                if (method == "TRANSFERENCIA" && matching.size == 1) body.put("intento", matching.single().id)
                "pagos/recibir"
            }
        }
        if (action != BranchAction.RECEIPT) body.put("version", detail.delivery.version).put("confirmado", true)
        if (action == BranchAction.DELIVER || action == BranchAction.CASH_DELIVERY) {
            body.put("codigo", if (detail.needsCode) code else JSONObject.NULL)
        }
        return BranchCommand("$path/$endpoint", body.toString(), action)
    }

    fun execute(command: BranchCommand): BranchCommandResult {
        val json = JSONObject(post(command.path, command.body))
        return when (command.action) {
            BranchAction.RECEIVE -> { require(json.getLong("version") > 0); BranchCommandResult(true, "Llegada confirmada. El pedido ya está para retirar.") }
            BranchAction.RECEIPT -> { json.getString("pendiente").toBigDecimal(); BranchCommandResult(true, "Cobro registrado. Saldo pendiente ${json.getString("pendiente")}.") }
            else -> BranchCommandResult(json.getBoolean("aceptado"), json.getString("mensaje"))
        }
    }

    fun cash(branch: String, page: Int, period: String = "HOY", today: String? = null): BranchCash {
        require(period in setOf("CICLO", "HOY", "AYER", "SEMANA"))
        val date = today?.let(java.time.LocalDate::parse)
            ?: java.time.LocalDate.now(java.time.ZoneId.of("America/Argentina/Buenos_Aires"))
        val range = when (period) {
            "AYER" -> date.minusDays(1) to date.minusDays(1)
            "SEMANA" -> date.minusDays(6) to date
            else -> date to date
        }
        val query = if (period == "CICLO") "ciclo=true" else "desde=${range.first}&hasta=${range.second}"
        val json = JSONObject(read("/api/operacion/sucursales/${uuid(branch)}/caja?pagina=$page&$query"))
        val summary = json.getJSONObject("resumen")
        return BranchCash(json.getString("hoy"), summary.getString("efectivoActual"),
            summary.getString("efectivoIngresos"), summary.getString("efectivoEgresos"), summary.getString("transferenciasIngresos"),
            json.getJSONArray("movimientos").objects().map {
                BranchCashMovement(it.getString("tipo"), it.getString("medio"), it.getString("importe"),
                    it.getString("fecha"), it.getString("actor"), it.optString("concepto"))
            }, json.getInt("total"), json.getInt("pagina"), summary.getString("efectivoFinal"),
            summary.optString("transferenciasEgresos", "0.00"), summary.getString("efectivoInicial"),
            summary.getString("efectivoApartado"), json.textOrNull("ultimoCierre"))
    }

    private fun base(branch: String) = "/api/operacion/sucursales/${uuid(branch)}/retiros"

    fun ledger(branch: String, tab: CashTab, period: String, page: Int, today: String): CashLedger {
        require(page >= 0 && period in setOf("CICLO", "HOY", "AYER", "SEMANA"))
        val date = java.time.LocalDate.parse(today)
        val from = when (period) { "AYER" -> date.minusDays(1); "SEMANA" -> date.minusDays(6); else -> date }
        val to = if (period == "AYER") from else date
        val query = if (period == "CICLO") "ciclo=true" else "desde=$from&hasta=$to"
        val json = JSONObject(read("/api/operacion/sucursales/${uuid(branch)}/caja/movimientos?vista=${tab.query}&$query&pagina=$page"))
        return CashLedger(json.getJSONArray("movimientos").objects().map {
            CashEntry(it.getString("codigo"), it.getString("clase"), it.getString("tipo"), it.getString("medio"),
                it.getString("importe"), it.getString("estado"), it.getString("fecha"), it.getString("origen"),
                it.optString("referencia"), it.getString("responsable"), it.textOrNull("verificador"),
                if (it.isNull("pedido")) null else it.getLong("pedido"), it.getBoolean("adjunto"),
                it.getBoolean("puedeValidar"), it.optString("detalle"))
        }, json.getInt("total"), json.getInt("pagina"), json.getInt("pendientes"))
    }

    fun validation(branch: String, entry: CashEntry, operation: String, confirm: Boolean, checked: Boolean, reason: String): CashCommand {
        require(entry.canValidate && entry.status == "PENDIENTE" && checked)
        require(entry.kind in setOf("RENDICION", "TRANSFERENCIA") && (confirm || reason.isNotBlank()) && reason.length <= 300)
        return CashCommand(cashEntryPath(branch, entry), JSONObject().put("operacion", uuid(operation))
            .put("corroborado", checked).put("accion", if (confirm) "CONFIRMAR" else "RECHAZAR")
            .put("motivo", reason.trim().ifBlank { null }).toString())
    }
    fun executeValidation(command: CashCommand) { post(command.path, command.body) }
    fun evidence(branch: String, entry: CashEntry): CashEvidence {
        require(entry.attachment)
        val json = JSONObject(read("${cashEntryPath(branch, entry)}/comprobante"))
        val type = json.getString("tipo")
        require(type in setOf("application/pdf", "image/jpeg", "image/png"))
        return CashEvidence(type, json.getString("archivo"))
    }
    private fun cashEntryPath(branch: String, entry: CashEntry): String {
        require(entry.kind in setOf("RENDICION", "TRANSFERENCIA", "REGISTRO"))
        return "/api/operacion/sucursales/${uuid(branch)}/caja/validaciones/${entry.kind}/${uuid(entry.id)}"
    }
    private fun uuid(value: String): String = java.util.UUID.fromString(value).toString()
    private fun JSONArray.objects() = List(length()) { getJSONObject(it) }
    private fun JSONArray.strings() = List(length()) { getString(it) }
    private fun JSONObject.textOrNull(key: String) = if (isNull(key)) null else getString(key)
}
