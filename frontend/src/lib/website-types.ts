//#region ENCABEZADO · src/lib/website-types.ts
/*
 * ========================================================================
 * ARCHIVO: src/lib/website-types.ts
 * ========================================================================
 * FUNCIÓN
 * Define y valida contenido, fichas, imágenes, borrador, publicación, estado público y revisión
 * del sitio web configurable.
 *
 * ------------------------------------------------------------------------
 * COMPONENTES, FUNCIONES Y MÉTODOS DECLARADOS
 * Incluye funciones nombradas, auxiliares anidadas y callbacks asignados a un nombre. Ámbito ::
 * firma identifica funciones internas; el retorno se muestra cuando está declarado explícitamente.
 * - record(v: unknown): v is Record<string,unknown>
 * - id(v: unknown)
 * - optionalId(v: unknown)
 * - integer(v: unknown)
 * - optionalText, referenceQuantity, isPrice e isPriceMap validan atributos opcionales y tarifas.
 * - [export] isSiteOptions(v: unknown): v is SiteOptions
 * - [export] normalizedWhatsapp(value: string): string | null
 * - [export] differingSiteFields(local: SiteContent, saved: SiteContent): string[]
 * - [export] isSiteContent(v: unknown): v is SiteContent
 *   Validador de datos recibidos en tiempo de ejecución.
 * - [export] isSitePublication(v: unknown): v is SitePublication
 *   Validador de datos recibidos en tiempo de ejecución.
 * - [export] isSiteState(v: unknown): v is SiteState
 *   Validador de datos recibidos en tiempo de ejecución.
 * - [export] isSitePublic(v: unknown): v is SitePublic
 *   Validador de datos recibidos en tiempo de ejecución.
 * - [export] isSiteReview(v: unknown): v is SiteReview
 *   Validador de datos recibidos en tiempo de ejecución.
 *
 * ------------------------------------------------------------------------
 * TIPOS DECLARADOS
 * - SitePrice, SitePrices, SiteOptions y SitePermissions (tipos).
 * - SiteImage (tipo).
 * - SiteCard (tipo).
 * - SiteSection (tipo).
 * - SiteContent (tipo).
 * - SiteDraft (tipo).
 * - SitePublication (tipo).
 * - SiteState (tipo).
 * - SitePublic (tipo).
 * - SiteReview (tipo).
 *
 * ------------------------------------------------------------------------
 * VALORES DE MÓDULO Y REEXPORTACIONES
 * - sectionLabels [const, exportado].
 * ========================================================================
 */
//#endregion

import {uuidPattern} from "./organization-types";

export type SitePrice = {importe: string; moneda: "ARS"; unidad: string; variante: string; servicio?: string};
export type SitePrices = Record<string, SitePrice>;
export type SitePermissions = {publicar: boolean; carpeta: boolean};
export type SiteOptions = {
  servicios: {codigoPublico: string; nombre: string; tipo: "IMPRESION" | "TERMINACION"}[];
  tarifas: (SitePrice & {referencia: string})[];
};
export type SiteImage={codigo:string;alternativo:string};
export type SiteCard={codigo:string;tipo:"PRODUCTO"|"SERVICIO";nombre:string;descripcion:string;servicio:string|null;referenciaPrecio?:string|null;cantidadReferencia?:number|null;imagenes:SiteImage[];orden:number;visible:boolean};
export type SiteSection="PORTADA"|"CATALOGO"|"CONTACTO";
export type SiteContent={nombre:string;titulo:string;descripcion:string;logo:string|null;logoAlt:string;portada:string|null;portadaAlt:string;correo:string;telefono:string;direccion:string;whatsapp?:string|null;secciones:SiteSection[];fichas:SiteCard[]};
export type SiteDraft={version:number;contenido:SiteContent;carpeta:string;actualizadaEn:string};
export type SitePublication={codigo:string;numero:number;versionBorrador:number;autor:string;publicadaEn:string};
export type SiteState={permisos:SitePermissions;precios:SitePrices;borrador:SiteDraft;publicada:SitePublication|null};
export type SitePublic={precios?:SitePrices;configurada:boolean;version:number|null;publicadaEn:string|null;contenido:SiteContent|null};
export type SiteReview={version:number;publicable:boolean;pendientes:string[];fichasVisibles:number;imagenes:number};
const record=(v:unknown):v is Record<string,unknown>=>!!v&&typeof v==="object"&&!Array.isArray(v);
const id=(v:unknown)=>typeof v==="string"&&uuidPattern.test(v);
const optionalId=(v:unknown)=>v===null||id(v);
const integer=(v:unknown)=>typeof v==="number"&&Number.isSafeInteger(v)&&v>=0;
function optionalText(v: unknown) { return v === undefined || v === null || typeof v === "string"; }
function referenceQuantity(v: unknown) { return v == null || typeof v === "number" && Number.isInteger(v) && v >= 1 && v <= 10000; }
function isPrice(v:unknown):v is SitePrice {
  return record(v) && v.moneda === "ARS" && typeof v.importe === "string" && /^\d+(?:\.\d{1,2})?$/.test(v.importe)
    && typeof v.unidad === "string" && typeof v.variante === "string" && (v.servicio === undefined || id(v.servicio));
}
function isPriceMap(v:unknown): v is SitePrices { return record(v) && Object.entries(v).every(([key,p]) => id(key) && isPrice(p)); }
export function isSiteOptions(v: unknown): v is SiteOptions {
  return record(v) && Array.isArray(v.servicios) && v.servicios.every(s => record(s) && id(s.codigoPublico) && typeof s.nombre === "string" && (s.tipo === "IMPRESION" || s.tipo === "TERMINACION"))
    && Array.isArray(v.tarifas) && v.tarifas.every(t => record(t) && typeof t.referencia === "string" && t.referencia.length > 0 && isPrice(t));
}
export function normalizedWhatsapp(value: string): string | null {
  const digits = value.trim().replace(/[\s().-]/g, "");
  if (!value.trim()) return "";
  return /^\+?[1-9]\d{6,14}$/.test(digits) ? digits.replace(/^\+/, "") : null;
}
export function differingSiteFields(local: SiteContent, saved: SiteContent): string[] {
  const changes: string[] = [];
  const fields = {nombre:"Nombre público",titulo:"Título",descripcion:"Descripción",logo:"Logotipo",logoAlt:"Descripción del logotipo",portada:"Imagen de portada",portadaAlt:"Descripción de la imagen de portada",correo:"Correo",telefono:"Teléfono",direccion:"Dirección",whatsapp:"WhatsApp"} as const;
  for (const key of Object.keys(fields) as (keyof typeof fields)[]) {
    if ((local[key] ?? "") !== (saved[key] ?? "")) changes.push(fields[key]);
  }
  if(local.secciones.join(",") !== saved.secciones.join(",")) changes.push("Secciones y orden");
  const savedCards=new Map(saved.fichas.map(f=>[f.codigo,f]));
  for(const card of local.fichas){
    const other=savedCards.get(card.codigo);
    const different = !other || (["nombre","descripcion","tipo","servicio","orden","visible"] as const).some(k=>card[k]!==other[k])
      || (card.referenciaPrecio || "") !== (other.referenciaPrecio || "") || (card.cantidadReferencia ?? 1) !== (other.cantidadReferencia ?? 1)
      || card.imagenes.length !== other.imagenes.length || card.imagenes.some((image,i)=>image.codigo!==other.imagenes[i].codigo || image.alternativo!==other.imagenes[i].alternativo);
    if(different) changes.push(`Ficha «${card.nombre||other?.nombre||"sin nombre"}»`);
    savedCards.delete(card.codigo);
  }
  for(const card of savedCards.values()) changes.push(`Ficha «${card.nombre||"sin nombre"}» presente sólo en la versión guardada`);
  return changes;
}
export function isSiteContent(v:unknown):v is SiteContent{return record(v)&&optionalText(v.whatsapp)&&["nombre","titulo","descripcion","logoAlt","portadaAlt","correo","telefono","direccion"].every(k=>typeof v[k]==="string")&&optionalId(v.logo)&&optionalId(v.portada)&&Array.isArray(v.secciones)&&v.secciones.every(s=>["PORTADA","CATALOGO","CONTACTO"].includes(s))&&Array.isArray(v.fichas)&&v.fichas.every(f=>record(f)&&id(f.codigo)&&["PRODUCTO","SERVICIO"].includes(String(f.tipo))&&typeof f.nombre==="string"&&typeof f.descripcion==="string"&&optionalId(f.servicio)&&optionalText(f.referenciaPrecio)&&referenceQuantity(f.cantidadReferencia)&&integer(f.orden)&&typeof f.visible==="boolean"&&Array.isArray(f.imagenes)&&f.imagenes.every(i=>record(i)&&id(i.codigo)&&typeof i.alternativo==="string"));}
export function isSitePublication(v:unknown):v is SitePublication{return record(v)&&id(v.codigo)&&integer(v.numero)&&integer(v.versionBorrador)&&typeof v.autor==="string"&&typeof v.publicadaEn==="string";}
export function isSiteState(v:unknown):v is SiteState{return record(v)&&isPriceMap(v.precios)&&record(v.permisos)&&typeof v.permisos.publicar==="boolean"&&typeof v.permisos.carpeta==="boolean"&&record(v.borrador)&&integer(v.borrador.version)&&isSiteContent(v.borrador.contenido)&&typeof v.borrador.carpeta==="string"&&typeof v.borrador.actualizadaEn==="string"&&(v.publicada===null||isSitePublication(v.publicada));}
export function isSitePublic(v:unknown):v is SitePublic{return record(v)&&(v.precios===undefined||isPriceMap(v.precios))&&typeof v.configurada==="boolean"&&(v.configurada?integer(v.version)&&typeof v.publicadaEn==="string"&&isSiteContent(v.contenido):v.version===null&&v.publicadaEn===null&&v.contenido===null);}
export function isSiteReview(v:unknown):v is SiteReview{return record(v)&&integer(v.version)&&typeof v.publicable==="boolean"&&integer(v.fichasVisibles)&&integer(v.imagenes)&&Array.isArray(v.pendientes)&&v.pendientes.every(p=>typeof p==="string");}
export const sectionLabels:Record<SiteSection,string>={PORTADA:"Portada",CATALOGO:"Productos y servicios",CONTACTO:"Contacto"};
