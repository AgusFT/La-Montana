"use client";
import {useEffect,useRef,useState} from "react";
import {money,date} from "@/lib/quote-types";
import {financeRead,useFinanceCommand} from "./point-finance";

type Entry={codigo:string;clase:"RENDICION"|"TRANSFERENCIA"|"REGISTRO";tipo:string;medio:string;importe:string;
 estado:"PENDIENTE"|"CONFIRMADO"|"RECHAZADO";fecha:string;origen:string;referencia:string;responsable:string;
 verificador:string|null;cotizacion:string|null;pedido:number|null;adjunto:boolean;puedeValidar:boolean;detalle:string};
type Ledger={movimientos:Entry[];total:number;pagina:number;pendientes:number};
const tabs={INGRESOS:"Ingresos",EGRESOS:"Egresos",MOVIMIENTOS:"Movimientos",VALIDACIONES:"Validaciones"} as const;
type Tab=keyof typeof tabs;
const labels:Record<string,string>={RENDICION_PUNTO:"Rendición de punto",TRANSFERENCIA_INFORMADA:"Transferencia informada",COBRO:"Cobro de pedido",DEVOLUCION:"Devolución",PAGO_PROVEEDOR:"Pago a proveedor",PAGO_EMPLEADO:"Pago a empleado",PAGO_PUNTO_ENTREGA:"Pago por servicios del punto",RENDICION:"Rendición a administración"};
const status={PENDIENTE:"Pendiente de validación",CONFIRMADO:"Confirmado",RECHAZADO:"Rechazado"};

export function BranchCashLedger({branch,desde,hasta,blocked,onSaved}:{branch:string;desde:string;hasta:string;blocked:boolean;onSaved:()=>void}){
 const [tab,T]=useState<Tab>("INGRESOS"),[page,P]=useState(0),[revision,R]=useState(0);
 const [view,V]=useState<Ledger|null>(null),[loading,L]=useState(false),[error,E]=useState(""),[message,M]=useState("");
 const [selected,S]=useState<Entry|null>(null),[checked,C]=useState(false),[reject,J]=useState(false),[reason,Q]=useState("");
 const [proof,F]=useState(""),[proofLoading,FL]=useState(false);
 const proofVersion=useRef(0),dialog=useRef<HTMLDialogElement>(null);
 const cmd=useFinanceCommand(()=>{S(null);M("Validación guardada. El ingreso ya tiene su estado actualizado.");R(v=>v+1);onSaved();});
 const base=`/api/operacion/sucursales/${branch}/caja`;
 const locked=blocked||cmd.locked;
 useEffect(()=>{let live=true;L(true);V(null);E("");
 const query=new URLSearchParams({vista:tab,desde,hasta,pagina:String(page)});
 financeRead<Ledger>(`${base}/movimientos?${query}`).then(v=>{if(live){if(!v.movimientos.length&&page>0)P(0);else V(v);}})
 .catch(e=>live&&E(e.message)).finally(()=>live&&L(false));return()=>{live=false;};},[base,desde,hasta,tab,page,revision]);
 useEffect(()=>{if(selected)dialog.current?.showModal();else dialog.current?.close();},[selected]);
 useEffect(()=>{F("");FL(false);return()=>{proofVersion.current++;};},[selected?.codigo]);
 useEffect(()=>()=>{if(proof)URL.revokeObjectURL(proof);},[proof]);
 function choose(entry:Entry){S(entry);C(false);J(false);Q("");E("");M("");}
 async function loadProof(entry:Entry){
  const version=++proofVersion.current;FL(true);E("");
  try{
   const data=await financeRead<{tipo:string;archivo:string}>(`${base}/validaciones/${entry.clase}/${entry.codigo}/comprobante`);
   if(!["application/pdf","image/jpeg","image/png"].includes(data.tipo))throw Error("Formato de comprobante no disponible.");
   const bytes=Uint8Array.from(atob(data.archivo),c=>c.charCodeAt(0));
   if(bytes.length>2097152)throw Error("El comprobante supera el tamaño admitido.");
   if(version===proofVersion.current)F(URL.createObjectURL(new Blob([bytes],{type:data.tipo})));
  }catch(e){if(version===proofVersion.current)E(e instanceof Error?e.message:"No se pudo abrir el comprobante.");}
  finally{if(version===proofVersion.current)FL(false);}
 }
 return <section className="cash-unified" aria-label="Ingresos, egresos y validaciones">
  <nav className="cash-actions" aria-label="Secciones de Caja">{(Object.keys(tabs) as Tab[]).map(key=><button key={key} type="button" aria-pressed={tab===key} className={tab===key?"admin-button":"admin-button secondary"} disabled={locked||loading} onClick={()=>{T(key);P(0);}}>{tabs[key]}{key==="VALIDACIONES"&&view?` (${view.pendientes})`:""}</button>)}
   <button type="button" className="admin-button secondary" disabled={locked||loading} onClick={()=>R(v=>v+1)}>Actualizar movimientos</button></nav>
  <p className="cash-ledger-hint">{tab==="VALIDACIONES"?"Ingresos pendientes de cualquier fecha. Revisá la cuenta en Mercado Pago o en el banco, o contá el efectivo, antes de confirmar.":"Los avisos pendientes y rechazados se muestran para seguimiento. Los saldos incluyen únicamente dinero confirmado."}</p>
  {message&&<p className="client-success" role="status">{message}</p>}
  {!selected&&error&&<p className="admin-warning" role="alert">{error}</p>}
  {loading&&<p role="status">Consultando movimientos…</p>}
  {view&&<><div className="client-table-wrap"><table className="client-table cash-table"><thead><tr><th>Fecha</th><th>Movimiento</th><th>Origen / destinatario</th><th>Medio</th><th>Importe</th><th>Referencia</th><th>Estado</th><th>Detalle</th></tr></thead>
  <tbody>{view.movimientos.map(row=><tr key={row.clase+row.codigo}>
   <td>{date(row.fecha)}</td><td>{labels[row.tipo]??row.tipo}{row.pedido&&<small>PED-{row.pedido}</small>}</td><td>{row.origen}</td><td>{row.medio==="EFECTIVO"?"Efectivo":"Transferencia"}</td>
   <td className={row.importe.startsWith("-")?"cash-negative":"cash-positive"}>{money(row.importe)}</td><td>{row.referencia||"—"}</td>
   <td><span className={`cash-status cash-status-${row.estado.toLowerCase()}`}>{status[row.estado]}</span></td>
   <td><button className="admin-button secondary" type="button" disabled={locked} onClick={()=>choose(row)}>{row.puedeValidar?"Revisar y validar":"Ver detalle"}</button></td>
  </tr>)}</tbody></table>{!view.movimientos.length&&<p className="admin-empty">{tab==="VALIDACIONES"?"Todo al día. No hay ingresos pendientes de validación.":"No hay movimientos para este período."}</p>}</div>
  {view.total>25&&<div className="cash-actions"><button className="admin-button secondary" disabled={locked||page===0} onClick={()=>P(page-1)}>Anteriores</button><span>Página {page+1} de {Math.ceil(view.total/25)}</span><button className="admin-button secondary" disabled={locked||(page+1)*25>=view.total} onClick={()=>P(page+1)}>Siguientes</button></div>}</>}
  <dialog ref={dialog} className="cash-validation-dialog" onCancel={e=>{e.preventDefault();if(!locked)S(null);}}>
   {selected&&<><h3>{labels[selected.tipo]??selected.tipo} · {selected.origen}</h3><strong className="cash-validation-amount">{money(selected.importe)}</strong>
    <p><span className={`cash-status cash-status-${selected.estado.toLowerCase()}`}>{status[selected.estado]}</span></p>
    <dl className="cash-validation-details"><div><dt>Fecha</dt><dd>{date(selected.fecha)}</dd></div><div><dt>Medio</dt><dd>{selected.medio==="EFECTIVO"?"Efectivo":"Transferencia"}</dd></div>
     {selected.pedido&&<div><dt>Pedido</dt><dd>PED-{selected.pedido}</dd></div>}<div><dt>Referencia</dt><dd>{selected.referencia||"Sin referencia"}</dd></div>
     <div><dt>Informó</dt><dd>{selected.responsable}</dd></div>{selected.verificador&&<div><dt>{selected.estado==="RECHAZADO"?"Revisó":"Confirmó recepción"}</dt><dd>{selected.verificador}</dd></div>}
     {selected.detalle&&<div><dt>Observación</dt><dd>{selected.detalle}</dd></div>}</dl>
    {selected.adjunto?(proof?<a className="admin-button secondary" href={proof} target="_blank" rel="noopener noreferrer" data-action="view">Abrir comprobante</a>:<button className="admin-button secondary" disabled={locked||proofLoading} onClick={()=>void loadProof(selected)}>{proofLoading?"Abriendo…":"Ver comprobante"}</button>):<p>Sin comprobante adjunto.</p>}
    {selected.estado==="PENDIENTE"&&<p>El comprobante informa el envío. Corroborá la recepción del dinero antes de confirmarla.</p>}
    {selected.puedeValidar?<form className="client-form cash-validation-form" onSubmit={e=>{e.preventDefault();if(!checked||reject&&!reason.trim())return;cmd.send(`${base}/validaciones/${selected.clase}/${selected.codigo}`,{corroborado:checked,accion:reject?"RECHAZAR":"CONFIRMAR",motivo:reason.trim()||null});}}>
     <fieldset disabled={locked}><label className="client-check"><input type="checkbox" checked={checked} onChange={e=>C(e.target.checked)} required/>Revisé este ingreso en la cuenta de destino o conté el efectivo recibido.</label>
      <label>Decisión<select value={reject?"RECHAZAR":"CONFIRMAR"} onChange={e=>J(e.target.value==="RECHAZAR")}><option value="CONFIRMAR">Sí, recibí el dinero</option><option value="RECHAZAR">No se recibió / rechazar aviso</option></select></label>
      {reject&&<label>Motivo del rechazo<textarea value={reason} onChange={e=>Q(e.target.value)} required maxLength={300}/></label>}
      <button className="admin-button" disabled={!checked||reject&&!reason.trim()}>{reject?"Registrar rechazo":"Confirmar dinero recibido"}</button>
     </fieldset></form>:selected.estado==="PENDIENTE"&&<p>Tu cuenta puede consultar el aviso. La validación requiere permiso de recepción; una rendición debe revisarla otra persona distinta de quien la informó.</p>}
    {error&&<p role="alert" className="admin-warning">{error}</p>}{cmd.feedback}
    <button type="button" className="admin-button secondary" disabled={locked} onClick={()=>S(null)}>Cerrar</button>
   </>}
  </dialog>
 </section>;
}
