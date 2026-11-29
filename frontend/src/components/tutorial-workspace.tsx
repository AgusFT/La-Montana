"use client";

import {useEffect, useRef, useState} from "react";
import {lessons, roleTitles, roleIntros, isPracticeState, type PracticeState} from "@/lib/tutorial-practice";
import {secureMutation, MutationError} from "@/lib/secure-mutation";
import {MountainMark} from "./mountain-brand";
import {ThemeSwitch} from "./theme-switch";
import {TutorialHighlight, focusTarget} from "./tutorial-highlight";
import {ClientScenario} from "./tutorial-client";
import {StaffScenario} from "./tutorial-staff";

type Action = "iniciar"|"retomar"|"pausar"|"reiniciar"|"guardar"|"completar";
type Command = {accion:Action; elecciones:Record<string,string>; cuenta:string; paso:string; intento:number; revision:number; operacion:string};
const target = "[data-practice-target]";

function Instruction({fallback}:{fallback:string}) {
  const [hint,setHint]=useState(fallback);
  useEffect(()=>{
    const work=document.querySelector(".practice-work");
    if (!work) return;
    const update=()=>setHint(work.querySelector(target)?.getAttribute("data-practice-hint") || fallback);
    update();
    const observer=new MutationObserver(update);
    observer.observe(work,{subtree:true,childList:true,attributes:true,attributeFilter:["data-practice-hint","data-practice-target"]});
    return ()=>observer.disconnect();
  },[fallback]);
  return <><p id="tutorial-indicacion" aria-live="polite">{hint}</p><button type="button" onClick={()=>focusTarget(target)}>Ir al control</button></>;
}

function RestartDialog({close,confirm}:{close:()=>void;confirm:()=>void}) {
  const ref=useRef<HTMLDialogElement>(null);
  useEffect(()=>{ref.current?.showModal();},[]);
  return <dialog ref={ref} id="tutorial-restart-dialog" className="practice-dialog" aria-labelledby="restart-label" onClose={close}>
    <h2 id="restart-label">¿Volver a empezar?</h2><p>Se reemplazarán tus elecciones de práctica y volverás al primer paso de este recorrido.</p>
    <div className="practice-actions"><button autoFocus onClick={()=>ref.current?.close()}>Seguir con mi avance</button>
      <button className="practice-primary" onClick={()=>{ref.current?.close();confirm();}}>Reiniciar tutorial</button></div>
  </dialog>;
}

export function PracticeWorkspace({initial,home,account}:{initial:PracticeState;home:string;account:string}) {
  const [progress,setProgress]=useState(initial);
  const [opened,setOpened]=useState(false);
  const [review,setReview]=useState<string|null>(null);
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
  const displayed=review || progress.paso;
  const stepIndex=sequence.findIndex(([id])=>id===displayed);
  const [,title,hint]=sequence[Math.max(0,stepIndex)];
  const active=(opened && progress.estado==="ACTIVO") || !!review;
  const complete=progress.estado==="COMPLETO";
  const role=roleTitles[progress.recorrido];
  const Scenario=progress.recorrido==="cliente" ? ClientScenario : StaffScenario;

  useEffect(()=>{
    if (active) focusStep.current?.focus({preventScroll:true});
  },[active,displayed]);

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
      const r=await secureMutation("/api/tutorial",JSON.stringify(command),"application/json");
      const next:unknown=await r.json();
      if (!isPracticeState(next)) throw new Error("No pudimos verificar el avance guardado.");
      latest.current=next;setProgress(next);
      if (command.accion==="guardar" && (next.estado!=="ACTIVO" || next.intento!==command.intento || next.paso!==command.paso)) {
        buffered.current={};afterSave.current=null;setOpened(false);setReview(null);
        setNotice("El recorrido cambió en otra pestaña. Podés retomar tu avance actual.");
      }
      if (command.accion!=="guardar") {
        setReview(null);setShowIndex(false);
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
    return {accion:action,elecciones:choices,cuenta:account,paso:current.paso,intento:current.intento,revision:current.revision,operacion:crypto.randomUUID()};
  }

  function act(action:Action,choices:Record<string,string>={}) {
    if (retry || reloadRequired || afterSave.current) return;
    if (inFlight.current) {
      if (inFlight.current!=="guardar") return;
      if (action==="guardar") {
        Object.assign(buffered.current,choices);
        setEditing(previous=>({...previous,...choices}));
      } else if (action==="completar" || action==="pausar") afterSave.current={action,choices};
      return;
    }
    if (action==="guardar") setEditing(choices);
    void send(makeCommand(action,choices));
  }

  function inspect(id:string) {
    setNotice("");setShowIndex(false);
    if (id===progress.paso && !complete) {
      setReview(null);
      if (!opened) act(progress.estado==="NUEVO"?"iniciar":"retomar");
      return;
    }
    if (progress.completados.includes(id)) {setReview(id);return;}
    const current=sequence.find(([key])=>key===progress.paso);
    setNotice(`Primero completá «${current?.[1]}» para llegar a este paso.`);
  }

  function renderIndex() {
    return <ol>{sequence.map(([id,label],index)=><li key={id}><button type="button"
      disabled={busy || !!retry} onClick={()=>inspect(id)} aria-current={displayed===id && active ? "step" : undefined}>
      <span className={progress.completados.includes(id) ? "practice-done" : ""} aria-label={progress.completados.includes(id)?"Completado":"Paso "+(index+1)}>
        {progress.completados.includes(id) ? "✓" : index+1}</span>{label}</button></li>)}</ol>;
  }

  return <div className="practice-app">
    <header className="practice-top"><div className="practice-top-inner">
      <span className="practice-brand"><MountainMark sun/>La Montaña</span>
      <span className="practice-badge">Modo práctica</span>
      <div className="practice-top-actions"><ThemeSwitch/><a href={home} onClick={e=>{
        if (busy || (retry && !window.confirm("Todavía no se confirmó el guardado. ¿Querés salir?"))) e.preventDefault();
      }}>Volver a mi panel</a></div>
    </div></header>
    <main className="practice-layout">
      <aside className="practice-index">
        <p className="practice-overline">Tutorial de {role.toLocaleLowerCase("es")}</p>
        <div className="practice-index-heading"><h2>Tu recorrido</h2><button className="practice-index-toggle" aria-expanded={showIndex} aria-controls="practice-index-body" onClick={()=>setShowIndex(!showIndex)}>{showIndex?"Cerrar pasos":"Ver pasos"}</button></div>
        <p className="practice-counter">{progress.completados.length} de {sequence.length} pasos completados</p>
        <progress value={progress.completados.length} max={sequence.length} aria-label="Avance del recorrido"/>
        <div id="practice-index-body" data-expanded={showIndex}>{renderIndex()}</div>
      </aside>
      <section className="practice-work" aria-label="Espacio de práctica">
        {error && <div className="practice-alert" role="alert">{error} <button onClick={()=>retry ? void send(retry) : window.location.reload()}>{retry?"Reintentar guardado":"Actualizar recorrido"}</button></div>}
        {notice && <p className="practice-notice" role="status">{notice}</p>}
        {reloadRequired ? <p>Volvé a cargar el recorrido para comprobar tu cuenta y los permisos actuales.</p> : !active ? <>
          <div className="practice-intro">
            <div><p className="practice-overline">Imprenta de práctica</p>
              <h1>{complete ? "Recorrido completado" : progress.estado==="NUEVO" ? "Tu tutorial de "+role.toLocaleLowerCase("es") : "Retomá tu práctica"}</h1>
              <p>{complete ? "Podés volver a revisar lo que hiciste o empezar otro intento." : roleIntros[progress.recorrido]}</p>
              <p className="practice-caption">Vas a trabajar con un pedido, un catálogo y una vidriera ficticios. Tu avance se guarda en tu cuenta.</p>
              <div className="practice-actions">{complete ? <button className="practice-primary" onClick={()=>setReview(sequence[0][0])}>Revisar mi recorrido</button> :
                <button className="practice-primary" disabled={busy||!!retry} onClick={()=>act(progress.estado==="NUEVO"?"iniciar":"retomar")}>{progress.estado==="NUEVO"?"Empezar tutorial":"Retomar tutorial"}</button>}
                {progress.estado!=="NUEVO" && <button disabled={busy||!!retry} onClick={()=>setRestart(true)}>Reiniciar</button>}</div>
            </div><img src="/tutorial/taller.webp" alt="Muestras de impresión y papeles de color del taller"/>
          </div>
        </> : <>
          <div className="practice-step-head"><div>
            <p className="practice-overline">{review?"Paso completado":`Paso ${stepIndex+1} de ${sequence.length}`}</p>
            <h1 tabIndex={-1} ref={focusStep}>{title}</h1></div>
            <button disabled={busy||!!retry} onClick={()=>{
              if (review) {setReview(null);return;}
              act("pausar");
            }}>{review?"Volver a mi avance":"Pausar"}</button>
          </div>
          {review && <p className="practice-notice">Estás revisando este paso con las elecciones de tu intento.</p>}
          <div className="practice-scenario"><Scenario key={displayed+":"+progress.intento} recorrido={progress.recorrido} paso={displayed}
            elecciones={{...progress.elecciones,...editing}} permisos={progress.permisos} readOnly={!!review} disabled={(busy && inFlight.current!=="guardar")||!!retry||!!review}
            onChoice={(key,value)=>{if (!review && (editing[key]??progress.elecciones[key])!==value) act("guardar",{[key]:value});}}
            onComplete={choices=>{if (!review) act("completar",choices);}}/></div>
          {!review && !restart && !error && <TutorialHighlight selector={target} anchorKey={progress.recorrido+"-"+displayed}>
            <Instruction fallback={hint}/></TutorialHighlight>}
        </>}
      </section>
    </main>
    {restart && <RestartDialog close={()=>setRestart(false)} confirm={()=>act("reiniciar")}/>}
  </div>;
}
