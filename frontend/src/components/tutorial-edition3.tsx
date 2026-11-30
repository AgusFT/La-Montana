"use client";
import type {ScenarioProps} from "@/lib/tutorial-practice";
import {editionChapters,canPractice} from "@/lib/tutorial-edition3";
import {segment} from "@/lib/tutorial-segments";
import "@/app/tutorial/staff.css";

export function EditionScenario({recorrido,paso,permisos,elecciones,disabled,onChoice,onComplete}:ScenarioProps) {
  const chapter=editionChapters.find(c=>c.id===paso && c.roles.includes(recorrido));
  if(!chapter)return <p role="alert">Este capítulo no está disponible. Actualizá el recorrido.</p>;
  const allowed=canPractice(chapter,recorrido,permisos),result=chapter.id+"-resultado",delegate=chapter.id+"-derivar";
  const solved=elecciones[result]==="hecho"&&chapter.fields.every(f=>elecciones[f.key]===f.answer);
  return <section className="staff-scenario edition-scenario">
    <div {...segment("contexto","Dónde estás y qué ocurre",chapter.intro)}><p className="practice-overline">{chapter.path} · Ejemplo ficticio</p><h2>{chapter.title}</h2><p>{chapter.intro}</p></div>
    <div {...segment("datos","Qué datos debés comprobar",chapter.facts.join(" "))}><ul>{chapter.facts.map(f=><li key={f}>{f}</li>)}</ul></div>
    {!allowed?<div {...segment("derivacion","Reconocé el límite de tu cuenta",chapter.delegate,"accion")}>
      <p>{chapter.delegate} La práctica respeta tus permisos actuales.</p>
      <div className="staff-field"><label htmlFor={delegate}>¿Cómo continuás?</label><select id={delegate} disabled={disabled} value={elecciones[delegate]??""} onChange={e=>onChoice(delegate,e.target.value)}><option value="" disabled>Elegí una respuesta</option><option value="responsable">Derivar a la persona autorizada</option><option value="omitir">Omitir la autorización</option></select></div>
      {elecciones[delegate]==="omitir"&&<p role="status">La guía no cambia los permisos de tu cuenta. Derivá la tarea.</p>}
      <button type="button" className="staff-primary" disabled={disabled||elecciones[delegate]!=="responsable"} onClick={()=>onComplete({[delegate]:"responsable",[result]:"explicado"})}>Continuar después de identificar al responsable</button>
    </div>:<>
      <fieldset disabled={disabled||solved}><legend>Practicá con los datos del caso</legend>
        {chapter.fields.map(f=><div className="staff-field" key={f.key} {...segment(f.key,f.label,f.feedback,"accion")}>
          <label htmlFor={f.key}>{f.label}</label><select id={f.key} value={elecciones[f.key]??""} onChange={e=>onChoice(f.key,e.target.value)}><option value="" disabled>Elegí una respuesta</option>{f.options.map(o=><option key={o.value} value={o.value}>{o.label}</option>)}</select>
          {elecciones[f.key]!==undefined&&elecciones[f.key]!==f.answer&&<p role="status">{f.feedback}</p>}
        </div>)}
      </fieldset>
      {!solved?<div {...segment("confirmacion","Comprobá tus decisiones","Revisá los datos del caso y comprobá el resultado de la práctica.","accion")}><button type="button" className="staff-primary" disabled={disabled||!chapter.fields.every(f=>elecciones[f.key]===f.answer)} onClick={()=>onChoice(result,"hecho")}>Comprobar resultado</button></div>
      :<div {...segment("resultado","Dónde comprobar el resultado",chapter.result,"accion")}><p role="status"><strong>Resultado del ejemplo</strong> · {chapter.result}</p><button type="button" className="staff-primary" disabled={disabled} onClick={()=>onComplete({[result]:"hecho"})}>Continuar</button></div>}
    </>}
  </section>;
}
