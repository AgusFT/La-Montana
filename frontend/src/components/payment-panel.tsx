//#region ENCABEZADO · src/components/payment-panel.tsx
/*
 * ========================================================================
 * ARCHIVO: src/components/payment-panel.tsx
 * ========================================================================
 * FUNCIÓN
 * Presenta movimientos y saldos de una cotización y permite informar, descartar, recibir, aplicar
 * o devolver dinero según los permisos y condiciones vigentes.
 *
 * ------------------------------------------------------------------------
 * COMPONENTES, FUNCIONES Y MÉTODOS DECLARADOS
 * Incluye funciones nombradas, auxiliares anidadas y callbacks asignados a un nombre. Ámbito ::
 * firma identifica funciones internas; el retorno se muestra cuando está declarado explícitamente.
 * - El modo compact conserva las mismas operaciones y controles en un subpaso del resumen.
 * - [export] PaymentPanel({quote,internal=false,onChange,compact=false,title,advanceRequired=false,onLockChange,refresh=0,onSaved}:
 *   {quote:string;internal?:boolean;onChange?:()=>void})
 *   Componente de interfaz.
 * - [async] PaymentPanel :: load()
 * - PaymentPanel :: choose(a: Action)
 * - [async] PaymentPanel :: submit(e: FormEvent<HTMLFormElement>)
 * - [async] PaymentPanel :: execute()
 * - PaymentPanel :: permission(p: string)
 *
 * ------------------------------------------------------------------------
 * TIPOS DECLARADOS
 * - Action (tipo).
 *
 * ------------------------------------------------------------------------
 * VALORES DE MÓDULO Y REEXPORTACIONES
 * - names [const].
 * ========================================================================
 */
//#endregion

"use client";
import {nombreMedio} from "@/lib/medio-pago";
import {useEffect,useRef,useState,type FormEvent} from "react";
import {quoteRead,date,money} from "@/lib/quote-types";
import {isPaymentView,type PaymentView,type Payment} from "@/lib/payment-types";
import {secureMutation,MutationError} from "@/lib/secure-mutation";
import {CancelarEnlace,ConciliarReembolso,MercadoPagoCheckout,MercadoPagoDevolver} from "./mercado-pago";
import {PaymentEvidence} from "./payment-evidence";
import {ClientTransferDialog} from "./client-transfer-dialog";
import {PaymentReceiptDialog} from "./payment-receipt-dialog";
import {financialEventLabels} from "@/lib/payment-receipt";
import "@/app/client.css";
import "@/app/payments.css";
import {PaymentDeadlinePanel} from "./payment-deadline";

type Action={type:"informar"|"descartar"|"recibir"|"aplicar"|"devolver";payment?:Payment;intento?:string;medio?:string};
const names:Record<Action["type"],string>={informar:"Informar transferencia",descartar:"Descartar transferencia informada",recibir:"Registrar dinero recibido",aplicar:"Aplicar dinero a esta cotización",devolver:"Registrar devolución realizada"};
export function PaymentPanel({quote,internal=false,onChange,compact=false,title,advanceRequired=false,onLockChange,refresh=0,onSaved,allowReport=true}:{quote:string;internal?:boolean;onChange?:()=>void;compact?:boolean;title?:string;advanceRequired?:boolean;onLockChange?:(locked:boolean)=>void;refresh?:number;onSaved?:()=>void;allowReport?:boolean}){
 const base=`/api/${internal?"operacion":"cliente"}/cotizaciones/${quote}/pagos`;
 const[data,setData]=useState<PaymentView|null>(null),[loading,setLoading]=useState(true),[busy,setBusy]=useState(false),[uncertain,setUncertain]=useState(false),[error,setError]=useState(""),[success,setSuccess]=useState(""),[action,setAction]=useState<Action|null>(null);
 const [evidence,setEvidence]=useState<{quote:string;parent:string;kind:"intento"|"pago"}|null>(null);
 const sending=useRef(false),command=useRef<{path:string;body:string}|null>(null),formRef=useRef<HTMLFormElement>(null);const [deadlineLocked,setDeadlineLocked]=useState(false),[evidenceLocked,setEvidenceLocked]=useState(false);const locked=loading||busy||uncertain||deadlineLocked||evidenceLocked;
 async function load(){setLoading(true);setError("");try{const v=await quoteRead(base,isPaymentView);setData(v);onChange?.();}catch(e){setError(e instanceof Error?e.message:"No pudimos consultar los pagos.");}finally{setLoading(false);}}
 useEffect(()=>{void load();},[quote,internal,refresh]);
 function choose(a:Action){if(locked)return;setAction(a);setError("");setSuccess("");if(!["recibir","informar"].includes(a.type))setTimeout(()=>{formRef.current?.scrollIntoView({behavior:"smooth",block:"center"});formRef.current?.querySelector<HTMLInputElement>("input:not([type=hidden])")?.focus();},0);}
 async function receive(body:Record<string,unknown>){if(locked||sending.current)return;command.current={path:`${base}/recibir`,body:JSON.stringify({operacion:crypto.randomUUID(),...body})};await execute();}
 async function submit(e:FormEvent<HTMLFormElement>){e.preventDefault();if(locked||!action)return;const f=new FormData(e.currentTarget);const body:Record<string,unknown>={operacion:crypto.randomUUID(),motivo:f.get("motivo")};
  if(action.type==="devolver"&&action.payment?.destinoCobro)body.fondosDelPunto=f.get("fondos")==="PUNTO";
  if(action.type!=="descartar")body.importe=f.get("importe");
  if(["informar","recibir","devolver"].includes(action.type))body.referencia=f.get("referencia");
  if(action.intento)body.intento=action.intento;
  if(action.payment){body.pago=action.payment.codigoPublico;body.version=action.payment.version;}
  if(action.type==="recibir"||action.type==="devolver"){
   const raw=f.get("fecha");const when=new Date(typeof raw==="string"?raw:"");if(!Number.isFinite(when.getTime())||when.getTime()>Date.now()){setError("Indicá una fecha y hora válida, correspondiente a un movimiento ya realizado.");return;}
   body[action.type==="recibir"?"recibidoEn":"devueltoEn"]=when.toISOString();body.medio=action.medio??f.get("medio");body.verificado=f.get("verificado")==="on";
  }
  command.current={path:`${base}/${action.type}`,body:JSON.stringify(body)};await execute();
 }
 async function execute(){if(sending.current||!command.current)return;sending.current=true;setBusy(true);setError("");const c=command.current;
  try{const response=await secureMutation(c.path,c.body,"application/json"),v:unknown=await response.json();if(!isPaymentView(v)||v.cotizacion!==quote)throw new Error("No pudimos verificar el resultado guardado.");const received=c.path.endsWith("/recibir");setData(v);setUncertain(false);command.current=null;setAction(null);setSuccess(received?`Recepción registrada. Saldo pendiente: ${money(v.pendiente)}. El historial muestra cuánto se descontó y cuánto quedó disponible.`:"La operación quedó registrada. Los importes de abajo reflejan su resultado.");onChange?.();onSaved?.();}
  catch(e){setError(e instanceof Error?e.message:"No pudimos completar la operación.");if(e instanceof MutationError&&!e.uncertain){command.current=null;setUncertain(false);}else setUncertain(true);}finally{sending.current=false;setBusy(false);}
 }
 useEffect(()=>{onLockChange?.(locked);return()=>onLockChange?.(false);},[locked,onLockChange]);
 const permission=(p:string)=>internal&&data?.permisos.includes(p),hasAction=!!action,pendingTransfers=data?.intentos.filter(i=>i.estado==="PENDIENTE")??[];
 const transferHistory=internal?data?.intentos.filter(i=>i.estado!=="PENDIENTE")??[]:data?.intentos??[];
 return <section className={`payment-panel${compact?" payment-guided":""}`} aria-label="Pagos de la cotización"><header className="payment-heading"><div><span>{compact?"PAGOS DEL TRABAJO":"LA MONTAÑA · FINANZAS"}</span><h2>{title??(data?.estado==="CONFIRMADA"?"Pagos del pedido":internal?"Dinero y aplicación a la cotización":"Pagos de tu cotización")}</h2></div><button className="client-button secondary" disabled={locked} onClick={()=>void load()}>Actualizar pagos</button></header>
 {loading&&<p role="status">Consultando pagos…</p>}{error&&<p role="alert" className="client-warning">{error}</p>}{success&&<p role="status" className="client-success">{success}</p>}
 {data&&<>{data.checkoutDigital&&<MercadoPagoCheckout v={data} disabled={locked}/>} {!!data.operacionesDigitales?.length&&<details open={data.operacionesDigitales.some(o=>o.revision?.startsWith("Revisión manual por restauración"))||undefined}><summary data-action="history">Operaciones de Mercado Pago</summary>{data.operacionesDigitales.map(o=><p key={o.operacion} className={o.revision?.startsWith("Revisión manual por restauración")?"mp-revision":undefined}>{o.concepto} · {money(o.importe)} · {o.estado}{o.referencia&&" · "+o.referencia}{o.comision!=null&&" · Comisión "+money(o.comision)}{o.neto!=null&&" · Neto liquidado "+money(o.neto)}{o.revision&&" · "+o.revision}{(permission("REGISTRAR_COBRO")||permission("ACREDITAR_PAGO"))&&o.concepto!=="DEVOLUCION"&&["CREANDO","PENDIENTE","EN_REVISION"].includes(o.estado)&&<CancelarEnlace pedido={data.cotizacion} operacion={o.operacion} onChange={load}/>} {o.conciliable&&<ConciliarReembolso restaurada={o.revision?.startsWith("Revisión manual por restauración")} estado={o.estado} referencia={o.referencia} operacion={o.operacion} onChange={load}/>}</p>)}</details>}{internal&&pendingTransfers.length>0&&<section className="client-card" aria-label="Transferencias por verificar">
 <h3>Transferencias por verificar ({pendingTransfers.length})</h3>
 <p>Hay una transferencia informada. El saldo sigue pendiente hasta que confirmes la recepción en el banco o la billetera.</p>
 {pendingTransfers.map(i=><article key={i.codigoPublico} className="client-note">
  <strong>{money(i.importe)} informados</strong> · {date(i.fecha)} · {i.referencia}{i.cuentaDestino&&<p>Verificar en la cuenta autorizada · {i.cuentaDestino}</p>}
  <div className="client-actions">
   <button type="button" className="client-button secondary" disabled={locked} onClick={()=>setEvidence({quote:i.cotizacion,parent:i.codigoPublico,kind:"intento"})}>Consultar comprobante</button>
   {permission("ACREDITAR_PAGO")&&<><button type="button" className="client-button payment-confirm" disabled={locked} onClick={()=>choose({type:"recibir",intento:i.codigoPublico,medio:"TRANSFERENCIA"})}>Confirmar recepción</button><button type="button" className="client-button secondary" disabled={locked} onClick={()=>choose({type:"descartar",intento:i.codigoPublico})}>Rechazar aviso</button></>}
  </div>
  {evidence?.kind==="intento"&&evidence.parent===i.codigoPublico&&<PaymentEvidence key={`${evidence.quote}-${evidence.kind}-${evidence.parent}`} {...evidence} internal={internal} onClose={()=>setEvidence(null)} onLockChange={setEvidenceLocked}/>}
 </article>)}
</section>}
 {data.plazoPago&&<PaymentDeadlinePanel value={data.plazoPago} internal={internal} blocked={locked} onChange={()=>{void load();onSaved?.();}} onLockChange={setDeadlineLocked}/>}{compact?<><p>Trabajo COT-{data.numero} · {data.sucursal}</p><div className="payment-totals"><div><span>Total del trabajo</span><strong>{money(data.total)}</strong></div><div><span>Confirmado para este trabajo</span><strong>{money(data.aplicado)}</strong></div><div><span>Saldo total pendiente</span><strong>{money(data.pendiente)}</strong></div></div><p className="client-note">{advanceRequired?"Informá la transferencia que realizaste. La imprenta debe verificarla y aplicarla a este trabajo antes de habilitar el siguiente paso.":"Consultá los pagos de este trabajo. Informar una transferencia no acredita dinero: la imprenta debe verificarla y aplicarla al pedido."}</p><dl className="client-key-values"><div><dt>Anticipo del presupuesto / acreditado</dt><dd>{money(data.anticipoOfertado)} / {money(data.coberturaAnticipoOfertado)}</dd></div>{data.anticipoActual!==null&&data.anticipoActual!==data.anticipoOfertado&&<div><dt>Requisito actual / acreditado</dt><dd>{money(data.anticipoActual)} / {money(data.coberturaAnticipoActual??"0")}</dd></div>}</dl>{data.pedidoFinalizado&&<p className="client-warning">El pedido terminó y no exige nuevos pagos. Los importes registrados se conservan.</p>}{data.cotizacionSustituida&&<p className="client-warning">Este presupuesto fue reemplazado. Revisá el resumen actualizado antes de pagar.</p>}</>:<><p>COT-{data.numero} · {data.cliente} · {data.sucursal} · {data.estado}</p><div className="payment-totals"><div><span>Total cotizado</span><strong>{money(data.total)}</strong></div><div><span>Dinero aplicado</span><strong>{money(data.aplicado)}</strong></div><div className="payment-pending"><span>Importe pendiente</span><strong>{money(data.pendiente)}</strong></div></div>
 <p className="client-note">{internal?"Comprobá la recepción en tu banco o billetera y confirmá el importe. El sistema registra el cobro y lo descuenta del saldo según las condiciones del trabajo.":"Informar una transferencia no acredita dinero: la imprenta debe comprobar su recepción."}</p>
 {!data.pedidoFinalizado&&!data.cotizacionSustituida&&<details><summary data-action="list">Ver condiciones de pago y seña</summary><dl className="client-key-values"><div><dt>Anticipo de la oferta / cobertura admitida</dt><dd>{money(data.anticipoOfertado)} / {money(data.coberturaAnticipoOfertado)}</dd></div><div><dt>{data.estado==="CONFIRMADA"?"Anticipo al confirmar / cobertura admitida":"Anticipo según reglas actuales / cobertura admitida"}</dt><dd>{data.anticipoActual===null?"Configuración no disponible":`${money(data.anticipoActual)} / ${money(data.coberturaAnticipoActual??"0")}`}</dd></div></dl><p className="client-muted">La cobertura del anticipo cuenta sólo los medios admitidos por cada regla. El dinero recibido se conserva aunque la cotización venza. Las reglas de carga y producción se verifican por separado.</p></details>}{data.pedidoFinalizado&&<p className="client-warning">El pedido fue cancelado o rechazado y no exige nuevos pagos. El dinero registrado se conserva y no se devuelve automáticamente. El personal autorizado puede registrar su devolución o un cobro que se haya recibido tarde.</p>}
 {data.pedidoCerrado&&<p className="client-note">El pedido está cerrado. Un cobro tardío puede registrarse y devolverse como excedente. Las aplicaciones conciliadas se conservan; la corrección administrativa del cierre está <span className="client-construction">En construcción</span>.</p>}{data.cotizacionSustituida&&!data.pedidoFinalizado&&<p className="client-warning">Esta cotización tiene una versión posterior del trabajo. Consultá sus importes antes de pagar. El dinero recibido se conserva; su aplicación a la nueva oferta aceptada debe registrarla un interno autorizado.</p>}
</>}
 <div className="client-actions">{allowReport&&!internal&&data.puedeInformar&&Number(data.pendiente)>0&&!pendingTransfers.length&&<button className="client-button payment-confirm" disabled={locked} onClick={()=>choose({type:"informar"})}>Informar transferencia</button>}</div>
 {internal&&data.aceptada&&((data.mediosRecepcion.includes("EFECTIVO")&&permission("REGISTRAR_COBRO"))||(data.mediosRecepcion.includes("TRANSFERENCIA")&&permission("ACREDITAR_PAGO")))&&
 <details><summary data-action="new">Registrar un cobro manual</summary><div className="client-actions">
  {data.mediosRecepcion.includes("EFECTIVO")&&permission("REGISTRAR_COBRO")&&<button type="button" className="client-button secondary" disabled={locked} onClick={()=>choose({type:"recibir",medio:"EFECTIVO"})}>Registrar efectivo</button>}
  {data.mediosRecepcion.includes("TRANSFERENCIA")&&permission("ACREDITAR_PAGO")&&<button type="button" className="client-button secondary" disabled={locked} onClick={()=>choose({type:"recibir",medio:"TRANSFERENCIA"})}>Registrar transferencia sin aviso</button>}
 </div></details>}
 {action?.type==="recibir"&&<PaymentReceiptDialog key={`${quote}-${action.intento??""}-${action.medio}`} data={data} medio={action.medio??"TRANSFERENCIA"} intento={action.intento} locked={locked} busy={busy} uncertain={uncertain} error={error} onConfirm={body=>void receive(body)} onClose={()=>{if(!locked)setAction(null);}} onRecover={()=>void execute()}/>}
 {action?.type==="informar"&&<ClientTransferDialog data={data} onClose={()=>setAction(null)} onLockChange={setEvidenceLocked} onSaved={view=>{setData(view);setAction(null);onChange?.();onSaved?.();}}/>}
 {hasAction&&action&&action.type!=="recibir"&&action.type!=="informar"&&<form ref={formRef} className="client-form payment-form" onSubmit={e=>void submit(e)} key={`${action.type}-${action.payment?.codigoPublico??""}-${action.intento??""}-${action.medio??""}`}><h3>{names[action.type]}</h3><fieldset disabled={locked}>
 {action.payment&&<p>Pago {action.payment.referencia} · recibido {money(action.payment.importe)} · aplicado {money(action.payment.aplicado)} · devuelto {money(action.payment.devuelto)} · disponible {money(action.payment.disponible)}.</p>}
 {action.type==="aplicar"&&<p className="client-warning">Se aplicará a COT-{data.numero}, por {money(data.total)}; pendiente {money(data.pendiente)}. Si cubría una oferta anterior vencida o sustituida, la operación liberará esa aplicación y conservará su historia. El excedente queda disponible para devolución. Máximo aplicable ahora: {money(action.payment?.maximoAplicable??"0")}.</p>}
 {action.type==="devolver"&&<p className="client-warning">{data.pedidoCerrado?"Registrá sólo dinero ya devuelto que estuviera disponible como excedente; el importe aplicado al pedido cerrado se conserva.":"Registrá sólo dinero que ya devolviste. Primero se descuenta del disponible y luego de las aplicaciones; esto puede volver a bloquear aprobación, producción y entrega; no elimina el PDF ni bloquea su carga."}</p>}
 {action.type!=="descartar"&&<label>Importe en pesos<input name="importe" required inputMode="decimal" pattern="[0-9]+([.][0-9]{1,2})?" maxLength={20} placeholder="Ingresá el importe; decimales con punto"/></label>}
 {action.type==="devolver"&&action.payment?.destinoCobro&&<label>Quién entregó los fondos<select name="fondos" required defaultValue=""><option value="" disabled>Seleccionar</option><option value="PUNTO">El punto de entrega</option><option value="SUCURSAL">La sucursal</option></select></label>}
 {action.type==="devolver"&&<label>Medio de devolución<select name="medio" required defaultValue=""><option value="" disabled>Seleccioná el medio</option><option value="EFECTIVO">Efectivo</option><option value="TRANSFERENCIA">Transferencia</option></select></label>}
 {action.type==="devolver"&&<label>{action.medio==="EFECTIVO"?"Número de recibo único en la sucursal":"Referencia única: banco, cuenta y movimiento"}<input name="referencia" required maxLength={160}/></label>}
 {action.type==="devolver"&&<label>Fecha y hora del movimiento (hora de tu dispositivo)<input name="fecha" type="datetime-local" required/></label>}
 <label>Motivo / detalle<textarea name="motivo" required maxLength={300}/></label>
 {action.type==="devolver"&&<label className="client-check"><input name="verificado" type="checkbox" required/>Verifiqué que esta devolución ya fue realizada al cliente.</label>}
 <div className="client-actions"><button className="client-button payment-confirm">{busy?"Registrando…":names[action.type]}</button><button type="button" className="client-button secondary" onClick={()=>setAction(null)}>Volver sin registrar</button></div></fieldset></form>}
 <details className="payment-history-details"><summary data-action="list">Transferencias informadas, comprobantes y detalle de pagos</summary><section className="client-card"><h3>Transferencias informadas</h3>{!transferHistory.length?<p>No hay avisos para mostrar en este historial.</p>:<div className="client-table-wrap"><table className="client-table"><thead><tr><th>Referencia informada</th><th>Importe declarado</th><th>Estado</th><th>Acciones</th></tr></thead><tbody>{transferHistory.map(i=><tr key={i.codigoPublico}><td>{i.referencia}<small>{date(i.fecha)}</small></td><td>{money(i.importe)}</td><td>{i.estado==="PENDIENTE"?"Pendiente de verificar":i.estado==="ACREDITADO"?"Dinero verificado":"Descartada"}</td><td><button className="client-button secondary" disabled={locked} onClick={()=>setEvidence({quote:i.cotizacion,parent:i.codigoPublico,kind:"intento"})}>Comprobantes</button>{i.estado==="PENDIENTE"&&<div className="client-actions">{permission("ACREDITAR_PAGO")&&<button className="client-button payment-confirm" disabled={locked} onClick={()=>choose({type:"recibir",intento:i.codigoPublico,medio:"TRANSFERENCIA"})}>Verificar recepción</button>}{(!internal||permission("ACREDITAR_PAGO"))&&<button className="client-button secondary" disabled={locked} onClick={()=>choose({type:"descartar",intento:i.codigoPublico})}>{internal?"Rechazar informe":"Retirar aviso"}</button>}</div>}</td></tr>)}</tbody></table></div>}<p className="client-muted">Los comprobantes conservan su vínculo al informe después de registrar el pago.</p></section>
 <section><h3>Dinero recibido y conservado</h3>{!data.pagos.length?<p>No hay pagos recibidos en esta cotización o sus predecesoras dentro de tu acceso.</p>:data.pagos.map(p=><article className="client-card" key={p.codigoPublico}><h4>{nombreMedio(p.medio)} · {money(p.importe)}</h4><p>{p.referencia} · {date(p.recibidoEn)}</p><p>Origen COT-{p.numeroOrigen} · {p.sucursal}</p>{p.destinoCobro&&<p>Dinero recibido en {p.destinoCobro.nombre}</p>}<dl className="client-key-values"><div><dt>Aplicado actualmente</dt><dd>{money(p.aplicado)}</dd></div><div><dt>Devuelto</dt><dd>{money(p.devuelto)}</dd></div><div><dt>Disponible sin aplicar</dt><dd>{money(p.disponible)}</dd></div></dl><div className="client-actions"><button className="client-button secondary" disabled={locked} onClick={()=>setEvidence({quote:p.cotizacionOrigen,parent:p.codigoPublico,kind:"pago"})}>Comprobantes de este pago</button>{p.puedeAplicar&&<button className="client-button" disabled={locked} onClick={()=>choose({type:"aplicar",payment:p})}>Aplicar este pago</button>}{p.puedeDevolver&&<button className="client-button secondary" disabled={locked} onClick={()=>choose({type:"devolver",payment:p})}>Registrar devolución realizada</button>}</div>{p.puedeOrdenarDevolucion&&Number(p.saldoReembolsable)>0&&<MercadoPagoDevolver p={p} disabled={locked} onChange={load}/>}<details><summary data-action="history">Historial de aplicaciones y devoluciones</summary>{!p.aplicaciones.length&&!p.devoluciones.length&&<p>Todavía no tiene aplicaciones ni devoluciones.</p>}{p.aplicaciones.map((v,i)=><p key={`a${i}`}>COT-{v.numero}: se aplicaron {money(v.importe)}; conserva {money(v.vigente)}. {v.fecha?date(v.fecha):"Fecha efectiva pendiente"} · {v.motivo}</p>)}{p.devoluciones.map(v=><p key={v.codigoPublico}>Devuelto {money(v.importe)} · {v.medio} · {v.referencia}. {v.fecha?date(v.fecha):"Fecha efectiva pendiente"} · {v.motivo}</p>)}</details></article>)}</section>
 {!!data.relacionadas.length&&<section className="client-card"><h3>Cotizaciones del mismo trabajo</h3><p>Para recuperar un pago después del vencimiento o una corrección, el cliente debe aceptar la nueva oferta. Abrí su detalle para aplicar el dinero allí.</p>{data.relacionadas.map(q=><p key={q.codigoPublico}><a href={`/${internal?"operacion":"cliente"}/cotizaciones/${q.codigoPublico}${internal?"/pagos":""}`} data-action="view">COT-{q.numero}</a> · {money(q.total)} · {q.estado} · {q.aceptada?"Aceptada":"Sin aceptar"} · {q.sucursal}</p>)}</section>}
 {evidence&&(!internal||!pendingTransfers.some(i=>i.codigoPublico===evidence.parent)||evidence.kind!=="intento")&&<PaymentEvidence key={`${evidence.quote}-${evidence.kind}-${evidence.parent}`} {...evidence} internal={internal} onClose={()=>setEvidence(null)} onLockChange={setEvidenceLocked}/>}
 </details><details className="payment-audit"><summary data-action="history">Historial de movimientos · {data.historial.length} registros</summary>{data.historial.length?<ol>{data.historial.map((e,i)=><li key={`${e.fecha}-${i}`}><strong>{financialEventLabels[e.tipo]??e.tipo}{e.importe?` · ${money(e.importe)}`:""}</strong><p>{date(e.fecha)} · {e.actor}{internal?` · ${e.rol==="ADMIN_ADMIN"?"Administrador":e.rol==="EMPLEADO"?"Empleado":e.rol==="PASARELA"?"Pasarela":"Cliente"}`:""}</p>{e.medio&&<p>{nombreMedio(e.medio)}{e.referencia?` · ${e.referencia}`:""}</p>}{e.movimientoEn&&<p>Fecha del movimiento: {date(e.movimientoEn)}</p>}<p>{e.motivo}</p></li>)}</ol>:<p>No hay movimientos registrados.</p>}</details></>}
 {uncertain&&<div role="alert" className="client-warning"><p>No pudimos confirmar la respuesta. Conservamos la misma operación para recuperarla sin duplicar el dinero.</p><button className="client-button" disabled={busy} onClick={()=>void execute()}>Recuperar operación financiera</button></div>}
 </section>;
}
