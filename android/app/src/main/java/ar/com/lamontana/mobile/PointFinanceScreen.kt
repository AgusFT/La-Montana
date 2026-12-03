package ar.com.lamontana.mobile

import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import ar.com.lamontana.mobile.ui.Navy
import ar.com.lamontana.mobile.ui.Ink
import ar.com.lamontana.mobile.ui.Green
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ar.com.lamontana.mobile.data.*
import ar.com.lamontana.mobile.model.FinanceTab
import ar.com.lamontana.mobile.model.MovementDirection
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

private fun localMoment(raw:String)=runCatching {
    DateTimeFormatter.ofPattern("dd/MM HH:mm").withZone(ZoneId.of("America/Argentina/Buenos_Aires")).format(Instant.parse(raw))
}.getOrDefault(raw)
private fun localDate(raw:String)=runCatching{
    java.time.LocalDate.parse(raw).format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
}.getOrDefault(raw)

@Composable
internal fun PointFinanceScreen(state:AppUiState,load:(FinanceTab,String,Int)->Unit,send:(PointCommand)->Unit,
    onDirection:(MovementDirection)->Unit={}){
    val enabled=!state.loading&&!state.pointUncertain
    var form by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<Movement?>(null) }
    Row(horizontalArrangement=Arrangement.spacedBy(7.dp)){
        FinanceTab.entries.forEach { tab->
            FilterChip(modifier=Modifier.guideTarget("finance_${tab.name.lowercase()}"),selected=state.financeTab==tab,enabled=enabled,
                onClick={form=false;detail=null;load(tab,state.financePeriod,0)},label={Text(tab.title)})
        }
    }
    val outgoing=state.financeTab==FinanceTab.MOVEMENTS&&state.movementDirection==MovementDirection.OUTGOING
    val period=if(outgoing)state.outgoingPeriod else state.financePeriod
    if(state.financeTab==FinanceTab.MOVEMENTS)Row(horizontalArrangement=Arrangement.spacedBy(7.dp)){
        MovementDirection.entries.forEach{direction->
            FilterChip(modifier=Modifier.guideTarget("finance_${direction.name.lowercase()}"),
                selected=state.movementDirection==direction,enabled=enabled,onClick={detail=null;onDirection(direction)},label={Text(direction.title)})
        }
    }
    if(state.financeTab!=FinanceTab.REMITTANCES)Row(Modifier.guideTarget("finance_period"),horizontalArrangement=Arrangement.spacedBy(6.dp)){
        (if(outgoing)listOf("MES" to "Este mes","SEMESTRE" to "6 meses","ANIO" to "Este año")
            else listOf("HOY" to "Hoy","AYER" to "Ayer","SEMANA" to "7 días")).forEach{(value,label)->
            FilterChip(selected=period==value,enabled=enabled,onClick={load(state.financeTab,value,0)},label={Text(label)})
        }
    }
    if(LocalGuideStep.current!=null){
        PointFinanceGuideExample(state.financeTab,outgoing)
        return
    }
    val view=state.finance?:return
    if(state.financeTab==FinanceTab.REMITTANCES){
        Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp),colors=CardDefaults.cardColors(containerColor=Navy)){
            Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                Text("Disponible para rendir",color=Color.White,fontSize=14.sp)
                Text(money(view.available),color=Color.White,fontSize=29.sp,fontWeight=FontWeight.Bold)
                Text("Dinero que todavía tenés que entregar a la imprenta",color=Color.White,fontSize=12.sp)
            }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
            view.amounts.drop(1).forEach{(label,value)->
                Card(Modifier.weight(1f),colors=CardDefaults.cardColors(containerColor=Color.White)){
                    Column(Modifier.padding(12.dp)){
                        Text(label,color=Ink,fontSize=12.sp)
                        Text(money(value),color=Ink,fontWeight=FontWeight.Bold,fontSize=18.sp)
                    }
                }
            }
        }
        Text("Informá la rendición después de entregar el dinero. El importe informado ya se descuenta de lo disponible.",fontSize=13.sp)
        if(view.accounts.isEmpty()) Text("Todavía no hay un destinatario habilitado para rendir. Administración debe acordar y habilitar una sucursal y el medio de entrega para este punto.",color=Color(0xFF76521B),fontSize=13.sp)
        Button(modifier=Modifier.guideTarget("finance_remittance_button"),
            enabled=enabled&&view.accounts.isNotEmpty()&&view.available.toBigDecimalOrNull()?.signum()==1,onClick={form=true}){Text("Informar rendición")}
        Text("Consultá las rendiciones realizadas en Movimientos → Egresos.",fontSize=12.sp,color=Color(0xFF60758C))
        if(form&&view.accounts.isNotEmpty())ReportRemittance(view.accounts,view.available,{form=false}){data->
            form=false
            send(PointCommand("/api/punto/rendiciones",data.toString(),"Rendición registrada. El dinero ya figura como rendido."))
        }
    }else if(state.financeTab==FinanceTab.COLLECTIONS){
        PointCollectionsSummary(view.amounts.toMap(),state.financePeriod)
    }else{
        Text("Movimientos · ${view.total} en el período",fontWeight=FontWeight.Bold,fontSize=17.sp,color=Ink)
        Text(if(outgoing)"Rendiciones a la imprenta y devoluciones a clientes. Tocá una fila para ver el detalle."
            else "Cobros e informes registrados por este punto. Tocá una fila para ver la referencia y el detalle.",fontSize=12.sp,color=Color(0xFF60758C))
        if(view.from.isNotBlank())Text("Del ${localDate(view.from)} al ${localDate(view.until)}",fontSize=12.sp,color=Color(0xFF60758C))
        if(view.movements.isEmpty())Text("No hay movimientos en este período.",fontSize=13.sp)
        else Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(14.dp),colors=CardDefaults.cardColors(containerColor=Color.White)){
            Column{
                Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=10.dp)){
                    Text(if(outgoing)"OPERACIÓN" else "PEDIDO",Modifier.weight(.85f),fontSize=10.sp,fontWeight=FontWeight.Bold,color=Color(0xFF60758C))
                    Text("IMPORTE",Modifier.weight(1.05f),fontSize=10.sp,fontWeight=FontWeight.Bold,color=Color(0xFF60758C))
                    Text("MEDIO",Modifier.weight(1.2f),fontSize=10.sp,fontWeight=FontWeight.Bold,color=Color(0xFF60758C))
                }
                view.movements.forEachIndexed{index,m->
                    HorizontalDivider(color=Color(0xFFE4EAF2))
                    Column(Modifier.fillMaxWidth().then(if(index==0)Modifier.guideTarget("finance_movement_list") else Modifier)
                        .clickable(enabled=enabled){detail=m}.padding(12.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                        Row(Modifier.fillMaxWidth()){
                            Text(if(m.type=="RENDICION")"Rendición" else "PED-${m.order}",Modifier.weight(.85f),fontWeight=FontWeight.Bold,fontSize=13.sp,color=Ink)
                            Text(money(m.amount),Modifier.weight(1.05f),fontWeight=FontWeight.Bold,fontSize=13.sp,color=Ink)
                            Text(m.method.lowercase().replaceFirstChar(Char::uppercase),Modifier.weight(1.2f),fontSize=12.sp,color=Ink)
                        }
                        Text("Destinatario: ${m.recipient}",fontSize=12.sp,color=Ink)
                        Text("${localMoment(m.date)} · ${when{
                            m.state=="REVISAR"->"Requiere revisión"
                            m.type=="RENDICION"->"Rendido"
                            m.type=="DEVOLUCION"->"Devuelto al cliente"
                            m.documentedDelivery->"Entrega con comprobante registrada"
                            m.type=="COBRO"->"Cobro registrado"
                            m.state=="PENDIENTE"->"Transferencia informada"
                            else->m.state.replace('_',' ').lowercase().replaceFirstChar(Char::uppercase)
                        }}",fontSize=11.sp,color=if(m.state=="REVISAR")Color(0xFF9B321B) else if(m.documentedDelivery||m.type=="RENDICION")Green else Color(0xFF60758C))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
            if(state.financePage>0)TextButton(enabled=enabled,onClick={load(FinanceTab.MOVEMENTS,period,state.financePage-1)}){Text("Anteriores")}
            else Spacer(Modifier.width(1.dp))
            if((state.financePage+1)*25<view.total)TextButton(enabled=enabled,onClick={load(FinanceTab.MOVEMENTS,period,state.financePage+1)}){Text("Siguientes")}
        }
    }
    detail?.let{m->AlertDialog(onDismissRequest={detail=null},title={Text("${if(m.type=="RENDICION")"Rendición" else "PED-${m.order}"} · ${money(m.amount)}")},
        text={Column{
            Text("${localMoment(m.date)}\n${m.method} · ${m.recipient}\n${when{m.state=="REVISAR"->"Requiere revisión";m.type=="RENDICION"->"Rendido";m.documentedDelivery->"Entrega documentada por el punto";m.state=="PENDIENTE"->"Transferencia informada";else->m.state}}\n${m.reference}")
            if(m.note.isNotBlank())Text(m.note,fontSize=12.sp)
            if(m.documentedDelivery) Text("Comprobante y referencia enviados a la imprenta. La acreditación se concilia en Caja.", fontSize=12.sp)
            var fileError by remember{mutableStateOf("")}
            if(m.type=="AVISO"&&m.state=="PENDIENTE"&&!m.documentedDelivery)ProofPicker("Adjuntar comprobante PDF","application/pdf",{file->
                detail=null
                send(PointCommand("/api/punto/avisos/${m.id}/comprobante",JSONObject().put("operacion",UUID.randomUUID().toString()).put("pdf",file).toString(),"Comprobante guardado."))
            },{fileError=it})
            if(fileError.isNotEmpty())Text(fileError)
        }},
        confirmButton={if(m.canVerify)Button(onClick={detail=null;send(PointCommand("/api/punto/finanzas/verificar",
            JSONObject().put("operacion",UUID.randomUUID().toString()).put("aviso",m.id).put("cotizacion",m.quote).toString(),"Acreditación confirmada."))}){
            Text("Verifiqué la acreditación")}},dismissButton={TextButton(onClick={detail=null}){Text("Cerrar")}})}
}

@Composable
private fun PointCollectionsSummary(amounts:Map<String,String>,period:String){
    val received=amounts["Recibido por el punto"]?:"0"
    val direct=amounts["Directo a sucursal"]?:"0"
    val total=amounts["Total gestionado"]?:"0"
    val pending=amounts["Pendiente de cobro al retirar"]?:"0"
    val periodLabel=when(period){"HOY"->"hoy";"AYER"->"ayer";else->"últimos 7 días"}
    Card(Modifier.fillMaxWidth().guideTarget("finance_summary"),shape=RoundedCornerShape(16.dp),
        colors=CardDefaults.cardColors(containerColor=Navy)){
        Column(Modifier.fillMaxWidth().padding(18.dp)){
            Text("Total gestionado · $periodLabel",color=Color.White,fontSize=14.sp)
            Text(money(total),color=Color.White,fontSize=30.sp,fontWeight=FontWeight.Bold)
        }
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
        PointFinanceTotal("Recibido por el punto",received,Green,Modifier.weight(1f))
        PointFinanceTotal("Directo a sucursal",direct,Color(0xFF075BFF),Modifier.weight(1f))
    }
    Card(Modifier.fillMaxWidth().guideTarget("finance_composition"),shape=RoundedCornerShape(16.dp),
        colors=CardDefaults.cardColors(containerColor=Color.White)){
        Column(Modifier.fillMaxWidth().padding(14.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Text("Composición de los cobros",color=Ink,fontSize=14.sp,fontWeight=FontWeight.Bold)
            Column(Modifier.fillMaxWidth().background(Green.copy(alpha=0.07f),RoundedCornerShape(12.dp)).padding(12.dp),
                verticalArrangement=Arrangement.spacedBy(8.dp)){
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                    Text("+  Recibido por el punto",Modifier.weight(1f),color=Green,fontSize=14.sp,fontWeight=FontWeight.Bold)
                    Text(money(received),color=Green,fontSize=16.sp,fontWeight=FontWeight.Bold)
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    Column(Modifier.weight(1f)){
                        Text("Efectivo",color=Ink,fontSize=11.sp)
                        Text(money(amounts["Efectivo"]?:"0"),color=Ink,fontSize=12.sp,fontWeight=FontWeight.Medium)
                    }
                    Column(Modifier.weight(1f)){
                        Text("Transferencias al punto",color=Ink,fontSize=11.sp)
                        Text(money(amounts["Transferencias al punto"]?:"0"),color=Ink,fontSize=12.sp,fontWeight=FontWeight.Medium)
                    }
                }
            }
            Column(Modifier.fillMaxWidth().background(Color(0xFFEAF1FF),RoundedCornerShape(12.dp)).padding(12.dp),
                verticalArrangement=Arrangement.spacedBy(4.dp)){
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                    Text("+  Directo a sucursal",Modifier.weight(1f),color=Color(0xFF075BFF),fontSize=14.sp,fontWeight=FontWeight.Bold)
                    Text(money(direct),color=Color(0xFF075BFF),fontSize=16.sp,fontWeight=FontWeight.Bold)
                }
                Text("Transferencias del cliente a la imprenta",color=Ink,fontSize=11.sp)
            }
            Row(Modifier.fillMaxWidth().background(Color(0xFFEAF1FB),RoundedCornerShape(12.dp)).padding(12.dp),
                horizontalArrangement=Arrangement.SpaceBetween){
                Text("=  Total gestionado",Modifier.weight(1f),color=Navy,fontSize=13.sp,fontWeight=FontWeight.Bold)
                Text(money(total),color=Navy,fontSize=17.sp,fontWeight=FontWeight.Bold)
            }
        }
    }
    Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(14.dp),
        colors=CardDefaults.cardColors(containerColor=Color(0xFFFFF6E6))){
        Column(Modifier.fillMaxWidth().padding(14.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                Text("Por cobrar al retirar",Modifier.weight(1f),color=Color(0xFF76521B),fontSize=13.sp,fontWeight=FontWeight.Bold)
                Text(money(pending),color=Color(0xFF76521B),fontSize=15.sp,fontWeight=FontWeight.Bold)
            }
            Text("Pedidos aún por retirar · fuera de los cobros de arriba",color=Color(0xFF76521B),fontSize=11.sp)
        }
    }
}

@Composable
private fun PointFinanceTotal(label:String,amount:String,color:Color,modifier:Modifier){
    Card(modifier,colors=CardDefaults.cardColors(containerColor=Color.White)){
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
            Text(label,color=Ink,fontSize=11.sp)
            Text(money(amount),color=color,fontSize=16.sp,fontWeight=FontWeight.Bold)
        }
    }
}

@Composable
private fun PointFinanceGuideExample(tab: FinanceTab, outgoing: Boolean) {
    Text("EJEMPLO DE LA GUÍA · LOS SALDOS REALES VUELVEN AL CERRARLA", color = Color(0xFF285E9D),
        fontSize = 10.sp, fontWeight = FontWeight.Bold)
    when(tab){
        FinanceTab.COLLECTIONS -> {
            PointCollectionsSummary(mapOf("Efectivo" to "0.00","Transferencias al punto" to "1802.00",
                "Recibido por el punto" to "1802.00","Directo a sucursal" to "1000.00",
                "Total gestionado" to "2802.00","Pendiente de cobro al retirar" to "500.00"),"HOY")
        }
        FinanceTab.MOVEMENTS -> {
            Text(if(outgoing) "Egresos · rendiciones y devoluciones" else "Ingresos · cobros y transferencias", color = Ink,
                fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Card(Modifier.fillMaxWidth().guideTarget("finance_movement_list"), shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if(outgoing) "Rendición de ejemplo" else "PED-EJEMPLO", fontWeight = FontWeight.Bold, color = Ink)
                        Text(if(outgoing) "$ 1.000,00" else "$ 1.802,00", fontWeight = FontWeight.Bold, color = Ink)
                    }
                    Text("Transferencia · Casa Matriz (ejemplo)", fontSize = 12.sp, color = Ink)
                    Text(if(outgoing) "Rendido · referencia 12345678" else "Comprobante registrado · referencia 12345678",
                        fontSize = 12.sp, color = Green)
                }
            }
        }
        FinanceTab.REMITTANCES -> {
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Navy)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Disponible para rendir · ejemplo", color = Color.White, fontSize = 13.sp)
                    Text("$ 1.000,00", color = Color.White, fontSize = 29.sp, fontWeight = FontWeight.Bold)
                }
            }
            Text("Destinatario autorizado de ejemplo: Casa Matriz · transferencia", color = Ink, fontSize = 12.sp)
            Card(Modifier.guideTarget("finance_remittance_button"), shape = RoundedCornerShape(10.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF0C59FF))) {
                Text("Informar rendición", Modifier.padding(horizontal = 14.dp, vertical = 10.dp), color = Color.White)
            }
        }
    }
}

@Composable
private fun ReportRemittance(accounts:List<FinanceAccount>,available:String,close:()->Unit,send:(JSONObject)->Unit){
    var account by remember(accounts) { mutableStateOf(accounts.first()) }
    var amount by remember { mutableStateOf("") }
    var reference by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var attachment by remember { mutableStateOf<String?>(null) }
    val amountValue=amount.replace(',','.').toBigDecimalOrNull()
    val availableValue=available.toBigDecimalOrNull()
    val overLimit=amountValue!=null&&availableValue!=null&&amountValue>availableValue
    val valid=amountValue!=null&&amountValue.signum()>0&&!overLimit&&availableValue!=null&&reference.isNotBlank()
    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false)){
        Card(Modifier.fillMaxWidth(.92f).heightIn(max=690.dp),shape=RoundedCornerShape(24.dp),
            colors=CardDefaults.cardColors(containerColor=Color(0xFFF7F8FC))){
            Column{
                Column(Modifier.fillMaxWidth().padding(start=20.dp,end=20.dp,top=20.dp,bottom=12.dp)){
                    Text("Informar rendición",fontSize=22.sp,fontWeight=FontWeight.Bold,color=Ink)
                    Text("Registrá el dinero que entregaste a la imprenta.",fontSize=12.sp,color=Color(0xFF60758C))
                }
                HorizontalDivider(color=Color(0xFFE2E8F0))
                Column(Modifier.weight(1f,fill=false).verticalScroll(rememberScrollState())
                    .padding(horizontal=20.dp,vertical=16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
                    Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                        Text("1. Importe",fontWeight=FontWeight.Bold,color=Ink,fontSize=15.sp)
                        Card(colors=CardDefaults.cardColors(containerColor=Navy),shape=RoundedCornerShape(13.dp)){
                            Column(Modifier.fillMaxWidth().padding(14.dp)){
                                Text("DISPONIBLE PARA RENDIR",color=Color(0xFFB8D4EB),fontSize=11.sp,fontWeight=FontWeight.Bold)
                                Text(money(available),color=Color.White,fontSize=24.sp,fontWeight=FontWeight.Bold)
                            }
                        }
                        OutlinedTextField(value=amount,onValueChange={value->
                            if(value.matches(Regex("[0-9]*([.,][0-9]{0,2})?")))amount=value
                        },label={Text("¿Cuánto vas a rendir?")},prefix={Text("$ ")},
                            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),
                            isError=overLimit,singleLine=true,modifier=Modifier.fillMaxWidth())
                        if(overLimit)Text("El importe supera lo disponible para rendir.",color=Color(0xFFB3261E),fontSize=12.sp)
                    }
                    HorizontalDivider(color=Color(0xFFE2E8F0))
                    Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                        Text("2. Destinatario autorizado y medio",fontWeight=FontWeight.Bold,color=Ink,fontSize=15.sp)
                        val recipients=accounts.groupBy{it.branch.ifBlank{it.name}}
                        Text("¿A quién le rendís?",fontSize=12.sp,color=Color(0xFF52677E))
                        recipients.forEach{(id,options)->
                            val selected=account.branch.ifBlank{account.name}==id
                            Card(Modifier.fillMaxWidth().clickable{if(!selected){account=options.first();reference="";attachment=null}},
                                colors=CardDefaults.cardColors(containerColor=if(selected)Color(0xFFE8F0FF) else Color.White),
                                shape=RoundedCornerShape(12.dp),border=androidx.compose.foundation.BorderStroke(1.dp,
                                    if(selected)Color(0xFF075BFF) else Color(0xFFD7E0EC))){
                                Row(Modifier.fillMaxWidth().padding(10.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                                    RadioButton(selected=selected,onClick=null)
                                    Column(Modifier.padding(start=6.dp)){
                                        Text(options.first().name,fontWeight=FontWeight.SemiBold,color=Ink,fontSize=13.sp)
                                        Text("Autorizado por la imprenta",color=Color(0xFF52677E),fontSize=12.sp)
                                    }
                                }
                            }
                        }
                        Text("¿Cómo entregaste el dinero?",fontSize=12.sp,color=Color(0xFF52677E))
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            recipients[account.branch.ifBlank{account.name}].orEmpty().forEach{option->
                                FilterChip(selected=account.id==option.id,onClick={if(account.id!=option.id){account=option;reference="";attachment=null}},
                                    label={Text(if(option.method=="EFECTIVO")"Efectivo" else "Transferencia")})
                            }
                        }
                        if(account.instructions.isNotBlank()&&!account.instructions.equals(account.method,ignoreCase=true))
                            Text("Datos del destinatario: ${account.instructions}",fontSize=12.sp,color=Color(0xFF52677E))
                    }
                    HorizontalDivider(color=Color(0xFFE2E8F0))
                    Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                        Text("3. Datos de la entrega",fontWeight=FontWeight.Bold,color=Ink,fontSize=15.sp)
                        OutlinedTextField(value=reference,onValueChange={reference=it.take(if(account.method=="EFECTIVO")140 else 160)},
                            label={Text(if(account.method=="EFECTIVO")"Nombre de quien recibió el efectivo" else "Número o referencia de la transferencia")},
                            singleLine=true,modifier=Modifier.fillMaxWidth())
                        OutlinedTextField(value=note,onValueChange={note=it.take(300)},label={Text("Observación (opcional)")},
                            minLines=2,maxLines=3,modifier=Modifier.fillMaxWidth())
                        Text("Comprobante (opcional)",fontSize=12.sp,color=Color(0xFF60758C))
                        ProofAttachmentPicker(enabled=true,onProof={attachment=it})
                        if(attachment!=null)Text("Comprobante listo para enviar",color=Green,fontSize=12.sp,fontWeight=FontWeight.SemiBold)
                        Text("Al informar, el importe quedará registrado como rendido en tus movimientos.",fontSize=12.sp,color=Color(0xFF60758C))
                    }
                }
                HorizontalDivider(color=Color(0xFFE2E8F0))
                Row(Modifier.fillMaxWidth().padding(14.dp),horizontalArrangement=Arrangement.End,
                    verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                    TextButton(onClick=close){Text("Volver")}
                    Spacer(Modifier.width(6.dp))
                    Button(enabled=valid,onClick={send(JSONObject().put("operacion",UUID.randomUUID().toString())
                        .put("cuenta",account.id).put("importe",amountValue!!.toPlainString())
                        .put(if(account.method=="EFECTIVO")"receptor" else "referencia",reference.trim())
                        .put("observacion",note.trim()).put("comprobante",attachment))}){Text("Informar rendición")}
                }
            }
        }
    }
}

@Composable
private fun ProofPicker(label:String,type:String,selected:(String)->Unit,failed:(String)->Unit){
    val resolver=LocalContext.current.contentResolver
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null)runCatching {
            val bytes=requireNotNull(resolver.openInputStream(uri)).use { stream->
                val output=java.io.ByteArrayOutputStream()
                val buf=ByteArray(8192)
                var n=stream.read(buf)
                while(n!=-1){require(output.size()+n<=2097152);output.write(buf,0,n);n=stream.read(buf)}
                output.toByteArray()
            }
            require(bytes.isNotEmpty())
            selected(Base64.encodeToString(bytes,Base64.NO_WRAP))
        }.onFailure{failed("Elegí un comprobante de hasta 2 MiB.")}
    }
    TextButton(onClick={picker.launch(if(type=="*/*")arrayOf("image/*","application/pdf") else arrayOf(type))}){Text(label)}
}
