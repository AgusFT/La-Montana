'use client';
import {useEffect,useRef,useState,type FormEvent} from 'react';
import {money,date} from '@/lib/quote-types';
import {financeRead,proofData,useFinanceCommand,type Remittance} from './point-finance';
import '@/app/point-finance-admin.css';

type Branch={codigoPublico:string;nombre:string};
type Point={punto:string;nombre:string;recibido:string;directa:string;confirmado:string;reservado:string;pendiente:string;servicios:string};
type Instruction={cuenta:string;punto:string;sucursal:string|null;uso:string;medio:string;habilitada:boolean;instrucciones:string;verifica_punto:boolean;verifica_admin:boolean};
type Entry=Remittance&{tipo:string;pedido:number|null;responsable:string;verificador:string|null;cotizacion:string|null;destino:string};
const amountColumns={recibido:'Fondos recibidos',directa:'Directo a sucursal',confirmado:'Rendido',reservado:'En confirmación',pendiente:'Pendiente acumulado',servicios:'Pagos por servicios'} as const;
function QueryFilters({points,branches,search}:{points:Point[];branches:Branch[];search:(query:string)=>void}){
 const [range,setRange]=useState('historial');
 function submit(e:FormEvent<HTMLFormElement>){e.preventDefault();const params=new URLSearchParams(),f=new FormData(e.currentTarget);
  for(const [k,v] of f)if(typeof v==='string'&&v)params.set(k,v);
  if(range!=='personalizado'&&range!=='historial'){
   const hoy=new Intl.DateTimeFormat('sv-SE',{timeZone:'America/Argentina/Buenos_Aires'}).format(new Date());const from=new Date(hoy+'T12:00:00Z');
   if(range==='semana')from.setUTCDate(from.getUTCDate()-(from.getUTCDay()+6)%7);
   if(range==='mes')from.setUTCDate(1);
   if(range==='año')from.setUTCMonth(0,1);
   params.set('desde',from.toISOString().slice(0,10));params.set('hasta',hoy);
  }
  search(params.toString());
 }
 return <form className="finance-filters" onSubmit={submit}><label>Período<select value={range} onChange={e=>setRange(e.target.value)}>{['historial','hoy','semana','mes','año','personalizado'].map(v=><option key={v}>{v}</option>)}</select></label>
 {range==='personalizado'&&<><label>Desde<input type="date" name="desde"/></label><label>Hasta<input type="date" name="hasta"/></label></>}
 <label>Punto<select name="punto"><option value="">Todos</option>{points.map(p=><option key={p.punto} value={p.punto}>{p.nombre}</option>)}</select></label>
 <label>Sucursal<select name="sucursal"><option value="">Todas</option>{branches.map(b=><option key={b.codigoPublico} value={b.codigoPublico}>{b.nombre}</option>)}</select></label>
 {Object.entries({medio:['EFECTIVO','TRANSFERENCIA'],destino:['PUNTO_ENTREGA','SUCURSAL_ORIGEN','SUCURSAL'],estado:['ACREDITADO','PENDIENTE','CONFIRMADA','RECHAZADA','DEVUELTO','PAGADO','DESCARTADO']}).map(([key,values])=><label key={key}>{key}<select name={key}><option value="">Todos</option>{values.map(v=><option key={v}>{v}</option>)}</select></label>)}
 <label>Responsable<input name="responsable"/></label><button className="admin-button">Consultar</button></form>;
}
export function RemittanceInbox({branch}:{branch:string}){
 const [rows,S]=useState<Remittance[]>([]),[revision,R]=useState(0),[error,E]=useState('');
 const cmd=useFinanceCommand(()=>R(v=>v+1));
 useEffect(()=>{let live=true;E('');financeRead<Remittance[]>(`/api/operacion/sucursales/${branch}/rendiciones-puntos`).then(v=>live&&S(v)).catch(e=>live&&E(e.message));return()=>{live=false;};},[branch,revision]);
 return <section className="finance-operations"><div className="finance-heading"><div><h3>Rendiciones pendientes de recepción</h3><p>Confirmá el dinero cuando llegue a esta sucursal.</p></div><button className="admin-button secondary" onClick={()=>R(v=>v+1)}>Actualizar bandeja</button></div>{cmd.feedback}{error&&<p role="alert" className="admin-warning">{error}</p>}{!error&&!rows.length&&<p className="finance-hint">No hay rendiciones en espera.</p>}
 {rows.map(r=><form className="finance-inbox-row" key={r.codigo} onSubmit={e=>{e.preventDefault();const f=new FormData(e.currentTarget);const decision=(e.nativeEvent as SubmitEvent).submitter as HTMLButtonElement;
 if(decision.value==='RECHAZADA'&&!String(f.get('motivo')).trim()){E('Ingresá el motivo del rechazo.');return;}
 cmd.send(`/api/operacion/sucursales/${branch}/rendiciones-puntos/${r.codigo}`,{estado:decision.value,motivo:f.get('motivo')});}}>
 <strong>{r.nombre} · {money(r.importe)} · {r.medio}</strong><p>{date(r.fecha)} · {r.destinatario} · {r.referencia||r.receptor} {r.observacion}</p>
 {r.adjunto&&<a href={`/api/operacion/sucursales/${branch}/rendiciones-puntos/${r.codigo}/comprobante`} data-action="download">Descargar comprobante</a>}
 <label>Motivo del rechazo<input name="motivo" maxLength={300}/></label><div className="finance-actions"><button className="admin-button" disabled={cmd.locked} value="CONFIRMADA">Confirmar dinero recibido</button><button className="admin-button secondary" disabled={cmd.locked} value="RECHAZADA">Rechazar</button></div></form>)}</section>;
}
export function PointPaymentSettings({point,branches}:{point:{punto:string;nombre:string};branches:Branch[]}){
 const [rows,S]=useState<Instruction[]>([]),[revision,R]=useState(0),[error,E]=useState(''),[ready,loaded]=useState(false);
 const [use,U]=useState('COBRO_PUNTO'),[branch,B]=useState(branches[0]?.codigoPublico??''),[method,M]=useState('TRANSFERENCIA');
 const own=use==='COBRO_PUNTO',medium=use==='RENDICION'?method:'TRANSFERENCIA';
 const active=rows.find(i=>i.uso===use&&i.punto===point.punto&&i.sucursal===(own?null:branch)&&i.medio===medium);
 const [instructions,I]=useState(''),[enabled,H]=useState(false),[verifyPoint,V]=useState(false),[verifyAdmin,A]=useState(false),[saved,Saved]=useState('');
 const action=useRef<'save'|'remove'>('save');
 const cmd=useFinanceCommand(()=>{Saved(action.current==='remove'?'Opción quitada. Ya no está disponible para esta operación.':'Autorización guardada correctamente.');R(v=>v+1);});
 useEffect(()=>{let live=true;loaded(false);financeRead<Instruction[]>('/api/admin/finanzas-puntos/configuracion').then(v=>{if(live){S(v);loaded(true);E('');}}).catch(e=>live&&E(e.message));return()=>{live=false;};},[revision]);
 useEffect(()=>{I(active?.instrucciones??'');H(active?.habilitada??false);V(active?.verifica_punto??false);A(active?.verifica_admin??false);},[point.punto,use,branch,medium,active?.cuenta]);
 function save(){if(enabled&&use!=='RENDICION'&&!verifyPoint&&!verifyAdmin)return;action.current='save';cmd.send('/api/admin/finanzas-puntos/configuracion',{anterior:active?.cuenta??null,punto:point.punto,sucursal:own?null:branch,uso:use,medio:medium,instrucciones:instructions.trim(),habilitada:enabled,verificaPunto:enabled&&own&&verifyPoint,verificaAdmin:enabled&&use!=='RENDICION'&&verifyAdmin});}
 function remove(){if(!active)return;action.current='remove';cmd.send('/api/admin/finanzas-puntos/configuracion',{anterior:active.cuenta,punto:point.punto,sucursal:own?null:branch,uso:use,medio:medium,instrucciones:'',habilitada:false,verificaPunto:false,verificaAdmin:false});}
 return <details className="point-payment-settings"><summary data-action="list">Medios de cobro y rendiciones · {point.nombre}</summary><p className="finance-hint">El efectivo se recibe en el mostrador. Para ofrecer transferencia, autorizá la cuenta del punto o de la sucursal que produce el pedido. Podés habilitar ambas.</p><div className="finance-agreements">{rows.filter(i=>i.punto===point.punto&&i.habilitada).map(i=><span key={i.cuenta} className="finance-badge">{i.uso==='COBRO_PUNTO'?'Transferencia al punto':i.uso==='COBRO_ORIGEN'?'Transferencia a sucursal':'Rendición'} · {i.sucursal?branches.find(b=>b.codigoPublico===i.sucursal)?.nombre??'Sucursal':i.medio}</span>)}</div><form className="finance-form" onSubmit={e=>{e.preventDefault();Saved('');save();}}>
 <label>Operación<select disabled={cmd.locked||!ready} value={use} onChange={e=>{U(e.target.value);Saved('');}}><option value="COBRO_PUNTO">Transferencia al punto</option><option value="COBRO_ORIGEN">Transferencia a sucursal de origen</option><option value="RENDICION">Rendición a la imprenta</option></select></label>
 {!own&&<label>Sucursal<select disabled={cmd.locked||!ready} value={branch} onChange={e=>{B(e.target.value);Saved('');}}>{branches.map(b=><option key={b.codigoPublico} value={b.codigoPublico}>{b.nombre}</option>)}</select></label>}
 {use==='RENDICION'&&<label>Medio<select disabled={cmd.locked||!ready} value={method} onChange={e=>{M(e.target.value);Saved('');}}><option>TRANSFERENCIA</option><option>EFECTIVO</option></select></label>}
 <fieldset className="finance-config-fields" disabled={cmd.locked||!ready}><label className="finance-wide">{medium==='EFECTIVO'?'Instrucciones para entregar el efectivo':'Instrucciones de recepción (CBU, alias y titular del destinatario)'}<input name="instrucciones" required={enabled&&medium==='TRANSFERENCIA'} value={instructions} onChange={e=>{I(e.target.value);Saved('');}} maxLength={500}/></label>
 <label className="finance-check"><input name="habilitada" type="checkbox" checked={enabled} onChange={e=>{H(e.target.checked);Saved('');}}/>Habilitar esta opción</label>
 {own&&<label className="finance-check"><input name="verifica" type="checkbox" checked={verifyPoint} disabled={!enabled} onChange={e=>{V(e.target.checked);Saved('');}}/>El responsable puede verificar esta cuenta</label>}
 {use!=='RENDICION'&&<label className="finance-check"><input name="verificaAdmin" type="checkbox" checked={verifyAdmin} disabled={!enabled} onChange={e=>{A(e.target.checked);Saved('');}}/>Administración puede verificar esta cuenta</label>}
 <button className="admin-button" disabled={(!enabled&&!active)||(enabled&&use!=='RENDICION'&&!verifyPoint&&!verifyAdmin)}>{cmd.locked?'Guardando…':'Guardar autorización'}</button>
 {active&&(active.habilitada||active.instrucciones.trim())&&<button type="button" className="admin-button secondary" onClick={()=>{Saved('');remove();}}>Quitar esta opción</button>}
 </fieldset></form>
 {ready&&!active&&!enabled&&<p className="finance-hint finance-verification-help">Esta opción no tiene una cuenta configurada. Podés dejarla vacía.</p>}
 {enabled&&use!=='RENDICION'&&!verifyPoint&&!verifyAdmin&&<p className="finance-config-warning">Marcá quién verificará las transferencias para poder guardar esta opción. Sin ese permiso, ningún aviso de pago se podrá acreditar.</p>}
 {own&&<p className="finance-hint finance-verification-help">La primera casilla permite al responsable confirmar dinero en la cuenta del punto sólo si puede comprobarlo en el banco. No hace falta para enviar un comprobante y entregar el pedido.</p>}
 {use!=='RENDICION'&&<p className="finance-hint finance-verification-help">La casilla de Administración le permite acreditar transferencias informadas después de comprobar que el dinero llegó a esta cuenta. Para la entrega con comprobante, dejá esta opción habilitada.</p>}
 {saved&&<p key={revision} role="status" className="finance-saved"><span aria-hidden="true">✓</span>{saved}</p>}
 {error&&<p role="alert" className="admin-warning">{error}</p>}{cmd.feedback}</details>;
}
export function PointFinanceAdmin(){
 const [points,P]=useState<Point[]>([]),[revision,R]=useState(0),[error,E]=useState('');
 useEffect(()=>{let live=true;E('');financeRead<Point[]>('/api/admin/finanzas-puntos').then(v=>live&&P(v)).catch(e=>live&&E(e.message));return()=>{live=false;};},[revision]);
 return <section className="finance-admin"><div className="finance-heading"><div><h2>Finanzas de puntos de entrega</h2><p>Cobros, rendiciones y saldos de la red.</p></div><button className="admin-button secondary" onClick={()=>R(v=>v+1)}>Actualizar finanzas</button></div>{error&&<p role="alert" className="admin-warning">{error}</p>}
 <div className="finance-summary-grid">{points.map(p=><article key={p.punto} className="finance-point-card"><h3>{p.nombre}</h3><div className="finance-point-main"><span>Pendiente acumulado</span><strong>{money(p.pendiente)}</strong></div><dl>{(Object.keys(amountColumns) as (keyof typeof amountColumns)[]).filter(k=>k!=='pendiente').map(k=><div key={k}><dt>{amountColumns[k]}</dt><dd>{money(p[k])}</dd></div>)}</dl></article>)}</div></section>;
}
export function PointFinanceHistory({branches}:{branches:Branch[]}){
 const [points,P]=useState<Point[]>([]),[rows,S]=useState<Entry[]>([]),[page,G]=useState(0),[query,Q]=useState(''),[revision,R]=useState(0),[error,E]=useState('');
 const cmd=useFinanceCommand(()=>R(v=>v+1));
 useEffect(()=>{let live=true;E('');Promise.all([financeRead<Point[]>('/api/admin/finanzas-puntos'),financeRead<Entry[]>(`/api/admin/finanzas-puntos/historial?${query}&pagina=${page}`)]).then(([p,r])=>{if(live){P(p);S(r);}}).catch(e=>live&&E(e.message));return()=>{live=false;};},[query,page,revision]);
 return <section className="finance-admin"><div className="finance-history"><h3>Historial financiero</h3><p className="finance-hint">Filtrá movimientos por período, destino o responsable. Los saldos de los puntos muestran el acumulado total.</p>{cmd.feedback}{error&&<p role="alert" className="admin-warning">{error}</p>}<QueryFilters points={points} branches={branches} search={q=>{Q(q);G(0);}}/>
 <div className="finance-movements">{rows.map(m=><details className="finance-movement" key={m.codigo}><summary><span className="finance-movement-name"><strong>{m.nombre}</strong><small>{date(m.fecha)} · {m.pedido&&'PED-'+m.pedido+' · '}{m.tipo} · {m.medio}</small></span><strong className="finance-amount">{money(m.importe)}</strong><span className="finance-badge">{m.estado}</span></summary><div className="finance-movement-detail"><p>Destino: {m.destinatario??'Sin determinar'} · Referencia: {m.referencia||'Sin referencia'}</p><p>Registró: {m.responsable}{m.verificador&&' · Verificó '+m.verificador}{m.motivo&&' · '+m.motivo}</p>
 {m.tipo==='COBRO'&&!m.destino&&<form onSubmit={e=>{e.preventDefault();const f=new FormData(e.currentTarget);cmd.send('/api/admin/finanzas-puntos/revisiones',{pago:m.codigo,destino:f.get('destino'),motivo:f.get('motivo')});}}>
 <label>Destinatario comprobado<select name="destino"><option value="PUNTO_ENTREGA">Punto</option>{m.medio==='TRANSFERENCIA'&&<option value="SUCURSAL_ORIGEN">Sucursal de origen</option>}</select></label><label>Evidencia de la revisión<input name="motivo" required maxLength={300}/></label><button className="admin-button" disabled={cmd.locked}>Registrar revisión histórica</button></form>}
 {m.cotizacion&&<a href={`/operacion/cotizaciones/${m.cotizacion}/pagos`} data-action="view">{m.estado==='PENDIENTE'&&m.medio==='TRANSFERENCIA'?'Revisar comprobante y verificar acreditación':'Pagos y comprobantes del pedido'}</a>}{m.adjunto&&<a href={m.tipo==='RENDICION'?`/api/operacion/sucursales/${m.sucursal}/rendiciones-puntos/${m.codigo}/comprobante`:`/api/operacion/sucursales/${m.sucursal}/caja/egresos/${m.codigo}/comprobante`} data-action="download">Descargar comprobante</a>}</div></details>)}
 {!rows.length&&!error&&<p className="admin-empty">No hay movimientos para estos filtros.</p>}</div><div className="finance-pagination"><button className="admin-button secondary" disabled={!page} onClick={()=>G(page-1)}>Anteriores</button><span>Página {page+1}</span><button className="admin-button secondary" disabled={rows.length<50} onClick={()=>G(page+1)}>Siguientes</button></div></div></section>;
}

export function ReportForPoint({branch}:{branch:string}){
 type Agreement={cuenta:string;punto:string;nombre:string;medio:string;instrucciones:string;disponible:string};
 const [rows,S]=useState<Agreement[]>([]),[account,A]=useState(''),[error,E]=useState(''),[revision,R]=useState(0);
 const cmd=useFinanceCommand(()=>R(v=>v+1)),base=`/api/operacion/sucursales/${branch}/rendiciones-puntos`;
 useEffect(()=>{let live=true;financeRead<Agreement[]>(base+'/cuentas').then(v=>{if(live){S(v);A(v[0]?.cuenta??'');}}).catch(e=>live&&E(e.message));return()=>{live=false;};},[base,revision]);
 const selected=rows.find(v=>v.cuenta===account);
 return <details className="finance-operations finance-report"><summary data-action="new">Informar una rendición por un punto</summary>{error&&<p role="alert" className="admin-warning">{error}</p>}{cmd.feedback}
 {!selected?<p className="finance-hint">Sin acuerdos disponibles para esta sucursal. Autorizalos en la ficha del punto de entrega.</p>:<form className="finance-form" onSubmit={async e=>{
  e.preventDefault();const f=new FormData(e.currentTarget);const file=f.get('comprobante') as File;
  try{cmd.send(base+'/informes/'+selected.punto,{cuenta:account,importe:String(f.get('importe')).replace(',','.'),referencia:f.get('referencia'),receptor:f.get('receptor'),observacion:f.get('observacion'),comprobante:file?.size?await proofData(file):null});}catch(err){E((err as Error).message);}
 }}><fieldset disabled={cmd.locked}><label>Punto y medio<select value={account} onChange={e=>A(e.target.value)}>{rows.map(r=><option key={r.cuenta} value={r.cuenta}>{r.nombre} · {r.medio}</option>)}</select></label>
 <p>{selected.instrucciones} · Disponible {money(selected.disponible)}</p><label>Importe<input name="importe" required inputMode="decimal"/></label>
 {selected.medio==='EFECTIVO'?<label>Persona receptora<input name="receptor" required maxLength={140}/></label>:<label>Referencia<input name="referencia" required maxLength={160}/></label>}
 <label>Comprobante<input name="comprobante" type="file"/></label><label>Observación<input name="observacion" maxLength={300}/></label><button className="admin-button">Informar para confirmación</button></fieldset></form>}</details>;
}
