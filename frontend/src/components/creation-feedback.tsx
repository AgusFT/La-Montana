"use client";

import { useEffect, useId, useRef, useState, useTransition } from "react";
import { useRouter } from "next/navigation";

function reveal(element: HTMLElement) {
  element.focus({ preventScroll: true });
  element.scrollIntoView({ block: "start", behavior: window.matchMedia("(prefers-reduced-motion: reduce)").matches ? "instant" : "smooth" });
}

type Failure = { reason: string; field?: HTMLElement | null };

export function useCreationFeedback(kind: "usuario" | "sucursal") {
  const router = useRouter();
  const [refreshing, startRefresh] = useTransition();
  const [created, setCreated] = useState<{ name: string; cardId: string } | null>(null);
  const [accepted, setAccepted] = useState(false);
  const [failure, setFailure] = useState<Failure | null>(null);
  const dialog = useRef<HTMLDialogElement>(null);
  const alert = useRef<HTMLDivElement>(null);
  const id = useId();
  const user = kind === "usuario";
  const listing = user ? "Usuarios registrados" : "Sucursales registradas";

  useEffect(() => {
    if (!failure || !alert.current) return;
    reveal(alert.current);
    const field = failure.field;
    if (field) {
      field.setAttribute("aria-invalid", "true");
      field.setAttribute("aria-errormessage", id + "-error");
      return () => {
        field.removeAttribute("aria-invalid");
        field.removeAttribute("aria-errormessage");
      };
    }
  }, [failure, id]);

  useEffect(() => {
    if (!created) return;
    if (!accepted) {
      if (dialog.current && !dialog.current.open) dialog.current.showModal();
      return;
    }
    const card = document.getElementById(created.cardId);
    const heading = document.getElementById(user ? "employees-heading" : "branches-heading");
    const destination = card ?? heading;
    if (destination) reveal(destination);
    if (card || !refreshing) setCreated(null);
  }, [created, accepted, refreshing, user]);

  async function success(response: Response, name: string) {
    const entry = await response.json().catch(() => null);
    setAccepted(false);
    setCreated({ name, cardId: (user ? "cuenta-" : "sucursal-") + entry?.codigoPublico });
    startRefresh(() => router.refresh());
  }

  return {
    success,
    fail: (reason: string, field?: HTMLElement | null) => setFailure({ reason, field }),
    clear: () => setFailure(null),
    error: failure && <div className="creation-error" role="alert" tabIndex={-1} ref={alert}>
      <strong>No se pudo crear {user ? "el usuario" : "la sucursal"}.</strong>
      <p id={id + "-error"}>{failure.reason}</p>
      {failure.field && <button data-action="edit" type="button" onClick={() => {
        if (!failure.field) return;
        const details = failure.field.closest("details");
        if (details) details.open = true;
        reveal(failure.field);
      }}>Ir al campo</button>}
    </div>,
    modal: created && !accepted && <dialog ref={dialog} className="creation-success" aria-labelledby={id + "-title"} aria-describedby={id + "-hint"} onClose={() => setAccepted(true)}>
      <svg width="48" height="48" viewBox="0 0 48 48" aria-hidden="true"><circle cx="24" cy="24" r="23" fill="var(--ui-success-bg, #e2f5e9)"/><path d="m14 24 7 7 13-14" fill="none" stroke="var(--ui-success-text, #237b50)" strokeWidth="3.5" strokeLinecap="round" strokeLinejoin="round"/></svg>
      <h2 id={id + "-title"}>Creaste {user ? "el usuario" : "la sucursal"} “{created.name}” correctamente.</h2>
      <p id={id + "-hint"}>Al tocar OK vas a ver su ficha en {listing}.</p>
      <button type="button" className="admin-button" autoFocus onClick={() => dialog.current?.close()}>OK</button>
    </dialog>
  };
}
