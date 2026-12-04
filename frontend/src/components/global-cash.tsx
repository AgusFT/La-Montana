'use client';

import {useEffect,useState,type FormEvent} from 'react';
import {financeRead} from './point-finance';
import {money} from '@/lib/quote-types';
import '@/app/global-cash.css';

type Branch={codigoPublico:string;nombre:string};
type Point={punto:string;nombre:string};
type Summary={digital:string;ingresos:string;egresos:string;neto:string;efectivo:string;transferencias:string;movimientos:number;desde:string;hasta:string};
type Period='hoy'|'ayer'|'siete'|'mes'|'personalizado';
const localToday=()=>new Intl.DateTimeFormat('sv-SE',{timeZone:'America/Argentina/Buenos_Aires'}).format(new Date());
function dates(period:Period,from:string,to:string){
 if(period==='personalizado')return {desde:from,hasta:to};
 const today=localToday(),day=new Date(`${today}T12:00:00Z`);
 if(period==='ayer')day.setUTCDate(day.getUTCDate()-1);
 if(period==='siete')day.setUTCDate(day.getUTCDate()-6);
 if(period==='mes')day.setUTCDate(1);
 const start=day.toISOString().slice(0,10);
 return {desde:start,hasta:period==='ayer'?start:today};
}

export function GlobalCash({branches}:{branches:Branch[]}){
 const [points,setPoints]=useState<Point[]>([]),[period,setPeriod]=useState<Period>('mes');
 const [query,setQuery]=useState(''),[revision,refresh]=useState(0);
 const [summary,setSummary]=useState<Summary|null>(null),[loading,setLoading]=useState(true),[error,setError]=useState('');
 useEffect(()=>{let live=true;financeRead<Point[]>('/api/admin/finanzas-puntos').then(v=>{if(live)setPoints(v);}).catch(()=>{});return()=>{live=false;};},[]);
 useEffect(()=>{let live=true;setLoading(true);setError('');
  financeRead<Summary>(`/api/admin/caja/resumen${query?'?'+query:''}`).then(v=>{if(live)setSummary(v);}).catch(e=>{if(live)setError(e.message);}).finally(()=>{if(live)setLoading(false);});
  return()=>{live=false;};
 },[query,revision]);
 function submit(event:FormEvent<HTMLFormElement>){event.preventDefault();const f=new FormData(event.currentTarget);
  const {desde,hasta}=dates(period,String(f.get('desde')??''),String(f.get('hasta')??''));
  if(!desde||!hasta||desde>hasta||hasta>localToday()){setError('Elegí un período válido hasta hoy.');return;}
  const params=new URLSearchParams({desde,hasta});
  for(const key of ['sucursal','punto','ambito','medio']){const value=String(f.get(key)??'');if(value&&value!=='TODOS')params.set(key,value);}
  setQuery(params.toString());refresh(v=>v+1);
 }
 return <section className="global-cash" aria-label="Caja general de la imprenta">
  <div className="global-cash-heading"><div><span className="global-cash-eyebrow">PANORAMA GENERAL</span><h2>Caja de la imprenta</h2><p>Cobros y pagos registrados en sucursales y puntos. Las rendiciones internas no alteran el resultado.</p></div>
   <button type="button" className="admin-button secondary" disabled={loading} onClick={()=>refresh(v=>v+1)}>Actualizar</button></div>
  <form className="global-cash-filters" onSubmit={submit}>
   <label>Período<select value={period} onChange={e=>setPeriod(e.target.value as Period)}><option value="hoy">Hoy</option><option value="ayer">Ayer</option><option value="siete">Últimos 7 días</option><option value="mes">Este mes</option><option value="personalizado">Elegir fechas</option></select></label>
   {period==='personalizado'&&<><label>Desde<input name="desde" type="date" required max={localToday()}/></label><label>Hasta<input name="hasta" type="date" required max={localToday()}/></label></>}
   <label>Sucursal<select name="sucursal"><option value="">Todas las sucursales</option>{branches.map(b=><option key={b.codigoPublico} value={b.codigoPublico}>{b.nombre}</option>)}</select></label>
   <label>Punto de entrega<select name="punto"><option value="">Todos los puntos</option>{points.map(p=><option key={p.punto} value={p.punto}>{p.nombre}</option>)}</select></label>
   <label>Movimientos en<select name="ambito"><option value="TODOS">Sucursales y puntos</option><option value="SUCURSAL">Sólo sucursales</option><option value="PUNTO">Sólo puntos</option></select></label>
   <label>Medio<select name="medio"><option value="TODOS">Todos los medios</option><option value="MERCADO_PAGO">Mercado Pago</option><option value="EFECTIVO">Efectivo</option><option value="TRANSFERENCIA">Transferencia</option></select></label>
   <button className="admin-button" disabled={loading}>{loading?'Consultando…':'Ver panorama'}</button>
  </form>
  {error&&<p className="admin-warning" role="alert">{error}</p>}
  {summary&&<><p className="global-cash-period">Del {summary.desde.split('-').reverse().join('/')} al {summary.hasta.split('-').reverse().join('/')} · {summary.movimientos} movimientos registrados</p>
   <div className="global-cash-cards" aria-busy={loading}>
    <article className="global-cash-card income"><span>Ingresos</span><strong>{money(summary.ingresos)}</strong><small>Cobros registrados</small></article>
    <article className="global-cash-card expense"><span>Egresos</span><strong>{money(summary.egresos)}</strong><small>Pagos y devoluciones</small></article>
    <article className="global-cash-card balance"><span>Resultado del período</span><strong>{money(summary.neto)}</strong><small>Ingresos menos egresos</small></article>
   </div><div className="global-cash-breakdown"><span>Efectivo neto <strong>{money(summary.efectivo)}</strong></span><span>Transferencias netas <strong>{money(summary.transferencias)}</strong></span><span>Mercado Pago · cobros menos devoluciones <strong>{money(summary.digital)}</strong></span></div></>}
 </section>;
}
