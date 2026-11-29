"use client";

import {useEffect, useRef, useState, type FormEvent} from "react";
import type {ScenarioProps} from "@/lib/tutorial-practice";
import {ownerChapters, type OwnerField} from "@/lib/tutorial-owner-lessons";
import {practicePrice} from "@/lib/tutorial-sample-rates";
import "@/app/tutorial/staff.css";
import "@/app/tutorial/owner.css";

type Choices = Record<string, string>;
const setup = ownerChapters.slice(1, 10);
const states = ["Pendientes de revisión", "Correcciones solicitadas", "Aprobados", "En producción", "Entregas pendientes"];
const fieldId = (key: string) => "owner-" + key;
const target = (hint?: string) => hint ? {"data-practice-target": "", "data-practice-hint": hint} : {};
const solved = (field: OwnerField, value: string) => value === field.answer || !!(field.anyOption && field.options?.includes(value));
const sampleValue = (field: OwnerField, choices: Choices) => choices[field.key] ?? (field.key === "sucHasta" ? "08:00" : "");

function SetupMap({choices}: {choices: Choices}) {
  const firstPending = setup.findIndex(c => !choices[c.groups[c.groups.length-1].key]);
  return <div className="owner-map">
    <p className="owner-eyebrow">Tu primera instalación</p>
    <h3>Prepará tu imprenta, paso a paso</h3>
    <p>«Pendiente» marca una etapa que ya podés preparar. «Bloqueado» indica que falta un paso anterior. Cuando terminás una etapa, pasa a «Guardado».</p>
    <ol>{setup.map((chapter, i) => {
      const saved = choices[chapter.groups[chapter.groups.length-1].key] === "si";
      const available = i === firstPending || (i === 1 && firstPending === 0);
      const status = saved ? "Guardado" : available ? "Pendiente" : "Bloqueado";
      return <li key={chapter.id} className={saved ? "done" : available ? "ready" : ""}>
        <span className="owner-map-marker" aria-hidden="true">{saved ? "✓" : i + 1}</span>
        <div><strong>{chapter.title}</strong><small>{status}</small></div>
      </li>;
    })}</ol>
    <p className="staff-note">Complementos opcionales · Empleados y Página de la imprenta se pueden preparar después de la primera activación.</p>
  </div>;
}

function Queues({withOrder, refreshed, findOrder, open}: {withOrder?: boolean; refreshed?: boolean; findOrder?: boolean; open: (i:number)=>void}) {
  return <div className="owner-queues"><h3>Todos los pedidos de la imprenta</h3>
    <p>{withOrder ? "Cada bandeja cuenta los pedidos que se encuentran en ese estado. Abrí una para ver cuáles son." : "Cada número cuenta los pedidos que se encuentran en ese estado. Las cinco bandejas están en cero porque la imprenta de práctica todavía no recibió pedidos."}</p>
    <div className="owner-metrics">{states.map((s,i) =>
      <article key={s} {...target(findOrder && i === 0 ? "Mirá el contador de «Pendientes de revisión». Después elegí «Ver todos» en esa bandeja y buscá el número de pedido." : undefined)}>
        <h4>{s}</h4><strong>{withOrder && i === 0 ? "1" : withOrder && i === 4 && !refreshed ? "—" : "0"}</strong>
        <button className="owner-link" type="button" id={withOrder && i===0 ? fieldId("pedidoBandeja") : undefined} aria-label={"Ver todos · " + s} onClick={()=>open(i)}>Ver todos →</button></article>)}</div>
  </div>;
}

function FirstDashboard(props: ScenarioProps) {
  const [queue, setQueue] = useState("");
  const [papers, setPapers] = useState(false);
  return <><div className="owner-intro">
    <p className="owner-path">{ownerChapters[0].path}</p>
    <p>{ownerChapters[0].intro}</p></div>
    <section className="owner-intro" aria-label="Tablero de la imprenta de práctica"
      {...target("Primero leé los contadores de pedidos. Después buscá en la línea de tiempo qué etapa permite ofrecer retiro en el local. Al final del tablero podés abrir esa sección.")}>
      <Queues open={i=>setQueue(states[i]+" · Todavía no hay pedidos en esta bandeja.")}/>
      {queue && <p className="staff-note" role="status">{queue}</p>}
      <SetupMap choices={props.elecciones}/>
    </section>
    <div className="owner-finish"><h3>¿Por dónde empezarías para ofrecer retiro?</h3>
      <p>La primera sucursal guarda la dirección del mostrador y sus horarios. Para cargar esos datos, elegí «Continuar a Sucursales».</p>
      <div className="practice-actions">
        <button type="button" className="staff-primary" onClick={()=>props.onComplete({inicioDestino:"Sucursales",inicioVisto:"si"})}>Continuar a Sucursales</button>
        <button type="button" className="owner-link" onClick={()=>setPapers(true)}>Continuar a Papeles</button>
      </div>
      {papers && <p className="staff-note" role="status">Podés preparar los papeles en paralelo. Para definir dónde se retiran los pedidos del ejercicio, abrí Sucursales.</p>}
    </div>
  </>;
}

function WebsiteSample({choices, published = false}: {choices: Choices; published?: boolean}) {
  const cover=choices.webPortada === "Papelería del taller" ? "papel" : "taller";
  const image=choices.webFoto === "Muestra de papel" ? "papel" : "impresos";
  const rate=choices.precioRetirado ? "ausente" : choices.precioVisible ? choices.webValor : choices.precioBase;
  return <div className="staff-site"><div className="staff-site-bar"><strong>{choices.webNombre}</strong><span>{published ? "Publicación 1" : "Vista previa privada"}</span></div>
    <div className="staff-site-hero"><div><span>Imprenta</span><b>{choices.webNombre}</b></div><img src={'/tutorial/'+cover+'.webp'} alt="Portada seleccionada de la biblioteca de práctica"/></div>
    <p className="staff-site-contact">Contacto · {choices.webContacto} · WhatsApp de práctica {choices.webWhatsapp}</p>
    <div className="staff-site-catalog"><h4>Nuestro catálogo</h4>
      <div className="staff-site-item"><img src={'/tutorial/'+image+'.webp'} alt="Muestra de la ficha de impresión seleccionada"/><div><small>Servicio</small><strong>Impresiones en blanco y negro</strong><p>Una carilla A4 simple faz en papel de 80 g/m².</p><b>{practicePrice(choices.webRef === "A4 B/N · Simple faz" ? "a4" : "", rate)}</b></div></div>
      {choices.webFolletos && <div className="staff-site-item"><img src="/tutorial/papel.webp" alt="Folletos de muestra"/><div><small>Producto</small><strong>Folletos</strong><p>Impresos a color para compartir tu proyecto.</p><b>{practicePrice("folletos")}</b></div></div>}
    </div></div>;
}

function OwnerFieldControl({field, value, indicated, error, update}: {
  field: OwnerField; value:string; indicated: boolean; error:boolean; update:(value:string)=>void;
}) {
  const id=fieldId(field.key);
  const shared={id,"aria-describedby":id+"-help","aria-invalid":error || undefined,
    ...target(indicated ? (field.check ? "Marcá" : field.options ? "Elegí una opción en" : "Completá")+" «"+field.label+"». "+field.help + (!field.options && !field.check ? " Escribí "+field.answer+"." : "") : undefined)};
  const helper=<small id={id+"-help"}>{field.help}{!field.options && !field.check && <> Usá <b>{field.answer}</b>.</>}</small>;
  if (field.check) return <div className="owner-check"><label><input {...shared} type="checkbox" checked={value === "si"}
    onChange={e=>update(e.target.checked ? "si" : "")}/><span>{field.label}</span></label>{helper}</div>;
  return <div className="staff-field owner-field"><label htmlFor={id}>{field.label}</label>
    {field.options ? <select {...shared} value={value} onChange={e=>update(e.target.value)}><option value="">Seleccioná una opción</option>{field.options.map(opt=><option key={opt}>{opt}</option>)}</select>
    : <input {...shared} type="text" autoComplete="off" spellCheck={false} maxLength={field.answer.length+12} value={value} onChange={e=>update(e.target.value)}/>}
    {helper}</div>;
}

function GuidedChapter({chapter, ...props}: ScenarioProps & {chapter: typeof ownerChapters[number]}) {
  const choices=props.elecciones;
  const [draft,setDraft]=useState<Choices>({});
  const [error,setError]=useState<{field:string;text:string} | null>(null);
  const [queue,setQueue]=useState<number | null>(choices.pedidoBandeja ? 0 : null);
  const [preview,setPreview]=useState(!!choices.webBorrador);
  const heading=useRef<HTMLHeadingElement>(null);
  const initialized=useRef(false);
  const current=chapter.groups.find(g=>choices[g.key] !== "si");
  const groupIndex=current ? chapter.groups.indexOf(current) : chapter.groups.length;
  const finished=!current;
  const visible={...choices,...draft};
  const nextField=current?.fields.find(f=>!solved(f,sampleValue(f,visible)))?.key;
  const firstSetup=setup.some(c=>c.id===chapter.id);

  useEffect(()=>{
    if (initialized.current) heading.current?.focus({preventScroll:true});
    initialized.current=true;
  },[groupIndex]);

  function update(field:OwnerField, value:string) {
    setDraft(old=>({...old,[field.key]:value}));
    const invalidSample = !field.check && !field.options && !field.answer.startsWith(value);
    setError(invalidSample ? {field:field.key,text:"Usá el dato ficticio indicado en «"+field.label+"»: "+field.answer+"."} : null);
    // Un texto de prueba se guarda mientras coincide con el ejemplo. Un error de escritura
    // queda en el navegador para corregirlo, sin enviar texto libre a persistencia.
    const allowed=field.check || field.options || field.answer.startsWith(value);
    const save=allowed ? value : "";
    if (choices[field.key] !== save) props.onChoice(field.key,save);
  }
  function submit(e:FormEvent) {
    e.preventDefault();
    if (!current) return;
    const wrong=current.fields.find(f=>!solved(f,sampleValue(f,visible)));
    if (wrong) {
      const notice=wrong.key==="sucHasta" ? "El cierre debe ser posterior a la apertura. Corregí Hasta el lunes a las 17:00." :
        "Revisá «"+wrong.label+"». "+wrong.help+(!wrong.options && !wrong.check ? " Escribí "+wrong.answer+"." : "");
      setError({field:wrong.key,text:notice});
      const el=document.getElementById(fieldId(wrong.key));
      el?.focus();
      return;
    }
    setError(null);
    props.onChoice(current.key,"si");
  }
  function openQueue(i:number) {
    setQueue(i);
    if (i === 0 && !choices.pedidoBandeja && current?.key === "pedidoEncontrado") props.onChoice("pedidoBandeja","si");
  }
  function openPreview() {
    setPreview(true);
    if (!choices.webBorrador) props.onChoice("webBorrador","si");
  }
  const branchSaved = chapter.id === "sucursal" && finished;
  const imageStep=chapter.id === "identidad" && visible.webPortada && visible.webFoto;
  return <>
    <div className="owner-intro"><p className="owner-path">{chapter.path}</p><p>{branchSaved ? "Taller Sur ya figura como sucursal activa en la imprenta de práctica. En la línea de tiempo podés comprobar que se guardó su ubicación y su horario." : chapter.intro}</p></div>
    {firstSetup && !choices.versionActiva && <details className="owner-map-details" open={chapter.id === "sucursal" && finished || undefined}><summary>Ver línea de tiempo de preparación</summary><SetupMap choices={choices}/></details>}
    {chapter.id === "cotizacion" && <figure className="staff-pdf"><img src="/tutorial/practica.webp" alt="Página A4 del PDF de práctica"/><figcaption>PDF de práctica · 1 carilla · A4</figcaption></figure>}
    {chapter.id === "tablero" && <><Queues withOrder refreshed={!!choices.tableroLeido} findOrder={!choices.pedidoBandeja} open={openQueue}/>
      {queue !== null && <div className="owner-queue-detail" aria-live="polite"><h4>{states[queue]}</h4><p>{queue === 0 ? "PED-24 · Pliego Sur · Taller Sur · Retiro · $10 ARS" : queue === 4 && !choices.tableroLeido ? "No disponible. Actualizá el resumen para volver a consultar." : "No hay pedidos en este estado."}</p></div>}</>}
    {chapter.id === "revision" && <>
      {preview ? <WebsiteSample choices={choices}/> : <div className="staff-site staff-empty-site"
        {...target(nextField==="webBorrador" ? "Leé la portada pública actual. Después elegí «Abrir borrador» para comparar el catálogo y las fotos." : undefined)}><strong>Tu imprenta</strong><p>Tus impresiones en línea</p><p>La primera versión del sitio todavía está en el borrador.</p></div>}
      <div className="staff-tabs" role="group" aria-label="Versión de la vidriera">
      <button type="button" aria-pressed={!preview} onClick={()=>setPreview(false)}>Portada pública actual</button>
      <button type="button" id={fieldId("webBorrador")} aria-pressed={preview} onClick={openPreview}>Abrir borrador</button></div></>}
    {(chapter.id === "publicacion" && choices.webVisitada || chapter.id === "tarifa") && <WebsiteSample choices={choices} published/>}
    {groupIndex > 0 && <div className="owner-intro" {...target(finished ? "Leé el resultado y comprobá qué cambió en la práctica. Después elegí «Completar capítulo»." : undefined)}>
      {finished && <h3 ref={heading} tabIndex={-1}>Resultado del capítulo</h3>}
      {chapter.groups.slice(0,groupIndex).map(group=>
        <p className="staff-result" role="status" key={group.key}><strong>✓ {group.title}.</strong> {group.result}</p>)}</div>}
    {current && <form className="owner-task" onSubmit={submit} noValidate
      {...target(!nextField ? "Revisá «"+current.title+"». Después elegí «"+current.action+"»." : undefined)}>
      <h3 ref={heading} tabIndex={-1}>{current.title}</h3><p>{current.intro}</p>
      <div className="staff-fields">{current.fields.filter(f=>f.key !== "pedidoBandeja" && f.key !== "webBorrador").map(f=>
        <OwnerFieldControl key={f.key} field={f} value={sampleValue(f,visible)} indicated={nextField === f.key} error={error?.field===f.key}
          update={v=>update(f,v)}/>)}</div>
      {chapter.id === "sucursal" && current.key === "sucursalDatos" && visible.sucProvincia && <p className="staff-note">Zona horaria automática · UTC−03:00 · Horario local de la sucursal</p>}
      {imageStep && <div className="staff-media-pair"><figure><img src={'/tutorial/'+(visible.webPortada === "Papelería del taller" ? "papel" : "taller")+'.webp'} alt="Foto elegida para la portada"/><figcaption>Portada</figcaption></figure>
        <figure><img src={'/tutorial/'+(visible.webFoto === "Muestra de papel" ? "papel" : "impresos")+'.webp'} alt="Foto elegida para el catálogo"/><figcaption>Ficha de impresión</figcaption></figure></div>}
      {error && <p className="owner-error" role="alert">{error.text}</p>}
      <button className="staff-primary" type="submit">{current.action}</button>
    </form>}
    {finished && <div className="owner-finish"><button className="staff-primary" type="button" onClick={()=>props.onComplete()}>Completar capítulo</button></div>}
  </>;
}

export function OwnerScenario(props: ScenarioProps) {
  const chapter=ownerChapters.find(c=>c.id===props.paso);
  if (!chapter) return <p role="alert">Este capítulo de propietario no está disponible.</p>;
  return <fieldset className="staff-scenario owner-scenario" disabled={props.disabled || props.readOnly}><section>
    {chapter.id === "inicio" ? <FirstDashboard {...props}/> : <GuidedChapter key={chapter.id} {...props} chapter={chapter}/>}
  </section></fieldset>;
}
