"use client";

import {useEffect, useEffectEvent, useLayoutEffect, useRef, useState, type ReactNode} from "react";
import {createPortal} from "react-dom";

type Fragment = {id:string; title:string; text:string; action:boolean; resume:boolean; node:HTMLElement};
type Box = {x:number; y:number; width:number; height:number};
type Props = {fallback:string; saved:string|null; busy:boolean; onMove:(id:string)=>void; children:ReactNode};

function fragments(root: HTMLElement): Fragment[] {
  return Array.from(root.querySelectorAll<HTMLElement>("[data-guide-segment]"))
    .filter(node => node.getClientRects().length > 0)
    .map(node => ({
      id: node.dataset.guideSegment!, title: node.dataset.guideTitle!, text: node.dataset.guideText!,
      action: node.dataset.guideKind === "accion", resume: node.hasAttribute("data-guide-resume"), node,
    }));
}

// Mantener la indicación y el segmento juntos sin separar una etiqueta de su campo,
// insertar una tarjeta entre las celdas de una tabla ni desplazar columnas del formulario.
function insertionPoint(node: HTMLElement, root: HTMLElement): HTMLElement {
  let anchor = node;
  for (let parent = node.parentElement; parent && parent !== root; parent = parent.parentElement) {
    const style = getComputedStyle(parent);
    if (parent.matches("label,button,a,p,dl,ol,ul,table,figure,details:not([open])") ||
        style.display.includes("flex") && style.flexDirection.startsWith("row") ||
        style.display.includes("grid") && style.gridTemplateColumns.split(" ").length > 1) {
      anchor = parent;
    }
  }
  return anchor;
}

function spotlightBox(node: HTMLElement, origin: DOMRect, padding = 0): Box {
  const r = node.getBoundingClientRect();
  return {x:r.left-origin.left-padding, y:r.top-origin.top-padding, width:r.width+padding*2, height:r.height+padding*2};
}

function emphasized(text: string) {
  return text.split(/(\*\*[^*]+\*\*)/g).map((part, i) =>
    part.startsWith("**") && part.endsWith("**") ? <strong key={i}>{part.slice(2,-2)}</strong> : part);
}

function taskControl(node: HTMLElement) {
  const selector="button:not(:disabled),input:not(:disabled),select:not(:disabled),textarea:not(:disabled),a[href],summary";
  const fine = node.matches("[data-practice-target]") ? node : node.querySelector<HTMLElement>("[data-practice-target]");
  if (fine?.matches(selector)) return fine;
  return node.querySelector<HTMLElement>("[data-guide-control]:not(:disabled)") ??
    (node.matches(selector) ? node : node.querySelector<HTMLElement>(selector));
}

export function TutorialInstruction({fallback, saved, busy, onMove, children}: Props) {
  const scene = useRef<HTMLDivElement>(null);
  const heading = useRef<HTMLHeadingElement>(null);
  const [slot, setSlot] = useState<HTMLDivElement | null>(null);
  const [list, setList] = useState<Fragment[]>([]);
  const [expanded, setExpanded] = useState(true);
  const [light, setLight] = useState<{width:number; height:number; holes:Box[]} | null>(null);
  const [fine, setFine] = useState<HTMLElement|null>(null);
  const [fineHint, setFineHint] = useState("");
  const manual = useRef(false);
  const current = list.find(item => item.id === saved) ?? list.find(item => item.resume) ?? list[0];
  const index = list.indexOf(current);
  const next = list[index+1];
  const node = current?.node;
  const finish = node?.matches("[data-guide-next]") ? node : node?.querySelector<HTMLElement>("[data-guide-next]");

  useLayoutEffect(() => {
    const root = scene.current!;
    const mount = document.createElement("div");
    mount.className = "practice-guide-slot";
    root.prepend(mount);
    setSlot(mount);
    function scan() {
      const items = fragments(root);
      setList(old => items.length === old.length && items.every((it,i) => {
        const prev = old[i];
        return it.node===prev.node && it.id===prev.id && it.action===prev.action && it.resume===prev.resume && it.text===prev.text && it.title===prev.title;
      }) ? old : items);
    }
    scan();
    const observer = new MutationObserver(scan);
    observer.observe(root, {childList:true, subtree:true, attributes:true, attributeFilter:["data-guide-segment","data-guide-kind","data-guide-title","data-guide-text","data-guide-resume","open","hidden"]});
    return () => {observer.disconnect();mount.remove();};
  }, []);

  const reconcile = useEffectEvent((id:string) => onMove(id));
  useEffect(() => {
    if (current && saved!==current.id && !busy && current.node.isConnected) reconcile(current.id);
  }, [current, saved, busy]);

  useLayoutEffect(() => {
    const root = scene.current;
    if (!root || !slot || !node?.isConnected) return;
    const anchor = insertionPoint(node,root);
    anchor.before(slot);
    if (!expanded) return;
    node.setAttribute("data-guide-lit","");
    // El oscurecimiento queda dentro del escenario y no interfiere con Pausar o con el índice.
    const measure = () => {
      if (!node.isConnected || !slot.isConnected) return;
      const origin = root.getBoundingClientRect();
      setLight({width:origin.width,height:origin.height,holes:[spotlightBox(node,origin,3),spotlightBox(slot,origin,1)]});
    };
    measure();
    const resize = new ResizeObserver(measure);
    resize.observe(root);resize.observe(node);resize.observe(slot);
    window.addEventListener("resize",measure);
    root.addEventListener("load",measure,true);
    root.addEventListener("scroll",measure,true);
    return () => {
      resize.disconnect();window.removeEventListener("resize",measure);root.removeEventListener("load",measure,true);root.removeEventListener("scroll",measure,true);
      node.removeAttribute("data-guide-lit");
    };
  }, [slot,node,expanded]);

  useLayoutEffect(() => {
    const root = scene.current;
    if (!root || !expanded || !node || !slot) return;
    const muted:HTMLElement[]=[];
    function quiet(parent:HTMLElement) {
      for (const child of Array.from(parent.children)) {
        if (!(child instanceof HTMLElement) || child===node || child===slot || child.inert) continue;
        if (child.contains(node) || child.contains(slot)) quiet(child);
        else {child.inert=true;muted.push(child);}
      }
    }
    quiet(root);
    return () => {for(const child of muted) child.inert=false;};
  },[node,slot,expanded,list]);

  useLayoutEffect(() => {
    if (!node) return;
    function update() {
      const target = node!.matches("[data-practice-target]") ? node! : node!.querySelector<HTMLElement>("[data-practice-target]");
      setFine(target ?? null);setFineHint(target?.dataset.practiceHint || "");
    }
    update();
    const observer=new MutationObserver(update);
    observer.observe(node,{childList:true,subtree:true,attributes:true,attributeFilter:["data-practice-target","data-practice-hint"]});
    return ()=>observer.disconnect();
  },[node]);

  useEffect(() => {
    if (!node || !expanded) return;
    const target = current.action ? (taskControl(node) ?? node) : node;
    const description = target.getAttribute("aria-describedby");
    target.setAttribute("aria-describedby",[description,"tutorial-indicacion"].filter(Boolean).join(" "));
    return () => {
      if (description) target.setAttribute("aria-describedby",description);
      else target.removeAttribute("aria-describedby");
    };
  },[node,fine,expanded,current?.action]);

  useLayoutEffect(() => {
    if (!current || !expanded || !slot?.isConnected) return;
    const active = document.activeElement;
    if (!manual.current && active && current.node.contains(active)) return;
    if (manual.current) {
      const focus = current.action ? taskControl(current.node) : null;
      (focus ?? heading.current)?.focus({preventScroll:true});
    }
    manual.current=false;
    const rect=slot.getBoundingClientRect();
    if (rect.top < 0 || rect.bottom > window.innerHeight) slot.scrollIntoView({block:"start"});
  },[current?.id,slot,expanded]);

  function move(id:string) {manual.current=true;onMove(id);}

  function practice() {
    if (!node) return;
    const candidate = taskControl(node);
    const target=candidate ?? node;
    if (!candidate) target.tabIndex=-1;
    target.focus({preventScroll:true});
    target.scrollIntoView({block:"nearest"});
  }

  const card=<section className="practice-instruction" aria-label="Guía por segmentos">
    <div className="practice-instruction-head">
      <span className="practice-overline">{current ? `Segmento ${index+1} de ${list.length}` : "Guía de lectura"}</span>
      <button type="button" data-action="help" aria-controls="tutorial-explicacion" aria-expanded={expanded} onClick={()=>setExpanded(!expanded)}>
        {expanded?"Minimizar":"Mostrar explicación"}
      </button>
    </div>
    <div id="tutorial-explicacion" hidden={!expanded}>
      <h2 ref={heading} tabIndex={-1} aria-describedby="tutorial-indicacion">{current?.title ?? "Cómo leer este panel"}</h2>
      <p id="tutorial-indicacion" aria-live="polite">{emphasized(current?.text ?? fallback)}</p>
      {current?.action && fineHint && fineHint!==current.text && <p className="practice-field-hint">{emphasized(fineHint)}</p>}
      {current && <nav aria-label="Navegación de segmentos">
        {index>0 && <button type="button" disabled={busy} onClick={()=>move(list[index-1].id)}>Anterior</button>}
        {current.action && !finish ? <button type="button" className="practice-guide-main" onClick={practice}>Ir a la tarea</button> :
          (next || finish) && <button type="button" className="practice-guide-main" disabled={busy}
            onClick={()=>next ? move(next.id) : finish?.click()}>Siguiente</button>}
      </nav>}
    </div>
  </section>;

  return <div ref={scene} className="practice-scenario">
    {children}
    {slot && createPortal(card,slot)}
    {expanded && node && light && <svg className="practice-shade" aria-hidden="true" focusable="false"
      viewBox={`0 0 ${light.width} ${light.height}`} preserveAspectRatio="none">
      <defs><mask id="practice-light" maskUnits="userSpaceOnUse" x="0" y="0" width="100%" height="100%">
        <rect width="100%" height="100%" fill="white"/>
        {light.holes.map((b,i)=><rect key={i} {...b} fill="black" rx="6"/>)}
      </mask></defs>
      <rect width="100%" height="100%" mask="url(#practice-light)" fill="currentColor"/>
    </svg>}
  </div>;
}
