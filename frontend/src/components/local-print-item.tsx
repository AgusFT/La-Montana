"use client";
import {useRef,useState} from 'react';
import {secureMutation,MutationError} from '@/lib/secure-mutation';
import {localPrintLabels,type LocalPrintState} from '@/lib/local-print';
export function LocalPrintItem({base,version,canProduce,disabled,job,onSaved}:{base:string;version:number;canProduce:boolean;disabled:boolean;job:{codigoPublico:string;modo?:string;estado:string;envio?:LocalPrintState|null};onSaved:()=>void}){
 const [busy,setBusy]=useState(false),[uncertain,setUncertain]=useState(false),[error,setError]=useState(''),[reason,setReason]=useState(''),[result,setResult]=useState('COMPLETAR');
 const pending=useRef<{path:string;body:string}|null>(null),running=useRef(false);
 const state=job?.modo==='LOCAL'?job.envio:null,active=job?.modo==='LOCAL'&&job.estado==='IMPRIMIENDO';
 async function send(kind?:'cancelar'|'verificar'){
  if(running.current||!kind&&!pending.current||kind&&(disabled||uncertain))return;
  if(kind){const common={operacion:crypto.randomUUID(),version};pending.current={path:`${base}/trabajos/${job.codigoPublico}/${kind==='cancelar'?'estado':'confirmar-resultado-local'}`,body:JSON.stringify({...common,accion:kind==='cancelar'?'CANCELAR':result,motivo:kind==='cancelar'?'Cancelación solicitada desde producción.':reason,confirmacionManual:true})};}
  if(!pending.current)return;running.current=true;setBusy(true);setError('');
  try{await secureMutation(pending.current.path,pending.current.body,'application/json');pending.current=null;setUncertain(false);onSaved();}
  catch(e){setError(e instanceof Error?e.message:'No pudimos confirmar la operación.');if(e instanceof MutationError&&!e.uncertain){pending.current=null;setUncertain(false);}else setUncertain(true);}
  finally{running.current=false;setBusy(false);}
 }
 return <div className="client-note" aria-label="Impresión local">{state&&<><strong>{localPrintLabels[state.estado]??state.estado}</strong><p>{state.detalle}</p>{state.idNativo!=null&&<p>Trabajo en la cola: {state.idNativo}</p>}{state.evidencia==='COLA'&&<p>La cola informó el fin. Revisá las hojas antes de aprobar calidad.</p>}{state.evidencia==='IMPRESORA'&&<p>El dispositivo confirmó el fin. El control de calidad continúa pendiente.</p>}</>}
 {active&&canProduce&&<><button className="client-button secondary" disabled={busy||uncertain||disabled||state?.estado==='CANCELACION_SOLICITADA'} onClick={()=>void send('cancelar')}>Solicitar cancelación</button><p>Cancelar puede detener las páginas pendientes; algunas podrían haber salido. No se devuelve papel automáticamente.</p>{state&&['DESCONOCIDO','ATENCION','CANCELACION_SOLICITADA'].includes(state.estado)&&<details><summary data-action="list">Verifiqué el resultado personalmente</summary><p>Antes de cerrar este trabajo, comprobá las hojas y que no siga activo en la cola. Una reimpresión posterior será un envío nuevo.</p><label>Resultado<select value={result} onChange={e=>setResult(e.target.value)}><option value="COMPLETAR">Impresión terminada</option><option value="ERROR">Error de impresión</option><option value="CANCELAR">Cancelado</option></select></label><label>Qué verificaste<textarea value={reason} maxLength={500} onChange={e=>setReason(e.target.value)}/></label><button className="client-button" disabled={busy||uncertain||disabled||!reason.trim()} onClick={()=>void send('verificar')}>Registrar verificación manual</button></details>}</>}
 {error&&<p role="alert">{error}</p>}{uncertain&&<><p>No se confirmó la respuesta. Recuperá la misma operación; no vuelvas a enviar el documento.</p><button className="client-button" disabled={busy} onClick={()=>void send()}>Recuperar operación</button></>}</div>;
}
