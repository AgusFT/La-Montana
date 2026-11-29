"use client";

import {useEffect, useRef, useState, type ReactNode} from "react";

export function TutorialInstruction({fallback, children}: {fallback: string; children: ReactNode}) {
  const scene = useRef<HTMLDivElement>(null);
  const [expanded, setExpanded] = useState(true);
  const [target, setTarget] = useState<HTMLElement | null>(null);
  const [hint, setHint] = useState(fallback);

  useEffect(() => {
    const root = scene.current;
    if (!root) return;
    function update() {
      const next = root?.querySelector<HTMLElement>("[data-practice-target]") ?? null;
      setTarget(next);
      setHint(next?.dataset.practiceHint || fallback);
    }
    update();
    const observer = new MutationObserver(update);
    observer.observe(root, {subtree: true, childList: true, attributes: true, attributeFilter: ["data-practice-target", "data-practice-hint"]});
    return () => observer.disconnect();
  }, [fallback]);

  useEffect(() => {
    if (!target || !expanded) return;
    const description = target.getAttribute("aria-describedby");
    target.setAttribute("aria-describedby", [description, "tutorial-indicacion"].filter(Boolean).join(" "));
    return () => {
      if (description) target.setAttribute("aria-describedby", description);
      else target.removeAttribute("aria-describedby");
    };
  }, [target, expanded]);

  function locate() {
    if (!target) return;
    if (!target.matches("button, a[href], input, select, textarea, summary, [tabindex]")) target.tabIndex = -1;
    target.focus({preventScroll: true});
    target.scrollIntoView({block: "start", inline: "nearest"});
  }

  return <>
    <div className="practice-instruction">
      <div className="practice-instruction-head">
        <strong>Indicación del tutorial</strong>
        <button type="button" aria-expanded={expanded} aria-controls="tutorial-explicacion" onClick={() => setExpanded(!expanded)}>
          {expanded ? "Minimizar" : "Mostrar explicación"}
        </button>
      </div>
      <div id="tutorial-explicacion" hidden={!expanded}>
        <p id="tutorial-indicacion" aria-live="polite">{hint}</p>
        {target && <button type="button" onClick={locate}>Ubicar en la práctica</button>}
      </div>
    </div>
    <div ref={scene} className="practice-scenario" data-guided={expanded}>{children}</div>
  </>;
}
