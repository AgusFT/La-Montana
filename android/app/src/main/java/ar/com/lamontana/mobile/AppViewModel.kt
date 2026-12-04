package ar.com.lamontana.mobile

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import ar.com.lamontana.mobile.data.*
import org.json.JSONObject
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ar.com.lamontana.mobile.data.LaMontanaApi
import ar.com.lamontana.mobile.data.ApiException
import ar.com.lamontana.mobile.model.*
import ar.com.lamontana.mobile.model.ActionResult
import ar.com.lamontana.mobile.model.MobileDestination
import ar.com.lamontana.mobile.model.OrderVersion
import ar.com.lamontana.mobile.model.PointContext
import ar.com.lamontana.mobile.model.PointOrder
import ar.com.lamontana.mobile.model.PointOrderDetail
import ar.com.lamontana.mobile.model.PointPayment
import ar.com.lamontana.mobile.model.PointPage
import ar.com.lamontana.mobile.model.PointSection
import ar.com.lamontana.mobile.model.Profile
import ar.com.lamontana.mobile.model.RiderOrder
import ar.com.lamontana.mobile.model.RiderRoute
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AppUiState(
    val destination: MobileDestination = MobileDestination.LINK,
    val loading: Boolean = false,
    val printerUrl: String? = null,
    val profile: Profile? = null,
    val point: PointContext? = null,
    val pointPage: PointPage = PointPage(emptyList(), 0, 0),
    val pointSection: PointSection = PointSection.READY,
    val pointQuery: String = "",
    val deliveredPeriod: String = "HOY",
    val finance: FinanceView? = null,
    val financeTab: FinanceTab = FinanceTab.COLLECTIONS,
    val financePeriod: String = "HOY",
    val movementDirection: MovementDirection = MovementDirection.INCOME,
    val outgoingPeriod: String = "MES",
    val financePage: Int = 0,
    val pointUncertain: Boolean = false,
    val pointDetail: PointOrderDetail? = null,
    val validatedPointCode: String? = null,
    val riderRoutes: List<RiderRoute> = emptyList(),
    val riderSection: RiderSection = RiderSection.CURRENT,
    val branchContext: BranchContext? = null,
    val branchId: String? = null,
    val branchSection: BranchSection = BranchSection.READY,
    val branchPage: BranchPage = BranchPage(emptyList(), 0, 0),
    val branchQuery: String = "",
    val branchDetail: BranchOrderDetail? = null,
    val branchDispatchPhase: DispatchPhase = DispatchPhase.PREPARE,
    val branchDispatchPage: DispatchPage? = null,
    val branchDispatchRiders: List<DispatchRider> = emptyList(),
    val branchDispatchDraft: List<DispatchOrder>? = null,
    val branchCash: BranchCash? = null,
    val branchCycleCash: BranchCash? = null,
    val branchCashPeriod: String = "CICLO",
    val branchDeliveredPeriod: String = "HOY",
    val cashTab: CashTab = CashTab.INCOME,
    val cashLedger: CashLedger? = null,
    val cashDetail: CashEntry? = null,
    val cashEvidence: CashEvidence? = null,
    val branchUncertain: Boolean = false,
    val adminPrinters: AdminPrinterPanel? = null,
    val adminBranches: List<AdminAvailability>? = null,
    val adminPoints: List<AdminAvailability>? = null,
    val adminUncertain: Boolean = false,
    val adminConflict: Boolean = false,
    val message: String? = null,
    val error: String? = null,
)

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val settings = application.getSharedPreferences("imprenta_vinculada", 0)
    private var api = LaMontanaApi(settings.getString("url", null) ?: "https://unlinked.invalid")
    private val mutableState = MutableStateFlow(AppUiState(
        destination = if (settings.getString("url", null) == null) MobileDestination.LINK else MobileDestination.LOGIN,
        printerUrl = settings.getString("url", null)))
    val state: StateFlow<AppUiState> = mutableState.asStateFlow()
    private var retry: Pair<Any, String>? = null
    private data class PendingBranch(val command: BranchCommand, val branch: String, val order: BranchOrder)
    private var pendingBranch: PendingBranch? = null
    private data class PendingDispatch(val command: DispatchCommand, val branch: String)
    private var pendingDispatch: PendingDispatch? = null
    private var pendingCash: CashCommand? = null
    private var pendingPoint: PointCommand? = null
    private var pendingAdmin: AdminCommand? = null

    fun selectAdminSection(section: AdminSection) {
        val s = state.value
        if (s.loading || s.branchUncertain || s.adminUncertain || s.profile?.canOpen(section) != true) return
        mutableState.value = s.copy(destination = section.destination, branchDetail = null, pointDetail = null,
            branchContext = if (section == AdminSection.BRANCHES) null else s.branchContext,
            message = null, error = null)
        when (section) {
            AdminSection.BRANCHES -> refreshBranch()
            AdminSection.RIDER -> refreshRider()
            else -> refreshAdmin()
        }
    }

    fun refreshAdmin() {
        val s = state.value
        if (s.profile?.isAdministrator != true || s.loading || s.adminUncertain) return
        if (s.destination == MobileDestination.PRINTERS) {
            mutableState.value = s.copy(adminPrinters = null)
            request({ api.admin.printers() }) { mutableState.value = state.value.copy(adminPrinters = it, adminConflict = false) }
        } else if (s.destination == MobileDestination.PAUSES) {
            mutableState.value = s.copy(adminBranches = null, adminPoints = null)
            request({ api.admin.branches() to api.admin.points() }) { (branches, points) ->
                mutableState.value = state.value.copy(adminBranches = branches, adminPoints = points, adminConflict = false)
            }
        }
    }

    fun changePrinter(id: String, enable: Boolean) {
        val s = state.value
        if (s.destination != MobileDestination.PRINTERS || s.adminPrinters?.canManage != true) return
        val printer = s.adminPrinters.printers.firstOrNull { it.id == id } ?: return
        startAdmin { api.admin.printerCommand(printer, enable, UUID.randomUUID().toString()) }
    }

    fun changeAvailability(resource: AdminResource, id: String, pause: Boolean) {
        val s = state.value
        if (s.destination != MobileDestination.PAUSES) return
        val items = when (resource) { AdminResource.BRANCH -> s.adminBranches; AdminResource.POINT -> s.adminPoints; else -> null }
        val item = items?.firstOrNull { it.id == id } ?: return
        startAdmin { api.admin.availabilityCommand(resource, item, pause, UUID.randomUUID().toString()) }
    }

    private fun startAdmin(command: () -> AdminCommand) {
        val s = state.value
        if (s.profile?.isAdministrator != true || s.loading || s.adminUncertain || s.adminConflict || s.branchUncertain) return
        try { pendingAdmin = command(); runAdminCommand() }
        catch (e: IllegalArgumentException) { mutableState.value = state.value.copy(error = "Actualizá el estado antes de elegir ese cambio.") }
    }

    fun retryAdminOperation() { if (!state.value.loading) runAdminCommand() }

    private fun runAdminCommand() {
        val command = pendingAdmin ?: return
        if (state.value.profile?.isAdministrator != true || state.value.loading) return
        mutableState.value = state.value.copy(loading = true, error = null, message = null)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { api.admin.execute(command) }
                pendingAdmin = null
                mutableState.value = state.value.copy(loading = false, adminUncertain = false,
                    message = "Cambio confirmado en ${command.name}.")
                refreshAdmin()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                val uncertain = e !is ApiException || e.status >= 500 || e.status == 408
                if (!uncertain) pendingAdmin = null
                mutableState.value = state.value.copy(loading = false, adminUncertain = uncertain, adminConflict = !uncertain,
                    error = if (uncertain) "No pudimos confirmar la respuesta. Recuperá el mismo cambio antes de continuar."
                    else e.message ?: "Actualizá el estado antes de volver a operar.")
            }
        }
    }

    fun login(user: String, password: String) {
        if (state.value.printerUrl == null || state.value.destination != MobileDestination.LOGIN) return
        if (user.isBlank() || password.isBlank()) {
            mutableState.value = mutableState.value.copy(error = "Ingresá tu usuario y contraseña.")
            return
        }
        request({ api.login(user, password) }, ::openProfile)
    }

    fun linkPrinter(input: String) {
        if (state.value.destination != MobileDestination.LINK || state.value.loading) return
        val url = try { printerAddress(input, BuildConfig.DEBUG) }
        catch (e: IllegalArgumentException) { mutableState.value = state.value.copy(error = e.message); return }
        request({ LaMontanaApi(url).apply { checkInstallation() } }) { connected ->
            if (!settings.edit().putString("url", url).commit()) {
                mutableState.value = state.value.copy(error = "No se pudo guardar la vinculación. Intentá nuevamente.")
                return@request
            }
            api = connected
            mutableState.value = AppUiState(destination = MobileDestination.LOGIN, printerUrl = url)
        }
    }

    fun changePrinter() {
        if (state.value.destination != MobileDestination.LOGIN || state.value.loading) return
        settings.edit().remove("url").apply()
        api = LaMontanaApi("https://unlinked.invalid")
        mutableState.value = AppUiState()
    }

    fun refreshPoint() {
        val s = state.value
        loadPointOrders(s.pointSection, s.pointQuery, s.pointPage.page)
    }

    fun selectDeliveredPeriod(period: String) {
        if (period !in setOf("HOY", "AYER", "SEMANA") || state.value.loading || state.value.pointUncertain) return
        mutableState.value = state.value.copy(deliveredPeriod = period, pointPage = PointPage(emptyList(), 0, 0))
        loadPointOrders(PointSection.DELIVERED, state.value.pointQuery, 0)
    }

    fun loadPointOrders(section: PointSection, text: String, page: Int) {
        val s = state.value
        if (s.loading) return
        if(s.pointUncertain)return
        if(section==PointSection.FINANCE){
            mutableState.value=s.copy(pointSection=section,pointDetail=null)
            loadFinance(s.financeTab,s.financePeriod,if(section==s.pointSection)s.financePage else 0)
            return
        }
        val changed = section != s.pointSection || text != s.pointQuery
        mutableState.value = s.copy(
            pointSection = section,
            pointQuery = text,
            pointPage = if (changed) PointPage(emptyList(), 0, 0) else s.pointPage,
        )
        request({
            val context = api.pointContext()
            val result = api.pointOrders(section, text, page, s.deliveredPeriod)
            context to if (result.orders.isEmpty() && result.page > 0) api.pointOrders(section, text, 0, s.deliveredPeriod) else result
        }) { (context, result) ->
            mutableState.value = state.value.copy(point = context, pointPage = result)
        }
    }

    fun openPointOrder(order: PointOrder) = request({ api.pointOrderDetail(order.pedido) }) {
        mutableState.value = state.value.copy(pointDetail = it, validatedPointCode = null, message = null)
    }

    fun closePointOrder() {
        if (!state.value.loading) mutableState.value = state.value.copy(pointDetail = null, validatedPointCode = null, error = null)
    }

    fun validatePointCode(code:String){
        val detail=state.value.pointDetail?:return
        if(state.value.pointUncertain||!validCode(code))return
        val key=listOf("POINT_CODE",detail.order.pedido,detail.order.version,code)
        val operation=operationFor(key)
        val body=JSONObject().put("operacion",operation).put("version",detail.order.version).put("codigo",code).toString()
        request({JSONObject(api.secureRequest("/api/punto/pedidos/${detail.order.pedido}/validar-codigo","POST",body))}){response->
            retry=null
            val accepted=response.optBoolean("aceptado")
            mutableState.value=state.value.copy(validatedPointCode=code.takeIf{accepted},
                error=if(accepted)null else response.optString("mensaje","Código incorrecto."))
        }
    }

    fun receivePointOrders(ids: Set<String>) {
        if (state.value.loading || state.value.pointSection != PointSection.ARRIVING) return
        val selected = state.value.pointPage.orders.filter { it.puedeRecibir && it.pedido in ids }
            .map { OrderVersion(it.pedido, it.version) }
        if (selected.isEmpty()) return
        val operation = operationFor(selected)
        request({ api.receiveAtPoint(operation, selected) }) {
            closePointOrder()
            actionFinished(ActionResult(true, "Recepción confirmada. Ya figuran en Para retirar."), ::refreshPoint)
        }
    }

    fun deliverPointOrder(code: String, payment: PointPayment?) {
        val detail = state.value.pointDetail ?: return
        if (state.value.loading || state.value.pointUncertain) return
        if(payment?.medio=="TRANSFERENCIA"||state.value.validatedPointCode!=code||!validCode(code))return
        val action=if(payment!=null)"cobro-entrega" else "entregar"
        val body=JSONObject().put("operacion",UUID.randomUUID().toString()).put("version",detail.order.version)
            .put("confirmado",true).put("codigo",code)
        payment?.let{body.put("importe",detail.order.saldo).put("medio",it.medio).put("referencia",it.referencia)
            .put("destino","PUNTO_ENTREGA")}
        sendPoint(PointCommand("/api/punto/pedidos/${detail.order.pedido}/$action",body.toString(),
            "Entrega confirmada."))
    }
    fun transferAndDeliverPointOrder(code:String,payment:PointPayment,pdf:String){
        val detail=state.value.pointDetail?:return
        if(state.value.loading||state.value.pointUncertain||state.value.validatedPointCode!=code||!validCode(code)
            ||payment.medio!="TRANSFERENCIA"||payment.destino.isBlank()||payment.referencia.isNullOrBlank()||pdf.isBlank())return
        val body=JSONObject().put("operacion",UUID.randomUUID().toString()).put("version",detail.order.version)
            .put("codigo",code).put("confirmado",true).put("importe",detail.order.saldo)
            .put("cuenta",payment.destino).put("referencia",payment.referencia.trim()).put("pdf",pdf)
        sendPoint(PointCommand("/api/punto/pedidos/${detail.order.pedido}/transferencia-entrega",body.toString(),
            "Pedido entregado. Comprobante y referencia enviados a la imprenta."))
    }
    fun releasePointOrderWithNotice(code:String,notice:String,pdf:String?){
        val detail=state.value.pointDetail?:return
        if(state.value.loading||state.value.pointUncertain||state.value.validatedPointCode!=code||!validCode(code)||detail.pendingNotice!=notice||(!detail.proofReady&&pdf==null))return
        val body=JSONObject().put("operacion",UUID.randomUUID().toString()).put("version",detail.order.version)
            .put("aviso",notice).put("codigo",code).put("confirmado",true)
        if(pdf!=null)body.put("pdf",pdf)
        sendPoint(PointCommand("/api/punto/pedidos/${detail.order.pedido}/${if(pdf!=null)"comprobante-entrega" else "entrega-con-aviso"}",body.toString(),
            "Pedido entregado. Comprobante y referencia enviados a la imprenta."))
    }

    fun loadFinance(tab:FinanceTab,period:String,page:Int){
        val s=state.value
        if(s.loading||s.pointUncertain||s.pointSection!=PointSection.FINANCE)return
        val outgoing=tab==FinanceTab.MOVEMENTS&&s.movementDirection==MovementDirection.OUTGOING
        val selected=if(outgoing){if(period in setOf("MES","SEMESTRE","ANIO"))period else s.outgoingPeriod}
            else if(period in setOf("HOY","AYER","SEMANA"))period else s.financePeriod
        mutableState.value=s.copy(finance=null,financeTab=tab,financePeriod=if(outgoing)s.financePeriod else selected,
            outgoingPeriod=if(outgoing)selected else s.outgoingPeriod,financePage=page)
        request({api.pointContext() to when(tab){
            FinanceTab.REMITTANCES->api.finance.remittances()
            FinanceTab.COLLECTIONS->api.finance.collections(selected,page)
            FinanceTab.MOVEMENTS->api.finance.movements(outgoing,selected,page)
        }}){(point,finance)->
            mutableState.value=state.value.copy(point=point,finance=finance)
        }
    }
    fun selectMovementDirection(direction:MovementDirection){
        val s=state.value
        if(s.loading||s.pointUncertain)return
        mutableState.value=s.copy(movementDirection=direction)
        loadFinance(FinanceTab.MOVEMENTS,if(direction==MovementDirection.OUTGOING)s.outgoingPeriod else s.financePeriod,0)
    }
    fun sendPoint(command:PointCommand){
        if(state.value.loading||pendingPoint!=null)return
        pendingPoint=command
        retryPoint()
    }
    fun retryPoint(){
        val command=pendingPoint?:return
        if(state.value.loading)return
        mutableState.value=state.value.copy(loading=true,error=null,message=null)
        viewModelScope.launch {
            try{
                val reply=withContext(Dispatchers.IO){api.secureRequest(command.path,"POST",command.body)}
                if(command.path.endsWith("/entregar")||command.path.endsWith("/cobro-entrega")||command.path.endsWith("/entrega-con-aviso")||command.path.endsWith("/comprobante-entrega")||command.path.endsWith("/transferencia-entrega")){
                    val response=JSONObject(reply)
                    if(!response.getBoolean("aceptado")){
                        pendingPoint=null
                        mutableState.value=state.value.copy(loading=false,pointUncertain=false,error=response.getString("mensaje"))
                        return@launch
                    }
                }
                pendingPoint=null
                mutableState.value=state.value.copy(loading=false,pointUncertain=false,pointDetail=null,message=command.message)
                refreshPoint()
            }catch(e:CancellationException){throw e}
            catch(e:Exception){
                val uncertain=e !is ApiException || e.status>=500 || e.status==408
                if(!uncertain)pendingPoint=null
                mutableState.value=state.value.copy(loading=false,pointUncertain=uncertain,
                    error=if(uncertain)"Respuesta incierta. Recuperá el mismo registro." else e.message)
            }
        }
    }

    fun refreshRider() = request({ api.riderRoutes() }) {
        mutableState.value = state.value.copy(riderRoutes = it)
    }

    fun selectRiderSection(section: RiderSection) {
        if (!state.value.loading) mutableState.value = state.value.copy(riderSection = section)
    }

    fun presentRiderOrders(routeId: String, ids: Set<String>) {
        if (state.value.loading) return
        val route = state.value.riderRoutes.firstOrNull { it.id == routeId } ?: return
        val items = route.orders.filter { it.canPresent && it.id in ids }
            .map { OrderVersion(it.id, it.version) }
        if (items.isEmpty()) return
        request({ api.presentAtPoint(routeId, items) }) { actionFinished(it, ::refreshRider) }
    }

    fun riderAction(order: RiderOrder, action: String, code: String) {
        if (state.value.loading || action == "ENTREGAR" && !validCode(code)) return
        val operation = operationFor(listOf(order.id, order.version, action, code))
        request({ api.riderAction(operation, order, action, code) }) { actionFinished(it, ::refreshRider) }
    }

    fun refreshBranch() {
        if (state.value.loading || state.value.pointUncertain || state.value.branchUncertain || state.value.adminUncertain) return
        if (state.value.branchContext == null) {
            request({ api.branchDesk.context() }) { context ->
                if (!context.canDeliver || context.branches.isEmpty()) {
                    mutableState.value = state.value.copy(destination = if (state.value.profile?.isAdministrator == true) MobileDestination.BRANCH else MobileDestination.UNSUPPORTED,
                        branchContext = context,
                        error = "Tu cuenta necesita una sucursal habilitada y permiso de gestión de entregas para usar el mostrador móvil.")
                } else {
                    mutableState.value = state.value.copy(branchContext = context, branchId = state.value.branchId
                        ?.takeIf { id -> context.branches.any { it.id == id } } ?: context.cashBranch
                        ?.takeIf { id -> context.branches.any { it.id == id } } ?: context.branches.first().id)
                    loadBranchOrders(BranchSection.READY, "", 0)
                }
            }
        } else {
            val s = state.value
            loadBranchOrders(s.branchSection, s.branchQuery, when (s.branchSection) {
                BranchSection.CASH -> s.cashLedger?.page ?: 0
                BranchSection.DISPATCH -> s.branchDispatchPage?.page ?: 0
                else -> s.branchPage.page
            })
        }
    }

    fun selectBranch(id: String) {
        val s = state.value
        if (s.loading || s.branchUncertain || s.branchContext?.branches?.none { it.id == id } != false) return
        mutableState.value = s.copy(branchId = id, branchPage = BranchPage(emptyList(), 0, 0), branchCash = null, branchCycleCash = null,
            cashLedger = null, cashDetail = null, cashEvidence = null, branchDetail = null, branchDispatchPage = null,
            branchDispatchRiders = emptyList(), branchDispatchDraft = null, branchQuery = "", message = null, error = null)
        loadBranchOrders(BranchSection.READY, "", 0)
    }

    fun loadBranchOrders(section: BranchSection, text: String, page: Int) {
        val s = state.value
        val branch = s.branchId ?: return
        val context = s.branchContext ?: return
        if (s.loading || s.branchUncertain || !context.canDeliver || context.branches.none { it.id == branch }) return
        if (section == BranchSection.CASH && !context.canSeeCash(branch, s.profile)) return
        mutableState.value = s.copy(branchSection = section, branchQuery = text.take(160),
            branchPage = BranchPage(emptyList(), 0, page), branchCash = null, branchCycleCash = null, branchDetail = null,
            branchDispatchDraft = null)
        if (section == BranchSection.CASH) loadBranchCash(s.branchCashPeriod, page)
        else if (section == BranchSection.DISPATCH) loadBranchDispatch(s.branchDispatchPhase, page)
        else request({
            val result = api.branchDesk.orders(branch, section, text, page, s.branchDeliveredPeriod)
            if (result.orders.isEmpty() && result.page > 0) api.branchDesk.orders(branch, section, text, 0, s.branchDeliveredPeriod) else result
        }) { mutableState.value = state.value.copy(branchPage = it) }
    }

    fun loadBranchDispatch(phase: DispatchPhase, page: Int = 0) {
        val s = state.value
        val branch = s.branchId ?: return
        val context = s.branchContext ?: return
        if (s.loading || s.branchUncertain || s.branchSection != BranchSection.DISPATCH || page < 0 ||
            !context.canDeliver || context.branches.none { it.id == branch }) return
        mutableState.value = s.copy(branchDispatchPhase = phase, branchDispatchPage = null,
            branchDispatchRiders = emptyList(), branchDispatchDraft = null, error = null)
        request({
            val orders = api.branchDesk.dispatchOrders(branch, phase, page)
            val actual = if (orders.orders.isEmpty() && orders.page > 0) api.branchDesk.dispatchOrders(branch, phase, 0) else orders
            actual to if (phase == DispatchPhase.HANDOFF) api.branchDesk.dispatchRiders() else emptyList()
        }) { (orders, riders) ->
            mutableState.value = state.value.copy(branchDispatchPage = orders, branchDispatchRiders = riders)
        }
    }

    fun openBranchDispatch(orders: List<DispatchOrder>) {
        val s = state.value
        if (s.loading || s.branchUncertain || s.branchSection != BranchSection.DISPATCH || s.branchDispatchDraft != null ||
            orders.isEmpty() || orders.size > 25 || orders.any { candidate ->
                s.branchDispatchPage?.orders.orEmpty().none { it.id == candidate.id && it.version == candidate.version }
            }) return
        mutableState.value = s.copy(branchDispatchDraft = orders, error = null)
    }

    fun closeBranchDispatch() {
        val s = state.value
        if (s.loading || s.branchUncertain) return
        mutableState.value = s.copy(branchDispatchDraft = null, error = null)
    }

    fun confirmBranchDispatch(riderId: String?) {
        val s = state.value
        val branch = s.branchId ?: return
        val orders = s.branchDispatchDraft ?: return
        if (s.loading || s.branchUncertain || pendingDispatch != null ||
            s.branchDispatchPhase == DispatchPhase.HANDOFF && s.branchDispatchRiders.none { it.id == riderId }) return
        try {
            val command = api.branchDesk.dispatchCommand(s.branchDispatchPhase, orders, riderId, UUID.randomUUID().toString())
            pendingDispatch = PendingDispatch(command, branch)
            runDispatchCommand()
        } catch (_: IllegalArgumentException) { mutableState.value = s.copy(error = "Revisá los pedidos y el Rider seleccionado.") }
    }

    fun retryBranchDispatch() { if (!state.value.loading) runDispatchCommand() }

    private fun runDispatchCommand() {
        val pending = pendingDispatch ?: return
        if (state.value.loading || state.value.branchId != pending.branch) return
        mutableState.value = state.value.copy(loading = true, error = null)
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { api.branchDesk.executeDispatch(pending.command) }
                pendingDispatch = null
                val next = DispatchPhase.HANDOFF
                mutableState.value = state.value.copy(loading = false, branchUncertain = false, branchDispatchDraft = null,
                    message = if (pending.command.phase == DispatchPhase.PREPARE)
                        "${result.count} pedidos preparados. Ahora podés entregarlos al Rider."
                    else "${result.count} pedidos entregados a ${result.rider}. Ya figuran en su recorrido.")
                loadBranchDispatch(next)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                val uncertain = e !is ApiException || e.status >= 500 || e.status == 408
                if (!uncertain) pendingDispatch = null
                mutableState.value = state.value.copy(loading = false, branchUncertain = uncertain,
                    error = if (uncertain) "No pudimos comprobar el despacho. Recuperá el mismo intento para no duplicarlo."
                        else e.message ?: "No pudimos registrar el despacho.")
            }
        }
    }

    fun loadBranchCash(period: String, page: Int = 0) {
        val current = state.value
        val branch = current.branchId ?: return
        if (current.loading || current.branchUncertain || current.branchSection != BranchSection.CASH ||
            period !in setOf("CICLO", "HOY", "AYER", "SEMANA")) return
        mutableState.value = current.copy(branchCashPeriod = period, branchCash = null, branchCycleCash = null, cashLedger = null,
            cashDetail = null, cashEvidence = null)
        request({
            val summary = api.branchDesk.cash(branch, 0, period)
            val cycle = if (period == "CICLO") summary else api.branchDesk.cash(branch, 0, "CICLO", summary.today)
            val ledger = api.branchDesk.ledger(branch, current.cashTab, period, page, summary.today)
            Triple(summary, cycle, if (ledger.entries.isEmpty() && page > 0)
                api.branchDesk.ledger(branch, current.cashTab, period, 0, summary.today) else ledger)
        }) {
            mutableState.value = state.value.copy(branchCash = it.first, branchCycleCash = it.second, cashLedger = it.third)
        }
    }

    fun selectBranchDeliveredPeriod(period: String) {
        val s = state.value
        if (s.loading || s.branchUncertain || s.branchSection != BranchSection.DELIVERED || period !in setOf("HOY", "SEMANA", "MES")) return
        mutableState.value = s.copy(branchDeliveredPeriod = period)
        loadBranchOrders(s.branchSection, s.branchQuery, 0)
    }
    fun selectCashTab(tab: CashTab) {
        val s = state.value
        if (s.loading || s.branchUncertain) return
        mutableState.value = s.copy(cashTab = tab, cashLedger = null)
        loadBranchCash(s.branchCashPeriod)
    }
    fun openCashEntry(entry: CashEntry?) {
        if (state.value.loading || state.value.branchUncertain) return
        mutableState.value = state.value.copy(cashDetail = entry, cashEvidence = null, error = null)
    }
    fun loadCashEvidence() {
        val s = state.value
        val entry = s.cashDetail ?: return
        val branch = s.branchId ?: return
        if (s.loading || s.branchUncertain) return
        request({ api.branchDesk.evidence(branch, entry) }) { mutableState.value = state.value.copy(cashEvidence = it) }
    }
    fun validateCash(confirm: Boolean, checked: Boolean, reason: String) {
        val s = state.value
        if (s.loading || s.branchUncertain || pendingCash != null) return
        val entry = s.cashDetail ?: return
        val branch = s.branchId ?: return
        try {
            pendingCash = api.branchDesk.validation(branch, entry, UUID.randomUUID().toString(), confirm, checked, reason)
            runCashCommand()
        } catch (_: IllegalArgumentException) { mutableState.value = s.copy(error = "Revisá la comprobación y el motivo de la decisión.") }
    }
    private fun runCashCommand() {
        val command = pendingCash ?: return
        if (state.value.loading) return
        mutableState.value = state.value.copy(loading = true, error = null)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { api.branchDesk.executeValidation(command) }
                pendingCash = null
                mutableState.value = state.value.copy(loading = false, branchUncertain = false, cashDetail = null, cashEvidence = null,
                    message = "Validación guardada. El estado del ingreso ya está actualizado.")
                loadBranchCash(state.value.branchCashPeriod)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                val uncertain = e !is ApiException || e.status >= 500 || e.status == 408
                if (!uncertain) pendingCash = null
                mutableState.value = state.value.copy(loading = false, branchUncertain = uncertain, error =
                    if (uncertain) "No pudimos confirmar la respuesta. Recuperá esta validación antes de continuar."
                    else e.message ?: "No pudimos guardar la validación.")
            }
        }
    }

    fun openBranchOrder(order: BranchOrder) {
        if (state.value.loading || state.value.branchUncertain) return
        mutableState.value = state.value.copy(branchDetail = null, message = null)
        readBranchDetail(order)
    }

    private fun readBranchDetail(order: BranchOrder, notice: String? = null) {
        val s = state.value
        val branch = s.branchId ?: return
        val financial = s.branchContext?.permissions?.any { it in listOf("REGISTRAR_COBRO", "ACREDITAR_PAGO", "REGISTRAR_DEVOLUCION") } == true
        request({ api.branchDesk.detail(branch, order, financial) }) {
            mutableState.value = state.value.copy(branchDetail = it, error = notice)
        }
    }

    fun closeBranchOrder() {
        if (state.value.loading || state.value.branchUncertain) return
        mutableState.value = state.value.copy(branchDetail = null, error = null)
        refreshBranch()
    }

    fun branchAction(action: BranchAction, code: String, method: String, reference: String) {
        val s = state.value
        val detail = s.branchDetail ?: return
        val branch = s.branchId ?: return
        if (s.loading || s.branchUncertain || pendingBranch != null) return
        try {
            val command = api.branchDesk.command(branch, detail, action, UUID.randomUUID().toString(), code, method, reference)
            pendingBranch = PendingBranch(command, branch, detail.order)
            runBranchCommand()
        } catch (e: IllegalArgumentException) {
            mutableState.value = s.copy(error = e.message?.takeUnless { it == "Failed requirement." }
                ?: "Actualizá el pedido y revisá el código, el saldo y el medio recibido.")
        }
    }

    fun retryBranchOperation() { if (!state.value.loading) { if (pendingCash != null) runCashCommand() else runBranchCommand() } }

    private fun runBranchCommand() {
        val pending = pendingBranch ?: return
        if (state.value.loading || state.value.branchId != pending.branch) return
        mutableState.value = state.value.copy(loading = true, error = null)
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { api.branchDesk.execute(pending.command) }
                pendingBranch = null
                mutableState.value = state.value.copy(loading = false, branchUncertain = false, branchDetail = null,
                    message = result.message.takeIf { result.accepted }, error = result.message.takeUnless { result.accepted })
                if (pending.command.action == BranchAction.RECEIPT || !result.accepted) {
                    readBranchDetail(pending.order, result.message.takeUnless { result.accepted })
                } else refreshBranch()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val uncertain = e !is ApiException || e.status >= 500 || e.status == 408
                if (!uncertain) pendingBranch = null
                mutableState.value = state.value.copy(loading = false, branchUncertain = uncertain,
                    error = if (uncertain) "No pudimos confirmar la respuesta. Recuperá el mismo registro antes de continuar para evitar duplicarlo."
                    else e.message ?: "No pudimos registrar el movimiento.")
            }
        }
    }

    fun logout() {
        if (state.value.loading || state.value.pointUncertain || state.value.branchUncertain || state.value.adminUncertain) return
        mutableState.value = state.value.copy(loading = true)
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { api.logout() } }
            retry = null
            pendingBranch = null
            pendingDispatch = null
            pendingCash = null
            pendingAdmin = null
            mutableState.value = AppUiState(destination = MobileDestination.LOGIN, printerUrl = settings.getString("url", null))
        }
    }

    private fun <T> request(call: () -> T, onSuccess: (T) -> Unit) {
        if (state.value.loading) return
        mutableState.value = state.value.copy(loading = true, error = null)
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { call() }
                mutableState.value = state.value.copy(loading = false)
                onSuccess(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableState.value = state.value.copy(loading = false, error = e.message ?: "No pudimos completar la consulta.")
            }
        }
    }

    private fun operationFor(key: Any): String {
        val pending = retry?.takeIf { it.first == key } ?: (key to UUID.randomUUID().toString())
        retry = pending
        return pending.second
    }

    private fun actionFinished(result: ActionResult, refresh: () -> Unit) {
        retry = null
        mutableState.value = state.value.copy(
            error = if (result.accepted) null else result.message,
            message = if (result.accepted) result.message else null,
        )
        if (result.accepted) refresh()
    }

    private fun validCode(code: String): Boolean {
        if (code.matches(Regex("[A-HJ-NP-Z2-9]{8}"))) return true
        mutableState.value = state.value.copy(error = "Ingresá los 8 caracteres del código de entrega.")
        return false
    }

    private fun openProfile(profile: Profile) {
        when (destinationFor(profile)) {
            MobileDestination.POINT -> {
                mutableState.value = AppUiState(destination = MobileDestination.POINT, profile = profile, printerUrl = settings.getString("url", null))
                refreshPoint()
            }
            MobileDestination.RIDER -> {
                mutableState.value = AppUiState(destination = MobileDestination.RIDER, profile = profile, printerUrl = settings.getString("url", null))
                refreshRider()
            }
            MobileDestination.BRANCH -> {
                mutableState.value = AppUiState(destination = MobileDestination.BRANCH, profile = profile, printerUrl = settings.getString("url", null))
                refreshBranch()
            }
            MobileDestination.UNSUPPORTED -> mutableState.value = AppUiState(
                destination = MobileDestination.UNSUPPORTED,
                profile = profile,
                printerUrl = settings.getString("url", null),
                error = if (profile.debeCambiarContrasena) "Cambiá la contraseña inicial desde la Web antes de usar Android." else null,
            )
            MobileDestination.LOGIN -> mutableState.value = AppUiState(destination = MobileDestination.LOGIN, printerUrl = settings.getString("url", null))
            MobileDestination.LINK -> mutableState.value = AppUiState()
            MobileDestination.PRINTERS, MobileDestination.PAUSES -> error("El acceso administrativo se abre desde el menú.")
        }
    }
}
