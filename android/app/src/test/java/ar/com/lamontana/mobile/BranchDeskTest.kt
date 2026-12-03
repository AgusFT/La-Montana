package ar.com.lamontana.mobile

import ar.com.lamontana.mobile.data.BranchDeskApi
import ar.com.lamontana.mobile.model.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BranchDeskTest {
    @Test fun registeredCycleBalanceIncludesOnlyConfirmedCycleTransfers() {
        val cycle = BranchCash("2026-11-07", "24862.00", "155758.00", "130896.00", "1000.00",
            emptyList(), 0, 0, transferOut = "623.00")
        assertEquals("25239.00", cycle.registeredCycleBalance())
    }

    private val branch = "00000000-0000-0000-0000-000000000001"
    private val orderId = "00000000-0000-0000-0000-000000000002"
    private val operation = "00000000-0000-0000-0000-000000000003"
    private val attempt = "00000000-0000-0000-0000-000000000004"
    private val path get() = "/api/operacion/sucursales/$branch/retiros"
    private fun row(guest: Boolean = false) = BranchOrder(orderId, 156, "Raúl", guest, "LISTO_PARA_ENTREGA", "1529.00", "TRANSFERENCIA")
    private fun delivery(logistics: String = "LISTO_RETIRO", balance: String = "1529.00", cash: Boolean = false, arrival: Boolean = false) =
        BranchDelivery(4, "LISTO_PARA_ENTREGA", logistics, balance, true, arrival,
            if (balance == "0.00") emptyList() else listOf("Falta acreditar y aplicar el saldo."), cash, balance, true, null, null)
    private fun detail(guest: Boolean = false, logistics: String = "LISTO_RETIRO", balance: String = "1529.00", cash: Boolean = false) =
        BranchOrderDetail(row(guest), delivery(logistics, balance, cash), BranchPaymentOptions(balance, "Sucursal La Plata",
            listOf("EFECTIVO", "TRANSFERENCIA"), false, emptyList(), emptyList()))
    private fun api() = BranchDeskApi(read = { error("No se esperaba consultar $it") }, post = { _, _ -> error("No se esperaba escribir") })

    @Test fun dispatchReadsOnlyEligibleOrdersAndRecordsThePhysicalHandoffOnce() {
        val riderId = "00000000-0000-0000-0000-000000000005"
        val writes = mutableListOf<String>()
        val api = BranchDeskApi(read = { url ->
            when {
                url.contains("despacho=SALIR_REPARTO") -> {
                    assertTrue(url.contains("/sucursales/$branch/pedidos?"))
                    assertTrue(url.contains("estado=LISTO_PARA_ENTREGA"))
                    """{"elementos":[{"codigoPublico":"$orderId","numero":148,"version":7,"destino":"Punto Palermo","accionEntrega":"SALIR_REPARTO"}],"total":1,"pagina":0,"puedeGestionarEntregas":true}"""
                }
                url == "/api/operacion/repartidores" -> """[{"codigoPublico":"$riderId","nombre":"Rider Ana","correo":"ana@prueba.local"}]"""
                else -> error("Ruta incorrecta: $url")
            }
        }, post = { url, body ->
            assertEquals("/api/operacion/entregas/lotes", url)
            writes += body
            """{"operacion":"$operation","accion":"SALIR_REPARTO","cantidad":1,"repartidor":{"nombre":"Rider Ana"}}"""
        })
        val order = api.dispatchOrders(branch, DispatchPhase.HANDOFF, 0).orders.single()
        assertEquals("Punto Palermo", order.destination)
        assertEquals(7, order.version)
        assertEquals(riderId, api.dispatchRiders().single().id)
        assertThrows(IllegalArgumentException::class.java) { api.dispatchCommand(DispatchPhase.HANDOFF, listOf(order), null, operation) }
        assertThrows(IllegalArgumentException::class.java) { api.dispatchCommand(DispatchPhase.HANDOFF, listOf(order, order), riderId, operation) }
        val command = api.dispatchCommand(DispatchPhase.HANDOFF, listOf(order), riderId, operation)
        assertEquals("Rider Ana", api.executeDispatch(command).rider)
        api.executeDispatch(command)
        assertEquals(writes[0], writes[1])
        assertEquals(operation, JSONObject(writes[0]).getString("operacion"))
        assertEquals(riderId, JSONObject(writes[0]).getString("repartidor"))
        assertEquals(7L, JSONObject(writes[0]).getJSONArray("pedidos").getJSONObject(0).getLong("version"))
    }

    @Test fun preparationDoesNotAssignARider() {
        val order = DispatchOrder(orderId, 148, 7, "Punto Palermo")
        val command = api().dispatchCommand(DispatchPhase.PREPARE, listOf(order), null, operation)
        val body = JSONObject(command.body)
        assertEquals("PREPARAR_ENVIO", body.getString("accion"))
        assertTrue(body.isNull("repartidor"))
        assertThrows(IllegalArgumentException::class.java) {
            api().dispatchCommand(DispatchPhase.PREPARE, listOf(order), branch, operation)
        }
    }

    @Test fun deliveredSearchPreservesPeriodAndPage() {
        val paths=mutableListOf<String>()
        val api=BranchDeskApi(read={ paths+=it; """{"pedidos":[],"total":0,"pagina":2}""" },post={_,_->error("read only")})
        listOf("HOY","SEMANA","MES").forEach { period ->
            api.orders(branch,BranchSection.DELIVERED,"PED-148",2,period)
            assertTrue(paths.last().endsWith("pagina=2&periodo=$period"))
            assertTrue(paths.last().contains("texto=PED-148"))
        }
        assertThrows(IllegalArgumentException::class.java){api.orders(branch,BranchSection.DELIVERED,"",0,"TODO")}
    }
    private fun cashEntry()=CashEntry(attempt,"RENDICION","RENDICION_PUNTO","TRANSFERENCIA","1000.00","PENDIENTE",
        "2026-12-02T18:56:00Z","Punto Palermo","1235452","Responsable Palermo",null,null,true,true,"")

    @Test fun cashValidationRequiresCheckingAndUsesTheSameCommandOnRecovery() {
        val bodies=mutableListOf<String>()
        val api=BranchDeskApi(read={error("mutation")},post={path,body->
            assertEquals("/api/operacion/sucursales/$branch/caja/validaciones/RENDICION/$attempt",path);bodies+=body;""
        })
        assertThrows(IllegalArgumentException::class.java){api.validation(branch,cashEntry(),operation,true,false,"")}
        assertThrows(IllegalArgumentException::class.java){api.validation(branch,cashEntry().copy(canValidate=false),operation,true,true,"")}
        assertThrows(IllegalArgumentException::class.java){api.validation(branch,cashEntry(),operation,false,true,"")}
        val command=api.validation(branch,cashEntry(),operation,true,true,"")
        api.executeValidation(command);api.executeValidation(command)
        assertEquals(bodies[0],bodies[1]);assertEquals(operation,JSONObject(bodies[0]).getString("operacion"))
        assertEquals("CONFIRMAR",JSONObject(bodies[0]).getString("accion"));assertFalse(command.toString().contains("1000"))
    }
    @Test fun ledgerKeepsOriginReferenceStatusAndVerifierSeparate() {
        val api=BranchDeskApi(read={path->
            assertTrue(path.contains("vista=VALIDACIONES"));assertTrue(path.contains("desde=2026-11-26&hasta=2026-12-02"))
            """{"movimientos":[{"codigo":"$attempt","clase":"RENDICION","tipo":"RENDICION_PUNTO","medio":"TRANSFERENCIA","importe":"1000.00","estado":"PENDIENTE","fecha":"2026-12-02T18:56:00Z","origen":"Punto Palermo","referencia":"1235452","responsable":"Responsable Palermo","verificador":null,"pedido":null,"adjunto":true,"puedeValidar":true,"detalle":""}],"total":1,"pagina":0,"pendientes":1}"""
        },post={_,_->error("read only")})
        val entry=api.ledger(branch,CashTab.VALIDATIONS,"SEMANA",0,"2026-12-02").entries.single()
        assertEquals("Punto Palermo",entry.source);assertEquals("1235452",entry.reference);assertNull(entry.verifier)
        assertEquals("PENDIENTE",entry.status);assertEquals("Rendición de Punto Palermo",cashTitle(entry))
    }

    @Test fun localGuestDoesNotNeedAnInventedCodeButTransferredGuestDoes() {
        assertFalse(detail(guest = true).needsCode)
        assertTrue(detail(guest = true).validCode(""))
        assertTrue(detail(guest = true, logistics = "DISPONIBLE_PUNTO").needsCode)
        assertFalse(detail(guest = true, logistics = "DISPONIBLE_PUNTO").validCode(""))
        assertTrue(detail().needsCode)
    }

    @Test fun customerCodeUsesTheSameAlphabetAndLengthAsTheServer() {
        assertTrue(detail().validCode("ABCD2345"))
        listOf("", "ABCD234", "ABCD23456", "ABCD2340", "abcdefgh", "ABCD23I5").forEach { assertFalse(detail().validCode(it)) }
    }

    @Test fun branchChecksCustomerCodeAtItsOwnPickupLocationBeforeCollecting() {
        val api = BranchDeskApi(read = { error("No se esperaba consulta") }, post = { route, body ->
            assertEquals("$path/$orderId/validar-codigo", route)
            val request = JSONObject(body)
            assertEquals(operation, request.getString("operacion"))
            assertEquals(4L, request.getLong("version"))
            assertEquals("ABCD2345", request.getString("codigo"))
            """{"aceptado":true,"mensaje":"Código comprobado"}"""
        })
        assertTrue(api.validateCode(branch, detail(), "ABCD2345", operation).accepted)
        assertThrows(IllegalArgumentException::class.java) { api.validateCode(branch, detail(), "123", operation) }
        assertThrows(IllegalArgumentException::class.java) { api.validateCode(branch, detail(guest = true), "ABCD2345", operation) }
    }

    @Test fun paidOrderOffersDeliveryWithoutAnotherReceipt() {
        val detail = detail(balance = "0.00")
        assertTrue(detail.paid); assertTrue(detail.canDeliver)
        assertFalse(detail.canCollect("EFECTIVO")); assertFalse(detail.canCollect("TRANSFERENCIA"))
        assertThrows(IllegalArgumentException::class.java) { api().command(branch, detail, BranchAction.RECEIPT, operation, method = "EFECTIVO") }
    }

    @Test fun incomingOrderCannotBeDeliveredOrChargedBeforeReception() {
        val detail = detail(logistics = "EN_VIAJE")
        assertFalse(detail.ready); assertFalse(detail.canDeliver); assertFalse(detail.canCollect("TRANSFERENCIA"))
    }

    @Test fun receivedMoneyAndChangedBalancePreventChargingAgain() {
        val detail = detail()
        assertFalse(detail.copy(payment = detail.payment!!.copy(unappliedMoney = true)).canCollect("TRANSFERENCIA"))
        assertFalse(detail.copy(payment = detail.payment.copy(balance = "100.00")).canCollect("TRANSFERENCIA"))
        assertFalse(detail.copy(payment = null).canCollect("EFECTIVO"))
    }

    @Test fun branchContextControlsDeliveryAndCashScope() {
        val employee = Profile("A", "B", "u", "EMPLEADO", false, false, false)
        val context = BranchContext(listOf(Branch(branch, "La Plata", "Calle 7")), setOf("GESTIONAR_ENTREGAS"), branch)
        assertTrue(context.canDeliver); assertTrue(context.canSeeCash(branch, employee))
        assertFalse(context.canSeeCash(orderId, employee))
        assertFalse(context.copy(cashBranch = null).canSeeCash(branch, employee))
        assertTrue(context.copy(cashBranch = null).canSeeCash(branch, employee.copy(rol = "ADMIN_ADMIN")))
        assertFalse(context.copy(permissions = emptySet()).canDeliver)
    }

    @Test fun pickupSearchIsEncodedAndKeepsBranchTabAndPage() {
        var seen = ""
        val api = BranchDeskApi(read = { seen = it; """{"pedidos":[{"pedido":"$orderId","numero":156,"cliente":"Raúl","invitado":true,"estado":"LISTO_PARA_ENTREGA","saldo":"1529.00","medio":"TRANSFERENCIA"}],"total":27,"pagina":1}""" }, post = { _, _ -> error("read only") })
        val page = api.orders(branch, BranchSection.READY, "Raúl & PED-156", 1)
        assertEquals("$path?bandeja=PARA_RETIRAR&texto=Ra%C3%BAl+%26+PED-156&pagina=1", seen)
        assertEquals(27, page.total); assertTrue(page.orders.single().guest); assertEquals(156L, page.orders.single().number)
    }

    @Test fun branchContextComesFromTheAuthenticatedServerResponse() {
        val api = BranchDeskApi(read = { assertEquals("/api/operacion/contexto", it)
            """{"sucursales":[{"codigoPublico":"$branch","nombre":"La Plata","calle":"Calle 7","numero":"1280","localidad":"La Plata"}],"permisos":["GESTIONAR_ENTREGAS"],"cajaSucursal":null}"""
        }, post = { _, _ -> error("read only") })
        assertEquals(listOf(branch), api.context().branches.map { it.id }); assertNull(api.context().cashBranch)
    }

    @Test fun localGuestDeliveryPreservesVersionAndExplicitNullCode() {
        val command = api().command(branch, detail(guest = true, balance = "0.00"), BranchAction.DELIVER, operation)
        assertEquals("$path/$orderId/entregar", command.path)
        val json = JSONObject(command.body)
        assertEquals(operation, json.getString("operacion")); assertEquals(4, json.getLong("version"))
        assertTrue(json.getBoolean("confirmado")); assertTrue(json.has("codigo")); assertTrue(json.isNull("codigo"))
    }

    @Test fun cashAndDeliveryAreOnlyCombinedWhenEnabledByTheServer() {
        assertThrows(IllegalArgumentException::class.java) { api().command(branch, detail(), BranchAction.CASH_DELIVERY, operation, "ABCD2345", "EFECTIVO") }
        val command = api().command(branch, detail(cash = true), BranchAction.CASH_DELIVERY, operation, "ABCD2345", "EFECTIVO")
        assertEquals("$path/$orderId/cobrar-efectivo", command.path)
        val json = JSONObject(command.body)
        assertEquals("1529.00", json.getString("importe")); assertTrue(json.getBoolean("cerrar")); assertEquals("ABCD2345", json.getString("codigo"))
    }

    @Test fun actualPaymentMethodCanDifferFromTheOriginalChoice() {
        val command = api().command(branch, detail(), BranchAction.RECEIPT, operation, method = "EFECTIVO")
        val json = JSONObject(command.body)
        assertEquals("$path/$orderId/pagos/recibir", command.path)
        assertEquals("EFECTIVO", json.getString("medio")); assertEquals("1529.00", json.getString("importe"))
        assertTrue(json.getBoolean("verificado")); assertTrue(json.getBoolean("aplicarAlPedido"))
        assertFalse(command.toString().contains("1529.00"))
    }

    @Test fun transferRequiresReferenceAndCreditsTheMatchingPendingReport() {
        assertThrows(IllegalArgumentException::class.java) { api().command(branch, detail(), BranchAction.RECEIPT, operation, method = "TRANSFERENCIA") }
        val detail = detail().let { it.copy(payment = it.payment!!.copy(transfers = listOf(BranchTransfer(attempt, "1529.00", "BANCO-1")))) }
        val command = api().command(branch, detail, BranchAction.RECEIPT, operation, method = "TRANSFERENCIA", reference = "BANCO-1")
        assertEquals(attempt, JSONObject(command.body).getString("intento"))
    }

    @Test fun ambiguousTransferReportsRequireReviewInsteadOfGuessing() {
        val detail = detail().let { it.copy(payment = it.payment!!.copy(transfers = listOf(BranchTransfer(attempt, "1529.00", "BANCO-1"), BranchTransfer(orderId, "1529.00", "BANCO-1")))) }
        assertThrows(IllegalArgumentException::class.java) { api().command(branch, detail, BranchAction.RECEIPT, operation, method = "TRANSFERENCIA", reference = "BANCO-1") }
    }

    @Test fun arrivalUsesTheReceivingBranchAndCurrentVersion() {
        val detail = detail(logistics = "EN_VIAJE").let { it.copy(delivery = it.delivery.copy(canReceive = true)) }
        val command = api().command(branch, detail, BranchAction.RECEIVE, operation)
        assertEquals("$path/$orderId/llegada", command.path); assertFalse(JSONObject(command.body).has("codigo"))
        assertThrows(IllegalArgumentException::class.java) { api().command(branch, detail.copy(delivery = detail.delivery.copy(canReceive = false)), BranchAction.RECEIVE, operation) }
    }

    @Test fun unsuccessfulCodeValidationNeverLooksLikeACompletedDelivery() {
        val api = BranchDeskApi(read = { error("mutation") }, post = { _, _ -> """{"aceptado":false,"mensaje":"Código incorrecto"}""" })
        val result = api.execute(api.command(branch, detail(balance = "0.00"), BranchAction.DELIVER, operation, "ABCD2345"))
        assertFalse(result.accepted); assertEquals("Código incorrecto", result.message)
    }

    @Test fun recoveringAReceiptReusesExactlyTheSameOperationAndPayload() {
        val bodies = mutableListOf<String>()
        val api = BranchDeskApi(read = { error("mutation") }, post = { path, body ->
            assertEquals("${this.path}/$orderId/pagos/recibir", path); bodies += body; """{"pendiente":"0.00"}"""
        })
        val command = api.command(branch, detail(), BranchAction.RECEIPT, operation, method = "EFECTIVO")
        assertTrue(api.execute(command).accepted); assertTrue(api.execute(command).accepted)
        assertEquals(bodies[0], bodies[1]); assertEquals(operation, JSONObject(bodies[1]).getString("operacion"))
    }

    @Test fun deliveryOnlyAccountDoesNotRequestFinancialEndpoints() {
        val paths = mutableListOf<String>()
        val api = BranchDeskApi(read = { paths += it
            """{"version":4,"estadoPedido":"LISTO_PARA_ENTREGA","estadoLogistico":"LISTO_RETIRO","saldo":"0.00","puedeGestionar":true,"acciones":[],"bloqueosEntrega":[],"cliente":"Raúl","entrega":null,"cobroEfectivo":null}"""
        }, post = { _, _ -> error("read only") })
        val detail = api.detail(branch, row(), financial = false)
        assertTrue(detail.canDeliver); assertNull(detail.payment); assertEquals(listOf("$path/$orderId"), paths)
    }

    @Test fun invalidIdentifiersCannotEscapeTheScopedEndpoint() {
        assertThrows(IllegalArgumentException::class.java) { api().orders("../admin", BranchSection.READY, "", 0) }
    }

    @Test fun paidPickupDoesNotDependOnAnAdditionalPaymentRequest() {
        val paths = mutableListOf<String>()
        val api = BranchDeskApi(read = { path ->
            paths += path
            check(!path.endsWith("/pagos")) { "Un pedido sin deuda no necesita consultar pagos para poder entregarlo." }
            """{"version":4,"estadoPedido":"LISTO_PARA_ENTREGA","estadoLogistico":"LISTO_RETIRO","saldo":"0.00","puedeGestionar":true,"acciones":[],"bloqueosEntrega":[],"cliente":"Lucía Fernández","entrega":null,"cobroEfectivo":null}"""
        }, post = { _, _ -> error("read only") })
        val detail = api.detail(branch, row(), financial = true)
        assertTrue(detail.canDeliver); assertNull(detail.payment)
        assertEquals("Lucía Fernández", detail.order.customer)
        assertEquals(listOf("$path/$orderId"), paths)
    }

    @Test fun paymentDetailUsesActualOriginAndFiltersMethodsByPermissions() {
        val paths = mutableListOf<String>()
        val api = BranchDeskApi(read = { path -> paths += path
            if (!path.endsWith("/pagos")) """{"version":4,"estadoPedido":"LISTO_PARA_ENTREGA","estadoLogistico":"DISPONIBLE_PUNTO","saldo":"1529.00","puedeGestionar":true,"acciones":[],"bloqueosEntrega":["Falta acreditar el saldo."],"cliente":"Raúl","entrega":null,"cobroEfectivo":null}"""
            else """{"pendiente":"1529.00","sucursal":"Casa Matriz Floresta","permisos":["ACREDITAR_PAGO"],"mediosRecepcion":["EFECTIVO","TRANSFERENCIA"],"pagos":[],"intentos":[{"codigoPublico":"$attempt","importe":"1529.00","referencia":"BANCO-1","estado":"PENDIENTE"}]}"""
        }, post = { _, _ -> error("read only") })
        val detail = api.detail(branch, row(guest = true), financial = true)
        assertTrue(detail.needsCode)
        assertEquals("Casa Matriz Floresta", detail.payment!!.originBranch)
        assertEquals(listOf("TRANSFERENCIA"), detail.payment.methods)
        assertTrue(detail.canCollect("TRANSFERENCIA")); assertFalse(detail.canCollect("EFECTIVO"))
        assertEquals(attempt, detail.payment.transfers.single().id)
        assertEquals(listOf("$path/$orderId", "$path/$orderId/pagos"), paths)
    }

    @Test fun dailyCashKeepsTheServerBalanceAndMovementSigns() {
        val api = BranchDeskApi(read = { assertEquals("/api/operacion/sucursales/$branch/caja?pagina=1&desde=2026-11-07&hasta=2026-11-07", it)
            """{"hoy":"2026-11-07","ultimoCierre":null,"resumen":{"efectivoInicial":"0.00","efectivoActual":"1400.00","efectivoFinal":"1400.00","efectivoApartado":"0.00","efectivoIngresos":"2000.00","efectivoEgresos":"600.00","transferenciasIngresos":"500.00"},"movimientos":[{"tipo":"PAGO_PROVEEDOR","medio":"EFECTIVO","importe":"-600.00","fecha":"2026-11-07T15:00:00Z","actor":"Responsable","concepto":"Resmas"}],"total":26,"pagina":1}"""
        }, post = { _, _ -> error("read only") })
        val cash = api.cash(branch, 1, "HOY", "2026-11-07")
        assertEquals("1400.00", cash.current); assertEquals("0.00", cash.opening)
        assertEquals("-600.00", cash.movements.single().amount)
        assertEquals("Resmas", cash.movements.single().concept); assertEquals(1, cash.page)
    }
    @Test fun cashPeriodsUseTheBranchCalendarAndKeepClosingBalanceSeparate() {
        val urls=mutableListOf<String>()
        val api=BranchDeskApi(read={ path->
            urls.add(path)
            """{"hoy":"2026-11-07","ultimoCierre":"2026-11-07T15:00:00Z","resumen":{"efectivoInicial":"1050.00","efectivoActual":"1400.00","efectivoFinal":"1250.00","efectivoApartado":"0.00","efectivoIngresos":"200.00","efectivoEgresos":"0.00","transferenciasIngresos":"20.00"},"movimientos":[],"total":0,"pagina":0,"pendientes":0}"""
        },post={_,_->error("read only")})
        val yesterday = api.cash(branch,0,"AYER","2026-11-07")
        assertEquals("1050.00",yesterday.opening)
        assertEquals("1250.00",yesterday.closing)
        assertEquals("1400.00",yesterday.current)
        api.cash(branch,0,"SEMANA","2026-11-07")
        val cycle = api.cash(branch,0,"CICLO","2026-11-07")
        assertEquals("2026-11-07T15:00:00Z",cycle.lastClosure)
        assertTrue(urls[0].endsWith("desde=2026-11-06&hasta=2026-11-06"))
        assertTrue(urls[1].endsWith("desde=2026-11-01&hasta=2026-11-07"))
        assertTrue(urls[2].endsWith("ciclo=true"))
        api.ledger(branch,CashTab.MOVEMENTS,"CICLO",0,"2026-11-07")
        assertTrue(urls[3].contains("vista=MOVIMIENTOS&ciclo=true&pagina=0"))
    }

}
