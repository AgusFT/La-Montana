"use client";

import {useEffect, useRef, useState, type FormEvent} from "react";
import type {ScenarioProps} from "@/lib/tutorial-practice";
import {ownerChapters, ownerFieldSegments, ownerInstallationGuide, type OwnerField} from "@/lib/tutorial-owner-lessons";
import {practicePrice} from "@/lib/tutorial-sample-rates";
import {segment} from "@/lib/tutorial-segments";
import "@/app/tutorial/staff.css";
import "@/app/tutorial/owner.css";

type Choices = Record<string, string>;
const setup = ownerChapters.slice(1, 10);
const states = ["Pendientes de revisión", "Correcciones solicitadas", "Aprobados", "En producción", "Entregas pendientes"];
const fieldId = (key: string) => "owner-" + key;
const target = (hint?: string) => hint ? {"data-practice-target": "", "data-practice-hint": hint} : {};
const solved = (field: OwnerField, value: string) => value === field.answer || !!(field.anyOption && field.options?.includes(value));
const sampleValue = (field: OwnerField, choices: Choices) => choices[field.key] ?? (field.key === "sucHasta" ? "08:00" : "");

function SetupMap({choices, openBranch, openPapers}: {choices: Choices; openBranch?: () => void; openPapers?: () => void}) {
  const firstPending = setup.findIndex(c => !choices[c.groups[c.groups.length-1].key]);
  return <div className="owner-map">
    <div className="owner-intro" {...(openBranch && segment("estados","Cómo leer la línea de tiempo","Buscá qué etapa está **Pendiente**: ya podés prepararla. **Bloqueado** indica que falta un requisito. Al guardar una etapa, la vas a ver como **Guardado**."))}>
    <p className="owner-eyebrow">Tu primera instalación</p>
    <h3>Un paso a la vez</h3><p>Pasos 0 y 1 completos en este ejemplo: cuenta propietaria creada y correo comprobado.</p>
    <p><strong>Pendiente</strong> marca una etapa que ya podés preparar. <strong>Bloqueado</strong> indica que falta un paso anterior. Cuando terminás una etapa, pasa a <strong>Guardado</strong>.</p></div>
    {firstPending>=0&&<div className="owner-intro" {...(openBranch&&firstPending===0&&segment("sucursal","El primer punto de retiro","En este ejemplo el correo ya está comprobado. Elegí **Continuar a Sucursales** para guardar la dirección y los horarios de Taller Sur.","accion"))}><strong>Paso {firstPending+2} de 10 · {setup[firstPending].title}</strong><p>{setup[firstPending].intro}</p>{openBranch&&firstPending===0&&<button data-guide-control className="staff-primary" type="button" onClick={openBranch}>Continuar a Sucursales</button>}{openPapers&&firstPending===1&&<button className="staff-primary" type="button" onClick={openPapers}>Continuar a Papeles</button>}</div>}
    <details className="owner-map-details"><summary>Ver todos los pasos y el avance guardado</summary><ol><li className="done"><span className="owner-map-marker">✓</span><strong>0. Cuenta propietaria creada</strong></li><li className="done"><span className="owner-map-marker">✓</span><strong>1. Correo guardado y comprobado</strong></li>{setup.map((chapter, i) => {
      const saved = choices[chapter.groups[chapter.groups.length-1].key] === "si";
      const available = i === firstPending;
      const status = saved ? "Guardado" : available ? "Pendiente" : "Bloqueado";
      return <li key={chapter.id} className={saved ? "done" : available ? "ready" : ""}
>
        <span className="owner-map-marker" aria-hidden="true">{saved ? "✓" : i + 2}</span>
        <div><strong>{chapter.title}</strong><small>{status}</small></div>
        {openBranch && i===0 && firstPending!==0 && <button data-guide-control className="staff-primary" type="button" onClick={openBranch}>Continuar a Sucursales</button>}
        {openPapers && i===1 && available && <button className="owner-link" type="button" onClick={openPapers} data-action="next">Continuar a Papeles</button>}
      </li>;
    })}</ol>
    <p className="staff-note">Complementos opcionales · Red/HTTPS, empleados y página de la imprenta se pueden preparar después de la primera activación.</p></details>
  </div>;
}

function Queues({withOrder, refreshed, findOrder, open}: {withOrder?: boolean; refreshed?: boolean; findOrder?: boolean; open: (i:number)=>void}) {
  return <div className="owner-queues" {...(!withOrder && segment("contadores","Qué cuentan estas bandejas","Cada número cuenta pedidos en ese estado. **Pendientes de revisión: 0** significa que hoy no hay archivos esperando que los revises. En esta imprenta nueva todas las bandejas están vacías."))}><h3>Todos los pedidos de la imprenta</h3>
    <p>{withOrder ? "Cada bandeja cuenta los pedidos que se encuentran en ese estado. Abrí una para ver cuáles son." : "Cada número cuenta los pedidos que se encuentran en ese estado. Las cinco bandejas están en cero porque la imprenta de práctica todavía no recibió pedidos."}</p>
    <div className="owner-metrics">{states.map((s,i) =>
      <article key={s} {...target(findOrder && i === 0 ? "Mirá el contador de «Pendientes de revisión». Después elegí «Ver todos» en esa bandeja y buscá el número de pedido." : undefined)}
        {...(withOrder && i===0 && segment("con-pedido","Un pedido espera revisión","El **1** corresponde al pedido que acaba de confirmar el cliente. Abrí **Ver todos** en esta bandeja para identificar su número.",findOrder ? "accion" : undefined))}
        {...(withOrder && i===1 && segment("vacia","Cómo interpretar un cero","Hay **0 correcciones solicitadas**. En esta consulta la bandeja está vacía."))}
        {...(withOrder && i===4 && segment("contador-entrega",refreshed ? "Resumen actualizado" : "Un dato pendiente de actualizar",refreshed ? "Ahora **0** confirma que la bandeja de entregas está vacía." : "El **guion (—)** significa que falta obtener el dato. Más adelante vas a actualizar el resumen para comprobarlo."))}>
        <h4>{s}</h4><strong>{withOrder && i === 0 ? "1" : withOrder && i === 4 && !refreshed ? "—" : "0"}</strong>
        <button className="owner-link" type="button" id={withOrder && i===0 ? fieldId("pedidoBandeja") : undefined} data-guide-control={findOrder && i===0 || undefined} aria-label={"Ver todos · " + s} onClick={()=>open(i)} data-action="list">Ver todos</button></article>)}</div>
  </div>;
}

function FirstDashboard(props: ScenarioProps) {
  const [queue, setQueue] = useState("");
  const [papers, setPapers] = useState(false);
  return <><div className="owner-intro" {...segment("ubicacion","Dónde estás y qué vas a preparar","Estás en **Administración › Dashboard administrativo**. Acá podés ver qué está pasando en la imprenta. Antes de preparar el primer punto de retiro, conocé los ajustes de **Configuración**.")}>
    <p className="owner-path">{ownerChapters[0].path}</p>
    <p>{ownerChapters[0].intro}</p></div>
    {ownerInstallationGuide.map(part=><section key={part.id} className="owner-queues" {...segment(part.id,part.title,part.explanation)}>
      <h3>{part.title}</h3><ol>{part.steps.map(step=><li key={step}>{step}</li>)}</ol>
    </section>)}
    <section className="owner-intro" aria-label="Tablero de la imprenta de práctica">
      <Queues open={i=>setQueue(states[i]+" · Todavía no hay pedidos en esta bandeja.")}/>
      {queue && <p className="staff-note" role="status">{queue}</p>}
      <SetupMap choices={props.elecciones} openBranch={()=>props.onComplete({inicioDestino:"Sucursales",inicioVisto:"si"})} openPapers={()=>setPapers(true)}/>
      {papers && <p className="staff-note" role="status">Después de guardar la sucursal, continuá con los papeles. El botón de continuación abre el primer requisito pendiente.</p>}
    </section>
  </>;
}

function WebsiteSample({choices, published = false, resume}: {choices: Choices; published?: boolean; resume?: "portada" | "catalogo"}) {
  const cover=choices.webPortada === "Papelería del taller" ? "papel" : "taller";
  const image=choices.webFoto === "Muestra de papel" ? "papel" : "impresos";
  const rate=choices.precioRetirado ? "ausente" : choices.precioVisible ? choices.webValor : choices.precioBase;
  return <div className="staff-site"><div className="staff-site-bar"><strong>{choices.webNombre}</strong><span>{published ? "Publicación 1" : "Vista previa privada"}</span></div>
    <div className="staff-site-hero" data-guide-resume={resume==="portada" || undefined}
      {...(published && segment("portada","Reconocer la publicación","Comprobá el **nombre de la imprenta** y su **foto de portada**. Estás viendo la publicación que recibe un visitante."))}><div><span>Imprenta</span><b>{choices.webNombre}</b></div><img src={'/tutorial/'+cover+'.webp'} alt="Portada seleccionada de la biblioteca de práctica"/></div>
    <p className="staff-site-contact">Contacto · {choices.webContacto} · WhatsApp de práctica {choices.webWhatsapp}</p>
    <div className="staff-site-catalog" data-guide-resume={resume==="catalogo" || undefined}
      {...(published && segment("catalogo","Leer el precio de la ficha",choices.precioRetirado ? "La ficha sigue publicada y ahora muestra **Consultá el precio** porque la tarifa A4 fue retirada." : "Mirá el precio de **Impresiones en blanco y negro**. «Desde» corresponde a una carilla A4 de 80 g/m². Folletos invita a consultar porque su ficha no tiene tarifa."))}><h4>Nuestro catálogo</h4>
      <div className="staff-site-item"><img src={'/tutorial/'+image+'.webp'} alt="Muestra de la ficha de impresión seleccionada"/><div><small>Servicio</small><strong>Impresiones en blanco y negro</strong><p>Una carilla A4 simple faz en papel de 80 g/m².</p><b>{practicePrice(choices.webRef === "A4 B/N · Simple faz" ? "a4" : "", rate)}</b></div></div>
      {choices.webFolletos && <div className="staff-site-item"><img src="/tutorial/papel.webp" alt="Folletos de muestra"/><div><small>Producto</small><strong>Folletos</strong><p>Impresos a color para compartir tu proyecto.</p><b>{practicePrice("folletos")}</b></div></div>}
    </div></div>;
}

function OwnerFieldControl({field, value, indicated, error, update}: {
  field: OwnerField; value:string; indicated: boolean; error:boolean; update:(value:string)=>void;
}) {
  const id=fieldId(field.key);
  const shared={id,"aria-describedby":id+"-help","aria-invalid":error || undefined,"data-guide-control":indicated || undefined,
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
  const [error,setError]=useState<{field:string;text:string; otherSegment?:string} | null>(null);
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
  const blocks=current ? ownerFieldSegments[current.key] : [];
  const resumeForm=groupIndex>0 || current?.fields.some(f=>!!choices[f.key]);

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
      const el=document.getElementById(fieldId(wrong.key));
      const otherSegment=el?.closest("[inert]") ? el.closest<HTMLElement>("[data-guide-segment]")?.dataset.guideTitle : undefined;
      setError({field:wrong.key,text:notice,otherSegment});
      if (!otherSegment) el?.focus();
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
  const resumeSite=chapter.id==="publicacion" && finished ? "portada" :
    chapter.id==="tarifa" && (finished || current?.key==="precioRetirado" && !choices.retirarTarifa) ? "catalogo" : undefined;
  return <>
    <div className="owner-intro" {...segment("ubicacion",chapter.title,chapter.intro)}><p className="owner-path">{chapter.path}</p><p>{branchSaved ? "Taller Sur ya figura como sucursal activa en la imprenta de práctica. En la línea de tiempo podés comprobar que se guardó su ubicación y su horario." : chapter.intro}</p></div>
    {firstSetup && !choices.versionActiva && <details className="owner-map-details" open={chapter.id === "sucursal" && finished || undefined}><summary data-action="history">Ver línea de tiempo de preparación</summary><SetupMap choices={choices}/></details>}
    {chapter.id === "cotizacion" && <figure className="staff-pdf" {...segment("documento","Qué archivo vas a cotizar","Fijate en el formato **A4** y en la cantidad de páginas. Este PDF tiene **una carilla**: con una copia simple la tarifa se aplica una sola vez.")}><img src="/tutorial/practica.webp" alt="Página A4 del PDF de práctica"/><figcaption>PDF de práctica · <strong>1 carilla · A4</strong></figcaption></figure>}
    {chapter.id === "tablero" && <><Queues withOrder refreshed={!!choices.tableroLeido} findOrder={!choices.pedidoBandeja} open={openQueue}/>
      {queue !== null && <div className="owner-queue-detail" aria-live="polite"><h4>{states[queue]}</h4><p>{queue === 0 ? "PED-24 · Imprenta Ejemplo · Taller Sur · Retiro · $10 ARS" : queue === 4 && !choices.tableroLeido ? "No disponible. Actualizá el resumen para volver a consultar." : "No hay pedidos en este estado."}</p></div>}</>}
    {chapter.id === "revision" && <>
      <div className="staff-site staff-empty-site"
        {...segment("portada","La página que recibe el visitante","La **portada pública** sigue con la presentación genérica. Los cambios que guardaste en el borrador se pueden comparar en la vista privada.")}><strong>Tu imprenta</strong><p>Tus impresiones en línea</p><p>La primera versión del sitio todavía está en el borrador.</p></div>
      <div className="owner-intro" {...segment("borrador","El borrador de la imprenta",preview ? "Comprobá el **nombre, las fotos y los precios** del borrador. El visitante verá estos datos después de publicar." : "Elegí **Abrir borrador** para ver las fotos y el precio que preparaste antes de publicarlos.",preview ? undefined : "accion")}>
      <div className="staff-tabs" role="group" aria-label="Versión de la vidriera">
      <button type="button" aria-pressed={!preview} onClick={()=>setPreview(false)}>Portada pública actual</button>
      <button type="button" id={fieldId("webBorrador")} data-guide-control aria-pressed={preview} onClick={openPreview}>Abrir borrador</button></div>
      {preview && <WebsiteSample choices={choices}/>}</div></>}
    {(chapter.id === "publicacion" && choices.webVisitada || chapter.id === "tarifa") && <WebsiteSample choices={choices} published resume={resumeSite}/>}
    {groupIndex > 0 && <div className="owner-intro"
      {...(finished && segment("resultado","Comprobá el resultado",chapter.groups[groupIndex-1].result))}
      data-guide-resume={finished && !resumeSite || undefined}>
      {finished && <h3 ref={heading} tabIndex={-1}>Resultado del capítulo</h3>}
      {chapter.groups.slice(0,groupIndex).map(group=>
        <p className="staff-result" role="status" key={group.key}><strong>✓ {group.title}.</strong> {group.result}</p>)}
      {finished && <button className="staff-primary" type="button" data-guide-next onClick={()=>props.onComplete()}>Completar capítulo</button>}</div>}
    {current && <form className="owner-task" onSubmit={submit} noValidate>
      <h3 ref={heading} tabIndex={-1}>{current.title}</h3><p>{current.intro}</p>
      {blocks.map((block,index)=>{
        const last=index===blocks.length-1;
        const start=current.fields.findIndex(field=>field.key===block.first);
        const end=last ? current.fields.length : current.fields.findIndex(field=>field.key===blocks[index+1].first);
        const fields=current.fields.slice(Math.max(0,start),end);
        const containsNext=fields.some(f=>f.key===nextField);
        const ready=fields.every(f=>solved(f,sampleValue(f,visible)));
        const resume=resumeForm && !resumeSite && (containsNext || last && !nextField);
        return <section key={block.id} className="owner-field-group" data-guide-resume={resume || undefined}
          {...segment(block.id,block.title,block.explanation,last || !ready ? "accion" : undefined)}>
      {blocks.length>1 && <h4>{block.title}</h4>}
      {!!fields.length && <div className="staff-fields">{fields.filter(f=>f.key !== "pedidoBandeja" && f.key !== "webBorrador").map(f=>
        <OwnerFieldControl key={f.key} field={f} value={sampleValue(f,visible)} indicated={nextField === f.key} error={error?.field===f.key}
          update={v=>update(f,v)}/>)}</div>}
      {block.id==="direccion" && visible.sucProvincia && <p className="staff-note">Zona horaria automática · UTC−03:00 · Horario local de la sucursal</p>}
      {block.id==="fotos" && imageStep && <div className="staff-media-pair"><figure><img src={'/tutorial/'+(visible.webPortada === "Papelería del taller" ? "papel" : "taller")+'.webp'} alt="Foto elegida para la portada"/><figcaption>Portada</figcaption></figure>
        <figure><img src={'/tutorial/'+(visible.webFoto === "Muestra de papel" ? "papel" : "impresos")+'.webp'} alt="Foto elegida para el catálogo"/><figcaption>Ficha de impresión</figcaption></figure></div>}
      {error && (fields.some(f=>f.key===error.field) || last && error.otherSegment) && <p className="owner-error" role="alert">
        {error.text}{last && error.otherSegment && <> Volvé con <strong>Anterior</strong> al segmento «{error.otherSegment}» para corregir el dato.</>}
      </p>}
      {last && <button className="staff-primary" type="submit" data-guide-control={!nextField || undefined}>{current.action}</button>}
      </section>})}
    </form>}
  </>;
}

export function OwnerScenario(props: ScenarioProps) {
  const chapter=ownerChapters.find(c=>c.id===props.paso);
  if (!chapter) return <p role="alert">Este capítulo de propietario no está disponible.</p>;
  return <fieldset className="staff-scenario owner-scenario" disabled={props.disabled || props.readOnly}><section>
    {chapter.id === "inicio" ? <FirstDashboard {...props}/> : <GuidedChapter key={chapter.id} {...props} chapter={chapter}/>}
  </section></fieldset>;
}
