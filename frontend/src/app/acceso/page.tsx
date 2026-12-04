//#region ENCABEZADO · src/app/acceso/page.tsx
/*
 * ========================================================================
 * ARCHIVO: src/app/acceso/page.tsx
 * ========================================================================
 * FUNCIÓN
 * Presenta el inicio de sesión, comprueba el estado de instalación y deriva a las sesiones
 * existentes a su área. Explica cuándo todavía falta crear al propietario o activar la operación.
 *
 * ------------------------------------------------------------------------
 * COMPONENTES, FUNCIONES Y MÉTODOS DECLARADOS
 * Incluye funciones nombradas, auxiliares anidadas y callbacks asignados a un nombre. Ámbito ::
 * firma identifica funciones internas; el retorno se muestra cuando está declarado explícitamente.
 * - [export, default, async] AccessPage()
 *   Componente de página exportado por la ruta de Next.js.
 *
 * ------------------------------------------------------------------------
 * TIPOS DECLARADOS
 * - No declara tipos con nombre.
 *
 * ------------------------------------------------------------------------
 * VALORES DE MÓDULO Y REEXPORTACIONES
 * - dynamic [const, exportado].
 * ========================================================================
 */
//#endregion

import {installationRequired,operationPending} from "@/lib/installation-messages";
import {getSystemStatus} from "@/lib/system-status";
import { redirect } from "next/navigation";
import {cardId, accessDestination} from "@/lib/storefront-card";
import {getPublishedCard} from "@/lib/published-card";
import "./storefront-entry.css";
import { IdentityShell } from "@/components/identity-shell";
import { LoginForm } from "@/components/identity-forms";
import { getSession, getSetupState } from "@/lib/identity-server";

export const dynamic = "force-dynamic";
export default async function AccessPage({searchParams}: {searchParams: Promise<{alta?: string | string[]; ficha?: string | string[]; tutorial?: string | string[]}>}) {
  const query = await searchParams;
  const requestedCard = cardId(query.ficha);
  const tutorial = query.tutorial === "1" && !requestedCard;
  const [session, setup, status, card] = await Promise.all([getSession(), getSetupState(), tutorial ? null : getSystemStatus(), getPublishedCard(query.ficha)]);
  if (session.state === "authenticated") redirect(accessDestination(session.profile, requestedCard, tutorial));
  return <IdentityShell access title="Ingresá a La Montaña" description={card ? `Para cotizar «${card.nombre}» necesitás una cuenta de cliente.` : tutorial ? "Ingresá con tu cuenta para abrir tu tutorial de práctica." : "Accedé con tu usuario o correo y contraseña."}>
    {(!setup || session.state === "unavailable") && <p className="form-message error-message" role="alert">No pudimos verificar el estado del sistema. Si intentás ingresar, volveremos a comprobar la conexión.</p>}
    {setup?.requierePropietario ? <><p className="form-message error-message" role="alert">{installationRequired}</p><a className="refresh" href="/instalacion" data-action="new">Preparar instalación</a></> : <>{status?.ok&&!status.data.operacionDisponible&&<p className="empty-note">{operationPending}</p>}<LoginForm tutorial={tutorial} card={requestedCard} invite={query.alta === "1"}/></>}
  </IdentityShell>;
}
