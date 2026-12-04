//#region ENCABEZADO · src/app/registro/page.tsx
/*
 * ========================================================================
 * ARCHIVO: src/app/registro/page.tsx
 * ========================================================================
 * FUNCIÓN
 * Comprueba que exista propietario antes de mostrar el registro de clientes y explica si la
 * operación de la imprenta sigue pendiente de configuración.
 *
 * ------------------------------------------------------------------------
 * COMPONENTES, FUNCIONES Y MÉTODOS DECLARADOS
 * Incluye funciones nombradas, auxiliares anidadas y callbacks asignados a un nombre. Ámbito ::
 * firma identifica funciones internas; el retorno se muestra cuando está declarado explícitamente.
 * - [export, default, async] RegistrationPage()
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

import { redirect } from "next/navigation";
import {cardId, accessDestination, cardPath} from "@/lib/storefront-card";
import {getPublishedCard} from "@/lib/published-card";
import { IdentityShell } from "@/components/identity-shell";
import { RegistrationForm } from "@/components/identity-forms";
import {operationPending} from "@/lib/installation-messages";
import {getSystemStatus} from "@/lib/system-status";
import { getSession, getSetupState } from "@/lib/identity-server";

export const dynamic = "force-dynamic";
export default async function RegistrationPage({searchParams}: {searchParams: Promise<{ficha?: string | string[]}>}) {
  const query = await searchParams;
  const requestedCard = cardId(query.ficha);
  const [session, setup, status, card] = await Promise.all([getSession(), getSetupState(), getSystemStatus(), getPublishedCard(query.ficha)]);
  if (setup?.requierePropietario) redirect(cardPath("/acceso", requestedCard));
  if (session.state === "authenticated") redirect(accessDestination(session.profile, requestedCard));
  return <IdentityShell access title="Creá tu cuenta" description={card ? `Creá tu cuenta para cotizar «${card.nombre}».` : "Registrate como cliente particular de La Montaña."}>{!setup?<p className="form-message error-message" role="alert">No pudimos comprobar si el registro está habilitado. <a href={cardPath("/registro", query.ficha)} data-action="retry">Volver a intentar</a></p>:<>{status.ok&&!status.data.operacionDisponible&&<p className="empty-note">{operationPending}</p>}<RegistrationForm card={requestedCard}/></>}</IdentityShell>;
}
