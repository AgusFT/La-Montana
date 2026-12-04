"use client";

import {useEffect, useEffectEvent, useRef, useState} from "react";
import {chapterExample, lessons, roleTitles, isPracticeState, type PracticeState} from "@/lib/tutorial-practice";
import {secureMutation, MutationError} from "@/lib/secure-mutation";
import {MountainMark} from "./mountain-brand";
import {ThemeSwitch} from "./theme-switch";
import {TutorialInstruction} from "./tutorial-instruction";
import {OwnerScenario} from "./tutorial-owner";
import {ClientScenario} from "./tutorial-client";
import {StaffScenario} from "./tutorial-staff";

import {EditionScenario} from "./tutorial-edition3";
import {editionChapters} from "@/lib/tutorial-edition3";

type Action = "iniciar"|"retomar"|"pausar"|"reiniciar"|"guardar"|"completar"|"leer";
type Command = {version:3; accion:Action; elecciones:Record<string,string>; cuenta:string; paso:string; intento:number; revision:number; operacion:string};

function RestartDialog({close,confirm}:{close:()=>void;confirm:()=>void}) {
  const ref=useRef<HTMLDialogElement>(null);
  useEffect(()=>{ref.current?.showModal();},[]);
  return <dialog ref={ref} id="tutorial-restart-dialog" className="practice-dialog" aria-labelledby="restart-label" aria-describedby="restart-description" onClose={close}>
    <h2 id="restart-label">¿Empezar de nuevo?</h2><p id="restart-description">Vas a volver al primer capítulo. Se reemplazarán el avance y las elecciones de este intento.</p>
    <div className="practice-actions"><button autoFocus onClick={()=>ref.current?.close()}>Cancelar</button>
      <button className="practice-primary" onClick={()=>{ref.current?.close();confirm();}}>Empezar de nuevo</button></div>
  </dialog>;
}

export function PracticeWorkspace({initial,home,account}:{initial:PracticeState;home:string;account:string}) {
  const [progress,setProgress]=useState(initial);
  const [ready,setReady]=useState(false);
  const [opened,setOpened]=useState(false);
  const [topic,setTopic]=useState<string|null>(null);
  const [topicSegment,setTopicSegment]=useState<string|null>(null);
  const [example,setExample]=useState<Record<string,string>>({});
  const [topicDone,setTopicDone]=useState(false);
  const topicsButton=useRef<HTMLButtonElement>(null);
  const [restart,setRestart]=useState(false);
  const [busy,setBusy]=useState(false);
  const [error,setError]=useState("");
  const [reloadRequired,setReloadRequired]=useState(false);
  const [retry,setRetry]=useState<Command|null>(null);
  const [showIndex,setShowIndex]=useState(false);
  const latest=useRef(initial);
  const inFlight=useRef<Action|null>(null);
  const buffered=useRef<Record<string,string>>({});
  const afterSave=useRef<{action:"pausar"|"completar";choices:Record<string,string>}|null>(null);
  const [editing,setEditing]=useState<Record<string,string>>({});
  const focusStep=useRef<HTMLHeadingElement>(null);
  const [notice,setNotice]=useState("");
  const sequence=lessons[progress.recorrido];
  const displayed=topic ?? progress.paso;
  const stepIndex=sequence.findIndex(([id])=>id===displayed);
  const [,title,hint]=sequence[Math.max(0,stepIndex)];
  const active=(opened && progress.estado==="ACTIVO") || !!topic;
  const complete=progress.estado==="COMPLETO";
  const inProgress=progress.estado==="ACTIVO" || progress.estado==="PAUSADO";
  const role=roleTitles[progress.recorrido];
  const Scenario=editionChapters.some(c=>c.id===displayed) ? EditionScenario : {cliente:ClientScenario, empleado:StaffScenario, propietario:OwnerScenario,repartidor:EditionScenario,punto_retiro:EditionScenario,soporte:EditionScenario}[progress.recorrido];

  const startFirstVisit=useEffectEvent(()=>{
    if (progress.estado==="NUEVO") act("iniciar");
  });
  useEffect(()=>{
    setReady(true);
    startFirstVisit();
  },[]);

  useEffect(()=>{
    const heading=focusStep.current;
    if (!active || !heading) return;
    heading.focus({preventScroll:true});
    const bounds=heading.getBoundingClientRect();
    if (window.matchMedia("(max-width:900px)").matches || bounds.top < 0 || bounds.bottom > window.innerHeight) {
      heading.scrollIntoView({block:"start"});
    }
  },[active,displayed,topic]);

  useEffect(()=>{
    function protect(event:BeforeUnloadEvent) {
      if (inFlight.current || retry) { event.preventDefault(); event.returnValue=""; }
    }
    window.addEventListener("beforeunload",protect);
    return ()=>window.removeEventListener("beforeunload",protect);
  },[retry]);

  async function send(command:Command) {
    if (inFlight.current) return;
    inFlight.current=command.accion;
    setBusy(true);setError("");setRetry(null);setNotice("");
    try {
      const r=await secureMutation(`/api/tutorial?recorrido=${encodeURIComponent(initial.recorrido)}`,JSON.stringify(command),"application/json");
      const next:unknown=await r.json();
      if (!isPracticeState(next)) throw new Error("No pudimos verificar el avance guardado.");
      latest.current=next;setProgress(next);
      if ((command.accion==="guardar" || command.accion==="leer") && (next.estado!=="ACTIVO" || next.intento!==command.intento || next.paso!==command.paso)) {
        buffered.current={};afterSave.current=null;setOpened(false);setTopic(null);
        setNotice("El recorrido cambió en otra pestaña. Podés retomar tu avance actual.");
      }
      if (command.accion!=="guardar" && command.accion!=="leer") {
        setTopic(null);setShowIndex(false);
        setOpened(next.estado==="ACTIVO");
      }
      if (command.accion==="pausar") setNotice("Tu avance quedó guardado.");
    } catch (cause) {
      inFlight.current=null;setBusy(false);
      if (cause instanceof MutationError && !cause.uncertain) {
        buffered.current={};afterSave.current=null;setEditing({});
        setReloadRequired([401,403,409].includes(cause.status));
        setError(cause.status===409 ? "El avance o la sesión cambió en otra pestaña. Actualizá para retomar la versión vigente." : cause.message);
      } else {
        setRetry(command);
        setError("No pudimos confirmar el guardado. Podés reintentar la misma acción.");
      }
      return;
    }
    inFlight.current=null;
    // Conservar el foco al editar. Las elecciones rápidas se guardan con la última
    // revisión confirmada antes de que el paso se cierre o se ponga en pausa.
    const pending=buffered.current;
    buffered.current={};
    if (Object.keys(pending).length) {
      setEditing(pending);
      void send(makeCommand("guardar",pending));
      return;
    }
    setEditing({});
    const following=afterSave.current;
    afterSave.current=null;
    if (following) {void send(makeCommand(following.action,following.choices));return;}
    setBusy(false);
  }

  function makeCommand(action:Action,choices:Record<string,string>):Command {
    const current=latest.current;
    return {version:current.version,accion:action,elecciones:choices,cuenta:account,paso:current.paso,intento:current.intento,revision:current.revision,operacion:crypto.randomUUID()};
  }

  function act(action:Action,choices:Record<string,string>={}) {
    if (retry || reloadRequired || afterSave.current) return;
    if (inFlight.current) {
      if (inFlight.current!=="guardar" && inFlight.current!=="leer") return;
      if (action==="guardar") {
        Object.assign(buffered.current,choices);
        setEditing(previous=>({...previous,...choices}));
      } else if (action==="completar" || action==="pausar") afterSave.current={action,choices};
      return;
    }
    if (action==="guardar") setEditing(choices);
    void send(makeCommand(action,choices));
  }

  function consult(id:string) {
    if (busy || retry || reloadRequired) return;
    setExample(chapterExample(progress.recorrido,id));
    setTopic(id);setTopicSegment(null);setTopicDone(false);setShowIndex(false);setNotice("");
  }

  function chooseTopic() {
    setShowIndex(true);
    topicsButton.current?.focus();
    topicsButton.current?.scrollIntoView({block:"nearest"});
  }

  function returnToCourse() {
    setTopic(null);setTopicDone(false);setShowIndex(false);setNotice("");
  }

  function renderIndex() {
    return <ol>{sequence.map(([id,label],index)=><li key={id}><button type="button"
      disabled={busy || !!retry || reloadRequired} onClick={()=>consult(id)} aria-current={displayed===id && active ? "step" : undefined}>
      <span className={progress.completados.includes(id) ? "practice-done" : ""} aria-label={progress.completados.includes(id)?"Completado":"Capítulo "+(index+1)}>
        {progress.completados.includes(id) ? "✓" : index+1}</span>{label}</button></li>)}</ol>;
  }

  return <div className="practice-app">
    <header className="practice-top"><div className="practice-top-inner">
      <span className="practice-brand"><MountainMark sun/>La Montaña</span>
      <span className="practice-badge">Modo práctica</span>
      <div className="practice-top-actions"><ThemeSwitch/><a href={home} onClick={e=>{
        if (busy || (retry && !window.confirm("Todavía no se confirmó el guardado. ¿Querés salir?"))) e.preventDefault();
      }} data-action="back">Volver a mi panel</a></div>
    </div></header>
    <main className="practice-layout">
      <aside className="practice-index">
        <p className="practice-overline">Tutorial de {role.toLocaleLowerCase("es")}</p>
        <h2>Tu recorrido</h2>
        {progress.recorridos.length>1&&<nav aria-label="Otros recorridos de mi cuenta">{progress.recorridos.filter(r=>r!==progress.recorrido).map(r=><a key={r} href={`/tutorial?recorrido=${r}`} onClick={e=>{if(busy||retry)e.preventDefault();}} data-action="list">{roleTitles[r]}</a>)}</nav>}
        <p className="practice-counter">{progress.completados.length} de {sequence.length} capítulos completados</p>
        <progress value={progress.completados.length} max={sequence.length} aria-label="Avance del recorrido"/>
        <button ref={topicsButton} disabled={!ready || progress.estado==="NUEVO"} className="practice-topics-toggle" aria-expanded={showIndex} aria-controls="practice-index-body"
          onClick={()=>setShowIndex(!showIndex)}>{showIndex?"Cerrar índice":"Consultar por tema"}</button>
        {showIndex && <nav id="practice-index-body" aria-label="Capítulos de consulta">{renderIndex()}</nav>}
        {progress.anterior && <details className="practice-archive"><summary data-action="history">Mi avance en la edición {progress.anterior.version}</summary>
          <p>{progress.anterior.completados.length} de {progress.anterior.total} pasos completados.</p>
          {progress.anterior.completados.length>0 && <ul>{progress.anterior.completados.map(title=><li key={title}>{title}</li>)}</ul>}
        </details>}
      </aside>
      <section className="practice-work" aria-label="Espacio de práctica">
        {error && <div className="practice-alert" role="alert">{error} <button onClick={()=>retry ? void send(retry) : window.location.reload()}>{retry?"Reintentar guardado":"Actualizar recorrido"}</button></div>}
        {notice && <p className="practice-notice" role="status">{notice}</p>}
        {reloadRequired ? <p>Volvé a cargar el recorrido para comprobar tu cuenta y los permisos actuales.</p> : progress.estado==="NUEVO" ? (error ? null : <p role="status">Abriendo el primer capítulo…</p>) : !active ? <>
          <div className="practice-intro">
            <div><p className="practice-overline">Manual interactivo · Edición 3</p>
              <h1>{complete ? "Recorrido completado" : "Tu tutorial de "+role.toLocaleLowerCase("es")}</h1>
              <p>{inProgress ? `Quedaste en «${title}». Podés retomar desde ahí o empezar desde el primer capítulo.` : "Podés volver a practicar cualquier capítulo desde el índice."}</p>
              <p className="practice-caption">{progress.recorrido==="empleado"
                ? "La guía usa los permisos de tu cuenta. Los pedidos y los cobros del ejercicio son ficticios. Tu avance se guarda en tu cuenta."
                : "Trabajás con datos ficticios. Tu avance se guarda en tu cuenta."}</p>
              <div className="practice-actions">
                {inProgress && <button className="practice-primary" disabled={!ready||busy||!!retry} onClick={()=>act("retomar")}>Retomar</button>}
                {complete && <button className="practice-primary" disabled={!ready} onClick={chooseTopic}>Ver capítulos</button>}
                <button disabled={!ready||busy||!!retry} onClick={()=>setRestart(true)}>Empezar de nuevo</button></div>
            </div><img src="/tutorial/taller.webp" alt="Muestras de impresión y papeles de color"/>
          </div>
        </> : <>
          <div className="practice-step-head"><div>
            <p className="practice-overline">{topic?"Consulta por tema":`Capítulo ${stepIndex+1} de ${sequence.length}`}</p>
            <h1 tabIndex={-1} ref={focusStep}>{title}</h1></div>
            <button disabled={busy||!!retry} onClick={()=>topic ? returnToCourse() : act("pausar")}>{topic?"Volver a mi recorrido":"Pausar"}</button>
          </div>
          {topic && <p className="practice-notice">Practicás este tema con un ejemplo independiente. Tu recorrido conserva el avance que tenías al entrar.</p>}
          {topic && topicDone ? <section className="practice-scenario" aria-label="Resultado de la consulta"><h2>Práctica del capítulo completada</h2>
            <div className="practice-actions"><button onClick={()=>consult(topic)}>Repetir el ejemplo</button><button onClick={returnToCourse}>Volver al recorrido</button></div></section> : <TutorialInstruction
            key={(topic?"tema:":"curso:")+displayed+":"+progress.intento} fallback={hint}
            saved={topic ? topicSegment : progress.segmento ?? null} busy={busy||!!retry||!!error}
            onMove={id=>topic ? setTopicSegment(id) : act("leer",{segmento:id})}>
            <Scenario recorrido={progress.recorrido} paso={displayed}
              elecciones={topic ? example : {...progress.elecciones,...editing}} permisos={progress.permisos} disabled={(busy && inFlight.current!=="guardar" && inFlight.current!=="leer")||!!retry}
              onChoice={(key,value)=>{
                if (topic) setExample(last=>({...last,[key]:value}));
                else if ((editing[key]??progress.elecciones[key])!==value) act("guardar",{[key]:value});
              }}
              onComplete={choices=>{if (topic) setTopicDone(true);else act("completar",choices);}}/>
          </TutorialInstruction>}
        </>}
      </section>
    </main>
    {restart && <RestartDialog close={()=>setRestart(false)} confirm={()=>act("reiniciar")}/>}
  </div>;
}
