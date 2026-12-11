"use client";
import {useEffect,useRef,useState} from 'react';
import {quoteRead} from '@/lib/quote-types';
import {secureMutation,MutationError} from '@/lib/secure-mutation';
import {isLocalPanel,type LocalPanel} from '@/lib/local-print';
export function LocalPrinterConnections(){
 const [data,setData]=useState<LocalPanel|null>(null),[error,setError]=useState(''),[busy,setBusy]=useState(false),[uncertain,setUncertain]=useState(false);
 const pending=useRef<{path:string;body:string}|null>(null),running=useRef(false);
 async function load(){try{setData(await quoteRead('/api/operacion/impresoras/conexiones-locales',isLocalPanel));}catch(e){setError(e instanceof Error?e.message:'No pudimos consultar las conexiones.');}}
 useEffect(()=>{void load();},[]);
 async function save(id?:string,queue?:string,enabled?:boolean){
  if(running.current)return;
  if(id&&queue&&!uncertain)pending.current={path:`/api/operacion/impresoras/${id}/conexion-local`,body:JSON.stringify({operacion:crypto.randomUUID(),version:data?.conexiones.find(c=>c.impresora===id)?.version??0,cola:queue,habilitada:enabled})};
  if(!pending.current)return;running.current=true;setBusy(true);setError('');
  try{await secureMutation(pending.current.path,pending.current.body,'application/json');pending.current=null;setUncertain(false);await load();}
  catch(e){setError(e instanceof Error?e.message:'No pudimos guardar la asociación.');if(e instanceof MutationError&&!e.uncertain){pending.current=null;setUncertain(false);}else setUncertain(true);}
  finally{running.current=false;setBusy(false);}
 }
 return <section className="client-card" aria-label="Conexiones de impresión local"><h2>Envío a impresoras de esta instalación</h2><p>{data?.mensaje??'Consultando conexiones…'}</p><p>El propietario puede agregar la impresora desde Configuración → Impresoras en la PC instalada. Asociar una cola no imprime una página de prueba ni cambia la impresora predeterminada. El papel disponible se registra por separado.</p>{error&&<p role="alert">{error}</p>}{uncertain&&<button className="client-button" disabled={busy} onClick={()=>void save()}>Recuperar la misma asociación</button>}
 {data?.impresoras.filter(p=>!p.retirada).map(p=>{const c=data.conexiones.find(c=>c.impresora===p.codigoPublico);return <form key={`${p.codigoPublico}-${c?.version??0}`} onSubmit={e=>{e.preventDefault();const f=new FormData(e.currentTarget);void save(p.codigoPublico,String(f.get('cola')),f.get('habilitada')==='on');}}><h3>{p.nombre}</h3><p>{c?`${c.cola} · ${c.habilitada?'Habilitada para envío':'Sin envío habilitado en esta instalación'}`:'Sin cola asociada'}</p>{c&&<p>{c.capacidades.color?'Color y blanco y negro':'Blanco y negro'} · {c.capacidades.duplex?'Dúplex disponible':'Sin dúplex automático'} · hasta {c.capacidades.copias} copias por trabajo</p>}{data.puedeGestionar&&<fieldset disabled={busy||uncertain||!data.disponible}><label>Cola del sistema<select name="cola" defaultValue={c?.cola??''} required><option value="">Elegí el destino</option>{c&&!data.colas.some(q=>q.cola===c.cola)&&<option value={c.cola}>{c.cola} (no detectada)</option>}{data.colas.map(q=><option key={q.cola} value={q.cola}>{q.nombre}</option>)}</select></label><label><input type="checkbox" name="habilitada" defaultChecked={c?.habilitada??false}/> Habilitar el envío local a esta cola</label><button className="client-button" type="submit">Guardar asociación</button></fieldset>}</form>;})}<button className="client-button secondary" disabled={busy||uncertain} onClick={()=>void load()}>Actualizar colas y conexiones</button></section>;
}
