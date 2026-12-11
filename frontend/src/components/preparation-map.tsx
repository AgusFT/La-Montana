"use client";
import {useInstallation,InstallationContinue} from "./installation-guide";
import {nextStep} from "@/lib/installation-types";
export function PreparationMap(){
 const {data,loading,error,refresh}=useInstallation();
 if(data?.activa)return null;
 if(error)return <p className="admin-error" role="alert">No pudimos consultar el estado de la instalación. <button type="button" className="admin-button secondary" disabled={loading} onClick={()=>void refresh()}>Volver a consultar instalación</button></p>;
 if(!data)return null;
 const next=nextStep(data),index=next?data.guia.etapas.indexOf(next):0;
 return <section className="preparation-panel" aria-labelledby="preparation-title">
  <header><div><p className="admin-note">PUESTA EN MARCHA DE TU IMPRENTA</p><h2 id="preparation-title">Un paso a la vez</h2></div><button className="admin-button secondary" data-action="retry" disabled={loading} onClick={()=>void refresh()}>Actualizar preparación</button></header>
  {next&&<div className="preparation-current"><p className="admin-note">PASO {index} DE 10 · PENDIENTE ACTUAL</p><h3>{next.titulo}</h3><p>{next.detalle}</p><InstallationContinue label={`Continuar: ${next.titulo.toLowerCase()}`}/></div>}
  <details className="preparation-map-details"><summary>Ver todos los pasos y el avance guardado</summary>
   <p>Seguí el orden del 0 al 10. Cada marca confirma datos guardados y válidos. Podés revisar pasos completos; si corregís un requisito anterior, los demás avances válidos se conservan.</p>
   <ol className="preparation-timeline" start={0}>{data.guia.etapas.map((s,i)=><li key={s.codigo} aria-current={s.codigo===next?.codigo?"step":undefined} className={s.completa?"ready":s.codigo===next?.codigo?"pending":"preparation-locked"}><span className="preparation-marker" aria-hidden="true">{s.completa?"✓":i}</span><div><h3>{i}. {s.titulo}</h3><strong className="preparation-state">{s.completa?"Completado":s.codigo===next?.codigo?"Paso actual":"Después de los pasos anteriores"}</strong><p>{s.detalle}</p>{s.completa?<a className="admin-button secondary" href={s.enlace} data-action="settings">Revisar {s.titulo.toLowerCase()}</a>:s.codigo===next?.codigo?<InstallationContinue label="Completar este paso"/>:<span className="preparation-lock-text">Primero completá: {next?.titulo}.</span>}</div></li>)}</ol>
   <h3>Complementos opcionales</h3><p>Podés trabajar en esta PC sin publicar en Internet. La red/HTTPS, los empleados y la página web no bloquean esta primera activación.</p>
   <div className="preparation-optional"><article><h3>Acceso por red o Internet</h3><p>Configurá una dirección de red o HTTPS cuando necesites acceder desde otros equipos.</p><a className="admin-button secondary" href="/administracion/configuracion#instalacion-red" data-action="settings">Abrir Red y publicación</a></article>{data.pasos.filter(s=>s.complementario).map(s=><article key={s.codigo}><h3>{s.titulo}</h3><strong>{s.estado}</strong><p>{s.detalle}</p><a className="admin-button secondary" href={s.enlace} data-action="settings">Abrir {s.titulo.toLowerCase()}</a></article>)}</div>
  </details>
 </section>;
}
