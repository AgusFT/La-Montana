import {uuidPattern} from "./organization-types";
import {sessionHome, type Role} from "./roles";
import type {QuoteOptions} from "./quote-types";

export function cardId(value: unknown): string | undefined {
  return typeof value === "string" && uuidPattern.test(value) ? value.toLowerCase() : undefined;
}

export function cardPath(path: "/acceso" | "/registro" | "/cliente/cotizaciones/nueva", card?: unknown): string {
  const id = cardId(card);
  return id ? `${path}?ficha=${id}` : path;
}

export function accessDestination(profile: {rol: Role; debeCambiarContrasena: boolean}, card?: string, tutorial = false): string {
  const home = sessionHome(profile);
  if (tutorial && !card && home !== "/punto-retiro" && !profile.debeCambiarContrasena) return "/tutorial";
  return home === "/cliente" && cardId(card) ? cardPath("/cliente/cotizaciones/nueva", card) : home;
}

export function defaultPrintService(options: QuoteOptions | null, preferred?: string): string {
  if (!options?.disponible || !preferred) return "";
  return options.combinaciones.some(option => option.servicio === preferred) ? preferred : "";
}
