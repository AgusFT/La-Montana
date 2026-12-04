//#region ENCABEZADO · src/components/received-files.tsx
/*
 * ========================================================================
 * ARCHIVO: src/components/received-files.tsx
 * ========================================================================
 * FUNCIÓN
 * Consulta la bandeja paginada de PDF recibidos en una sucursal y permite acceder a los archivos
 * de sus cotizaciones.
 *
 * ------------------------------------------------------------------------
 * COMPONENTES, FUNCIONES Y MÉTODOS DECLARADOS
 * Incluye funciones nombradas, auxiliares anidadas y callbacks asignados a un nombre. Ámbito ::
 * firma identifica funciones internas; el retorno se muestra cuando está declarado explícitamente.
 * - [export] ReceivedFiles({branch}: {branch:string})
 *   Componente de interfaz.
 * - [async] ReceivedFiles :: load()
 *
 * ------------------------------------------------------------------------
 * TIPOS DECLARADOS
 * - Page (tipo).
 * ========================================================================
 */
//#endregion

"use client";
import {useEffect,useState} from "react";
import "@/app/client.css";
type ReceivedQuote={cotizacion:string;numero:number;cliente:string;estado:string;archivos:number;validos:number;aceptados:number;pedido?:string|null};
type Page={elementos:ReceivedQuote[];total:number;pagina:number};
export function ReceivedFilesTable({quotes}:{quotes:ReceivedQuote[]}){
 return <div className="client-table-wrap"><table className="client-table"><thead><tr><th>Cotización</th><th>Cliente</th><th>Estado</th><th>PDF vigentes</th><th>Preview aceptadas</th><th>Consulta</th></tr></thead><tbody>{quotes.map(q=><tr key={q.cotizacion}><td>COT-{q.numero}</td><td>{q.cliente}</td><td>{q.estado}</td><td>{q.validos}</td><td>{q.aceptados}</td><td>{q.pedido?<a className="client-button secondary" href={`/operacion/pedidos/${q.pedido}`} data-action="view">Ver pedido</a>:<a href={`/operacion/cotizaciones/${q.cotizacion}/archivos`} data-action="file">Ver archivos</a>}</td></tr>)}</tbody></table></div>;
}
export function ReceivedFiles({branch}:{branch:string}){
 const[data,setData]=useState<Page|null>(null),[page,setPage]=useState(0),[busy,setBusy]=useState(true),[error,setError]=useState("");
 async function load(){setBusy(true);setError("");try{const r=await fetch(`/api/operacion/sucursales/${branch}/archivos?pagina=${page}`,{cache:"no-store"}),v=await r.json();if(!r.ok||!Array.isArray(v.elementos))throw new Error(typeof v.mensaje==="string"?v.mensaje:"No pudimos consultar los archivos recibidos.");setData(v);}catch(e){setError(e instanceof Error?e.message:"No pudimos consultar.");}finally{setBusy(false);}}
 useEffect(()=>{void load();},[branch,page]);
 return <section className="client-card"><h2>Archivos recibidos</h2><p>PDF y vistas previas de las cotizaciones de esta sucursal. La revisión, las correcciones y la producción se gestionan desde el pedido confirmado.</p>{busy&&<p role="status">Consultando…</p>}{error&&<p role="alert" className="client-warning">{error}</p>}{data&&!busy&&(data.elementos.length?<ReceivedFilesTable quotes={data.elementos}/>:<p>No hay cotizaciones con archivos recibidos en esta sucursal.</p>)}<div className="client-actions"><button className="client-button secondary" disabled={busy} onClick={()=>void load()}>Actualizar recibidos</button><button className="client-button secondary" disabled={busy||page===0} onClick={()=>setPage(p=>p-1)}>Anterior</button><button className="client-button secondary" disabled={busy||!data||(page+1)*25>=data.total} onClick={()=>setPage(p=>p+1)}>Siguiente</button></div></section>;
}
