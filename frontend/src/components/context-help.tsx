"use client";
import "@/app/context-help.css";
import {useId} from "react";
import {GuidedTour} from "./guided-tour";
import {editionChapters,canPractice} from "@/lib/tutorial-edition3";

/** Ayuda del panel visible. Los pasos sólo leen contenido, nunca accionan sus controles. */
export function ContextHelp({area,role,permissions=[],practiceLink=true,children}:{area:string;role:string;permissions?:string[];practiceLink?:boolean;children:React.ReactNode}) {
  const id=useId();
  const areas=area==="caja"?["caja","finanzas"]:area==="operacion"?["operacion","pagos","entregas"]:area==="punto"?["punto","entregas","finanzas"]:[area];
  const chapters=editionChapters.filter(c=>areas.includes(c.area)&&canPractice(c,role,permissions)).sort((a,b)=>areas.indexOf(a.area)-areas.indexOf(b.area));
  if(!chapters.length)return <>{children}</>;
  const steps=chapters.flatMap(c=>c.facts.map((fact,i)=>({target:id,title:`${c.title} · ${i+1}/${c.facts.length}`,description:fact})));
  return <section className="context-help-panel" aria-label={`Área de ${area}`}>
    <div className="context-help-actions"><GuidedTour steps={steps} storageKey={`lamontana-ayuda-${role}-${area}-v3`} autoStart={false} helpLabel="Ayuda de esta pantalla" completion={{title:"Podés seguir trabajando",description:"La ayuda no modificó el formulario. Revisá los datos y usá la acción correspondiente cuando estés listo."}}/>
      {practiceLink&&<a href={`/tutorial?recorrido=${role}`} data-action="help">Practicar con ejemplos</a>}</div>
    <div className="context-help-content" id={id}>{children}</div>
  </section>;
}
