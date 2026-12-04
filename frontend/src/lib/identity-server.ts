//#region ENCABEZADO · src/lib/identity-server.ts
/*
 * ========================================================================
 * ARCHIVO: src/lib/identity-server.ts
 * ========================================================================
 * FUNCIÓN
 * Consulta el estado de instalación y la sesión desde Next.js, valida el perfil recibido y
 * distingue sesión anónima de indisponibilidad del backend.
 *
 * ------------------------------------------------------------------------
 * COMPONENTES, FUNCIONES Y MÉTODOS DECLARADOS
 * Incluye funciones nombradas, auxiliares anidadas y callbacks asignados a un nombre. Ámbito ::
 * firma identifica funciones internas; el retorno se muestra cuando está declarado explícitamente.
 * - [async] getIdentityResource(path: "setup/estado" | "auth/me", cookie?: string)
 * - [export, async] getSetupState(): Promise<SetupState | null>
 * - [export, async] getSession(): Promise<{ state: "authenticated"; profile: Profile } | { state:
 *   "anonymous" | "unavailable" }>
 *
 * ------------------------------------------------------------------------
 * TIPOS DECLARADOS
 * - SetupState (tipo).
 * - Profile (tipo).
 * ========================================================================
 */
//#endregion

import "server-only";
import { isRole, type Role } from "@/lib/roles";
import { cookies } from "next/headers";

export type SetupState = { requierePropietario: boolean; altaHabilitada: boolean };
export type Profile = { codigoPublico: string; nombre: string; apellido: string; correo: string; rol: Role; correoVerificado: boolean; debeCambiarContrasena: boolean; correoLocal?: boolean; propietario?: boolean; puntoRetiro?: boolean; repartidor?: boolean };

async function getIdentityResource(path: "setup/estado" | "auth/me", cookie?: string) {
  const base = process.env.BACKEND_INTERNAL_URL;
  if (!base) return null;
  try {
    return await fetch(`${base.replace(/\/+$/, "")}/api/${path}`, {
      headers: cookie ? { Cookie: cookie } : undefined,
      cache: "no-store", signal: AbortSignal.timeout(8000), redirect: "error",
    });
  } catch { return null; }
}

export async function getSetupState(): Promise<SetupState | null> {
  try {
    const response = await getIdentityResource("setup/estado");
    if (!response?.ok) return null;
    const data = await response.json();
    return typeof data?.requierePropietario === "boolean" && typeof data?.altaHabilitada === "boolean"
      ? { requierePropietario: data.requierePropietario, altaHabilitada: data.altaHabilitada }
      : null;
  } catch { return null; }
}

export async function getSession(): Promise<{ state: "authenticated"; profile: Profile } | { state: "anonymous" | "unavailable" }> {
  try {
    const response = await getIdentityResource("auth/me", (await cookies()).toString());
    if (response?.status === 401) return { state: "anonymous" };
    if (!response?.ok) return { state: "unavailable" };
    const data = await response.json();
    if ((data?.puntoRetiro!==undefined&&typeof data.puntoRetiro!=="boolean") || (data?.repartidor!==undefined&&typeof data.repartidor!=="boolean") || !isRole(data?.rol) || typeof data.correoVerificado !== "boolean" || typeof data.debeCambiarContrasena !== "boolean" || ![data.codigoPublico, data.nombre, data.apellido, data.correo].every(v => typeof v === "string")) {
      return { state: "unavailable" };
    }
    return { state: "authenticated", profile: data as Profile };
  } catch { return { state: "unavailable" }; }
}
