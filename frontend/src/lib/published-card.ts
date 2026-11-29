import "server-only";
import {cardId} from "./storefront-card";
import {getPublicWebsite} from "./website-server";

export async function getPublishedCard(value: unknown) {
  const id = cardId(value);
  if (!id) return null;
  const site = await getPublicWebsite();
  const content = site?.contenido;
  if (!content?.secciones.includes("CATALOGO")) return null;
  const card = content.fichas.find(item => item.visible && item.codigo.toLowerCase() === id);
  if (!card) return null;
  const service = site?.precios?.[card.codigo]?.servicio;
  return service ? {...card, servicio: service} : card;
}
