//#region ENCABEZADO · src/app/cliente/cotizaciones/nueva/page.tsx
/*
 * ========================================================================
 * ARCHIVO: src/app/cliente/cotizaciones/nueva/page.tsx
 * ========================================================================
 * FUNCIÓN
 * Presenta el formulario de nueva cotización y permite partir de una solicitud de corrección
 * cuando la navegación proporciona ese contexto.
 *
 * ------------------------------------------------------------------------
 * COMPONENTES, FUNCIONES Y MÉTODOS DECLARADOS
 * Incluye funciones nombradas, auxiliares anidadas y callbacks asignados a un nombre. Ámbito ::
 * firma identifica funciones internas; el retorno se muestra cuando está declarado explícitamente.
 * - [export, default, async] NewQuotePage({searchParams}:
 *   {searchParams:Promise<{reemplaza?:string;archivo?:string;pedido?:string;solicitud?:string}>})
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

import {ClientPageFrame} from "@/components/client-page-frame";
import {QuoteForm} from "@/components/quote-form";
import {uuidPattern} from "@/lib/organization-types";
import {notFound} from "next/navigation";
import {cardId} from "@/lib/storefront-card";
import {getPublishedCard} from "@/lib/published-card";
export const dynamic="force-dynamic";
type Query = {reemplaza?:string; archivo?:string; pedido?:string; solicitud?:string; ficha?:string | string[]};
export default async function NewQuotePage({searchParams}: {searchParams: Promise<Query>}) {
  const {reemplaza, archivo, pedido, solicitud, ficha} = await searchParams;
  if ((pedido || solicitud) && (!pedido || !solicitud || !reemplaza || !uuidPattern.test(pedido) || !uuidPattern.test(solicitud))) notFound();
  if (reemplaza && !uuidPattern.test(reemplaza) || archivo && (!reemplaza || !uuidPattern.test(archivo))) notFound();

  // Correcciones y reemplazos conservan el trabajo de origen.
  const card = !reemplaza && ficha ? await getPublishedCard(ficha) : null;

  const description = card ? `Elegiste «${card.nombre}». Seleccioná tus PDF para preparar la cotización.`
    : ficha && !reemplaza ? "Ya no pudimos encontrar esa ficha publicada. Podés preparar una cotización eligiendo el servicio en el portal."
    : "Seleccioná los PDF y completá las opciones para obtener una cotización.";
  return <ClientPageFrame title={pedido ? "Cotizar una corrección" : "Crear nuevo pedido"} description={description} active="new" loginCard={!reemplaza ? cardId(ficha) : undefined}>
    <QuoteForm replaces={reemplaza} inspectedFile={archivo} correction={pedido && solicitud ? {pedido, solicitud} : undefined}
      preferredService={card?.servicio ?? undefined}/>
  </ClientPageFrame>;
}
