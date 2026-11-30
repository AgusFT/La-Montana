package ar.com.lamontana.mobile

import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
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
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

private fun localMoment(raw:String)=runCatching {
    DateTimeFormatter.ofPattern("dd/MM HH:mm").withZone(ZoneId.of("America/Argentina/Buenos_Aires")).format(Instant.parse(raw))
}.getOrDefault(raw)

@Composable
internal fun PointFinanceScreen(state:AppUiState,load:(FinanceTab,String,Int)->Unit,send:(PointCommand)->Unit){
    val enabled=!state.loading&&!state.pointUncertain
    var form by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<Movement?>(null) }
    Row(horizontalArrangement=Arrangement.spacedBy(7.dp)){
        FinanceTab.entries.forEach { tab->
            FilterChip(selected=state.financeTab==tab,enabled=enabled,
                onClick={form=false;detail=null;load(tab,state.financePeriod,0)},label={Text(tab.title)})
        }
    }
    if(state.financeTab!=FinanceTab.REMITTANCES)Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
        listOf("HOY" to "Hoy","AYER" to "Ayer","SEMANA" to "7 días").forEach{(value,label)->
            FilterChip(selected=state.financePeriod==value,enabled=enabled,onClick={load(state.financeTab,value,0)},label={Text(label)})
        }
    }
    val view=state.finance?:return
    if(state.financeTab==FinanceTab.REMITTANCES){
        Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp),colors=CardDefaults.cardColors(containerColor=Navy)){
            Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                Text("Pendiente de rendición",color=Color.White,fontSize=14.sp)
                Text(money(view.amounts.first().second),color=Color.White,fontSize=29.sp,fontWeight=FontWeight.Bold)
                Text("Fondos recibidos por el punto aún no confirmados por la imprenta",color=Color.White,fontSize=12.sp)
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
        Text("Cuando entregues efectivo o hagas una transferencia a la imprenta, informá el importe y el destinatario. La sucursal confirma después que lo recibió.",fontSize=13.sp)
        if(view.accounts.isEmpty()) Text("Todavía no hay un destinatario habilitado para rendir. Administración debe acordar y habilitar una sucursal y el medio de entrega para este punto.",color=Color(0xFF76521B),fontSize=13.sp)
        Button(enabled=enabled&&view.accounts.isNotEmpty()&&view.available.toBigDecimalOrNull()?.signum()==1,onClick={form=true}){Text("Informar rendición")}
        if(view.settlements.isEmpty())Text("Todavía no hay rendiciones informadas.")
        view.settlements.forEach{r->ListItem(headlineContent={Text("${money(r.amount)} · ${r.state}")},
            supportingContent={Text("${localMoment(r.date)} · ${r.recipient} · ${r.method}\n${r.note}")})}
        if(form&&view.accounts.isNotEmpty())ReportRemittance(view.accounts,view.available,{form=false}){data->
            form=false
            send(PointCommand("/api/punto/rendiciones",data.toString(),"Rendición informada. Pendiente de confirmación."))
        }
    }else if(state.financeTab==FinanceTab.COLLECTIONS){
        val amounts=view.amounts.toMap()
        Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp),colors=CardDefaults.cardColors(containerColor=Navy)){
            Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                Text("Recibido por el punto · ${if(state.financePeriod=="HOY")"hoy" else if(state.financePeriod=="AYER")"ayer" else "últimos 7 días"}",color=Color.White,fontSize=14.sp)
                Text(money(amounts["Recibido por el punto"]?:"0"),color=Color.White,fontSize=30.sp,fontWeight=FontWeight.Bold)
                Text("Dinero efectivamente recibido en este período",color=Color.White,fontSize=12.sp)
            }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
            listOf("Efectivo","Transferencias al punto").forEach{label->
                Card(Modifier.weight(1f),colors=CardDefaults.cardColors(containerColor=Color.White)){
                    Column(Modifier.padding(12.dp)){
                        Text(label,fontSize=12.sp,color=Ink)
                        Text(money(amounts[label]?:"0"),fontSize=18.sp,fontWeight=FontWeight.Bold,color=Ink)
                    }
                }
            }
        }
        Card(colors=CardDefaults.cardColors(containerColor=Color.White)){
            Column(Modifier.fillMaxWidth().padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text("Transferencias directas a sucursal · ${money(amounts["Directo a sucursal"]?:"0")}")
                Text("Total gestionado · ${money(amounts["Total gestionado"]?:"0")}",fontWeight=FontWeight.Bold)
                Text("Pendiente de clientes para retirar · ${money(amounts["Pendiente de cobro al retirar"]?:"0")}",color=Green)
            }
        }
    }else{
        Text("Movimientos · ${view.total} en el período",fontWeight=FontWeight.Bold,fontSize=17.sp,color=Ink)
        Text("Cobros e informes registrados por este punto. Tocá una fila para ver la referencia y el detalle.",fontSize=12.sp,color=Color(0xFF60758C))
        if(view.movements.isEmpty())Text("No hay movimientos en este período.",fontSize=13.sp)
        else Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(14.dp),colors=CardDefaults.cardColors(containerColor=Color.White)){
            Column{
                Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=10.dp)){
                    Text("PEDIDO",Modifier.weight(.85f),fontSize=10.sp,fontWeight=FontWeight.Bold,color=Color(0xFF60758C))
                    Text("IMPORTE",Modifier.weight(1.05f),fontSize=10.sp,fontWeight=FontWeight.Bold,color=Color(0xFF60758C))
                    Text("MEDIO",Modifier.weight(1.2f),fontSize=10.sp,fontWeight=FontWeight.Bold,color=Color(0xFF60758C))
                }
                view.movements.forEach{m->
                    HorizontalDivider(color=Color(0xFFE4EAF2))
                    Column(Modifier.fillMaxWidth().clickable(enabled=enabled){detail=m}.padding(12.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                        Row(Modifier.fillMaxWidth()){
                            Text("PED-${m.order}",Modifier.weight(.85f),fontWeight=FontWeight.Bold,fontSize=13.sp,color=Ink)
                            Text(money(m.amount),Modifier.weight(1.05f),fontWeight=FontWeight.Bold,fontSize=13.sp,color=Ink)
                            Text(m.method.lowercase().replaceFirstChar(Char::uppercase),Modifier.weight(1.2f),fontSize=12.sp,color=Ink)
                        }
                        Text("Destinatario: ${m.recipient}",fontSize=12.sp,color=Ink)
                        Text("${localMoment(m.date)} · ${when{
                            m.documentedDelivery->"Entrega con comprobante registrada"
                            m.type=="COBRO"->"Cobro registrado"
                            m.state=="PENDIENTE"->"Transferencia informada"
                            else->m.state.replace('_',' ').lowercase().replaceFirstChar(Char::uppercase)
                        }}",fontSize=11.sp,color=if(m.documentedDelivery)Green else Color(0xFF60758C))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
            if(state.financePage>0)TextButton(enabled=enabled,onClick={load(FinanceTab.MOVEMENTS,state.financePeriod,state.financePage-1)}){Text("Anteriores")}
            else Spacer(Modifier.width(1.dp))
            if((state.financePage+1)*25<view.total)TextButton(enabled=enabled,onClick={load(FinanceTab.MOVEMENTS,state.financePeriod,state.financePage+1)}){Text("Siguientes")}
        }
    }
    detail?.let{m->AlertDialog(onDismissRequest={detail=null},title={Text("PED-${m.order} · ${money(m.amount)}")},
        text={Column{
            Text("${localMoment(m.date)}\n${m.method} · ${m.recipient}\n${if(m.documentedDelivery) "Entrega documentada por el punto" else m.state}\n${m.reference}")
            if(m.documentedDelivery) Text("Comprobante y referencia enviados a la imprenta. La acreditación se concilia en Caja.", fontSize=12.sp)
            var fileError by remember{mutableStateOf("")}
            if(m.state=="PENDIENTE"&&!m.documentedDelivery)ProofPicker("Adjuntar comprobante PDF","application/pdf",{file->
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
private fun ReportRemittance(accounts:List<FinanceAccount>,available:String,close:()->Unit,send:(JSONObject)->Unit){
    var account by remember(accounts) { mutableStateOf(accounts.first()) }
    var amount by remember { mutableStateOf("") }
    var reference by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var attachment by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf("") }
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
                        Text("2. ¿A quién y cómo entregaste el dinero?",fontWeight=FontWeight.Bold,color=Ink,fontSize=15.sp)
                        accounts.forEach{a->
                            val selected=account.id==a.id
                            Card(Modifier.fillMaxWidth().clickable{account=a;reference=""},
                                colors=CardDefaults.cardColors(containerColor=if(selected)Color(0xFFE8F0FF) else Color.White),
                                shape=RoundedCornerShape(12.dp),border=androidx.compose.foundation.BorderStroke(1.dp,
                                    if(selected)Color(0xFF075BFF) else Color(0xFFD7E0EC))){
                                Row(Modifier.fillMaxWidth().padding(10.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                                    RadioButton(selected=selected,onClick=null)
                                    Column(Modifier.padding(start=6.dp)){
                                        Text(a.name,fontWeight=FontWeight.SemiBold,color=Ink,fontSize=13.sp)
                                        Text(if(a.method=="EFECTIVO")"Efectivo · entrega en persona" else "Transferencia bancaria",
                                            color=Color(0xFF52677E),fontSize=12.sp)
                                    }
                                }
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
                        ProofPicker(if(attachment==null)"Adjuntar foto o PDF (opcional)" else "Cambiar comprobante adjunto","*/*",
                            {attachment=it;error=""},{error=it})
                        if(attachment!=null)Text("Comprobante listo para enviar",color=Green,fontSize=12.sp,fontWeight=FontWeight.SemiBold)
                        if(error.isNotEmpty())Text(error,color=Color(0xFFB3261E),fontSize=12.sp)
                        Text("La sucursal confirmará después que recibió el dinero.",fontSize=12.sp,color=Color(0xFF60758C))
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
