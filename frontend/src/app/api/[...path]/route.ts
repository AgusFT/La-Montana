//#region ENCABEZADO · src/app/api/[...path]/route.ts
/*
 * ========================================================================
 * ARCHIVO: src/app/api/[...path]/route.ts
 * ========================================================================
 * FUNCIÓN
 * Actúa como proxy de la API del backend con rutas y métodos permitidos explícitamente. Controla
 * solicitudes, cabeceras, cookies, tamaño y contenido, y traduce errores de comunicación sin
 * exponer la dirección interna.
 *
 * ------------------------------------------------------------------------
 * COMPONENTES, FUNCIONES Y MÉTODOS DECLARADOS
 * Incluye funciones nombradas, auxiliares anidadas y callbacks asignados a un nombre. Ámbito ::
 * firma identifica funciones internas; el retorno se muestra cuando está declarado explícitamente.
 * - error(status: number, mensaje: string, headers?: Headers)
 * - [async] proxy(request: Request, context: { params: Promise<{ path: string[] }> })
 *
 * ------------------------------------------------------------------------
 * TIPOS DECLARADOS
 * - No declara tipos con nombre.
 *
 * ------------------------------------------------------------------------
 * VALORES DE MÓDULO Y REEXPORTACIONES
 * - allowed [const].
 * - dynamic [const, exportado].
 * - GET [const, exportado].
 * - POST [const, exportado].
 * - PUT [const, exportado].
 * ========================================================================
 */
//#endregion

import { uuidPattern } from "@/lib/organization-types";

const allowed: Record<string, readonly string[]> = {
  "tutorial": ["GET", "POST"],
  "admin/soporte": ["GET", "POST"], "admin/soporte/autorizar": ["POST"], "admin/soporte/revocar": ["POST"], "admin/soporte/rotar": ["POST"],
  "setup/estado": ["GET"], "auth/csrf": ["GET"], "auth/me": ["GET"],
  "setup/propietario": ["POST"], "auth/login": ["POST"], "auth/logout": ["POST"], "auth/registro": ["POST"],
  "admin/pagina-web": ["GET"], "admin/pagina-web/borrador": ["PUT"], "admin/pagina-web/revision": ["GET"], "admin/pagina-web/publicar": ["POST"], "publico/pagina-web": ["GET"],
  "admin/pedidos": ["GET"], "admin/preparacion": ["GET"], "sistema/estado": ["GET"], "sistema/entorno": ["GET"],
  "cliente/pedidos/resumen": ["GET"],
  "admin/sucursales/disponibilidad": ["GET"], "admin/sucursales/ubicaciones": ["GET"], "admin/sucursales": ["GET", "POST"], "admin/empleados": ["GET", "POST"], "admin/administradores":["GET"],
  "admin/catalogo": ["GET"], "admin/catalogo/papeles-predefinidos": ["POST"], "admin/catalogo/papeles-predefinidos/habilitar-todos": ["POST"], "admin/catalogo/papeles-personalizados": ["POST"], "admin/catalogo/papeles-habilitados": ["PUT"], "admin/catalogo/formatos": ["POST"], "admin/catalogo/papeles": ["POST"], "admin/catalogo/servicios": ["POST"], "admin/catalogo/revisiones": ["POST"],
  "admin/puntos-entrega/disponibilidad": ["GET"],
  "admin/red-puntos": ["GET","POST"],
  "admin/configuracion": ["GET"], "admin/configuracion/borradores": ["POST"],
  "punto/rendiciones":["GET","POST"],"punto/finanzas/verificar":["POST"],"admin/finanzas-puntos":["GET"],"admin/caja/resumen":["GET"],
  "admin/finanzas-puntos/revisiones":["POST"],"admin/finanzas-puntos/historial":["GET"],"admin/finanzas-puntos/configuracion":["GET","POST"],
  "punto/contexto":["GET"],"punto/finanzas":["GET"],"punto/movimientos":["GET"],"punto/pedidos/buscar":["POST"],"punto/recibir":["POST"],"admin/puntos-entrega/cuentas":["GET"],
  "operacion/contexto": ["GET"], "auth/contrasena": ["POST"],
  "operacion/impresoras": ["GET"],
  "operacion/impresoras/conexiones-locales": ["GET"], "operacion/puntos-entrega/disponibilidad": ["GET"],
  "operacion/entregas/lotes": ["POST"],
  "operacion/repartidores": ["GET"],
  "rider/recorridos": ["GET"], "rider/recorridos/activo": ["GET"], "admin/reparto/propio": ["POST"],
  "auth/correo/solicitar": ["POST"], "auth/correo/confirmar": ["POST"],
  "auth/recuperacion/solicitar": ["POST"], "auth/recuperacion/confirmar": ["POST"],
};
export const dynamic = "force-dynamic";

function error(status: number, mensaje: string, headers?: Headers) {
  const resultHeaders = headers ?? new Headers();
  resultHeaders.set("Cache-Control", "no-store");
  resultHeaders.set("Content-Type", "application/json");
  return Response.json({ mensaje }, { status, headers: resultHeaders });
}

const maxUploadBytes = 10 * 1024 * 1024;

async function readUpload(request: Request, name: string, limite=maxUploadBytes) {
  const reader = request.body?.getReader();
  if (!reader) return error(400, `Falta ${name}.`);
  const chunks: Uint8Array[] = [];
  let size = 0;
  try {
    for (;;) {
      const chunk = await reader.read();
      if (chunk.done) break;
      size += chunk.value.length;
      if (size > limite) {
        await reader.cancel();
        return error(413, limite===maxUploadBytes ? "El archivo supera el máximo de 10 MiB." : "La solicitud supera el tamaño permitido.");
      }
      chunks.push(chunk.value);
    }
  } finally {
    reader.releaseLock();
  }
  const result = new Uint8Array(size);
  let offset = 0;
  for (const chunk of chunks) {
    result.set(chunk, offset);
    offset += chunk.length;
  }
  return result;
}

async function proxy(request: Request, context: { params: Promise<{ path: string[] }> }) {
  const { path } = await context.params;
  const route = path.join("/");
  if (process.env.LM_PUBLIC_ORIGIN && ["instalador","setup"].includes(path[0])) return error(404,"Ruta privada de instalación.");
  const webhook = path.length===3 && path[0]==="mercado-pago" && path[1]==="avisos" && uuidPattern.test(path[2]);
  const mpAccount = route==="admin/mercado-pago/recuperaciones" ? ["GET"] : route==="admin/mercado-pago" ? ["GET","POST"] : ["activar","desconectar"].some(action=>route==="admin/mercado-pago/"+action) ? ["POST"] : null;
  const mpOrder = path.length===4 && ["cliente","admin"].includes(path[0]) && path[1]==="mercado-pago" && uuidPattern.test(path[2]) && (path[0]==="cliente"?path[3]==="checkout":["devolver","conciliar","cancelar","resolver","descartar-devolucion"].includes(path[3]));
  const configDraft = path[0] === "admin" && path[1] === "configuracion" && path[2] === "borradores" && uuidPattern.test(path[3] ?? "");
  const resourceMethods = configDraft && path.length === 5 && ["recursos", "entrega"].includes(path[4]) ? ["PUT"]
    : configDraft && path.length === 5 && path[4] === "impresoras" ? ["POST"]
    : configDraft && path.length === 6 && path[4] === "impresoras" && path[5] === "recuperar-vigentes" ? ["POST"]
    : configDraft && path[4] === "impresoras" && uuidPattern.test(path[5] ?? "") && path.length === 6 ? ["PUT"]
    : configDraft && path[4] === "impresoras" && uuidPattern.test(path[5] ?? "") && path.length === 7 && ["estado", "retirar"].includes(path[6]) ? ["POST"] : null;
  const deliveryMethods = configDraft && path.length === 6 && path[4] === "entrega" ? path[5] === "validacion" ? ["GET"] : path[5] === "simular" ? ["POST"] : null : null;
  const pointMethods = configDraft && path[4] === "entrega" && ["puntos", "zonas"].includes(path[5]) ? path.length === 6 ? ["POST"] : path.length === 7 && uuidPattern.test(path[6]) ? ["PUT"] : null : null;
  const activationMethods = configDraft && path.length === 6 && ["activacion","programacion"].includes(path[4]) && ["solicitar","confirmar","revocar"].includes(path[5]) ? ["POST"] : null;
  const reviewMethods = configDraft && path[4] === "revision" ? path.length === 5 ? ["GET"] : path.length === 6 && ["simular","confirmar"].includes(path[5]) ? ["POST"] : null : null;
  const availabilityMethods = path.length === 4 && path[0] === "admin" && ["puntos-entrega", "sucursales"].includes(path[1]) && path[2] === "disponibilidad" && uuidPattern.test(path[3]) ? ["PUT"] : null;
  const scheduleCancellation = configDraft && path.length === 7 && path[4] === "programacion" && path[5] === "cancelacion" && ["solicitar","confirmar","revocar"].includes(path[6]) ? ["POST"] : null;
  const scheduledReview = configDraft && path.length === 6 && path[4] === "programacion" && path[5] === "revision" ? ["GET"] : null;
  const scheduledActivation = configDraft && path.length === 7 && path[4] === "programacion" && path[5] === "activacion" && ["solicitar","confirmar","revocar"].includes(path[6]) ? ["POST"] : null;
  const historyMethods = path[0]==="admin" && path[1]==="configuracion" && path[2]==="historial" && (path.length===3 || uuidPattern.test(path[3]??"") && (path.length===4 || path.length===5 && path[4]==="auditoria" || path.length===6 && path[4]==="comparacion" && uuidPattern.test(path[5]))) ? ["GET"] : null;
  const copyMethods = path.length===5 && path[0]==="admin" && path[1]==="configuracion" && path[2]==="historial" && uuidPattern.test(path[3]) && path[4]==="base" ? ["POST"] : null;
  const rollbackMethods = path.length===4 && path[0]==="admin" && path[1]==="configuracion" && path[2]==="rollback" ? path[3]==="revision" ? ["GET"] : ["solicitar","confirmar","revocar"].includes(path[3]) ? ["POST"] : null : null;
  const quoteMethods = path[0]==="cliente" && path[1]==="cotizaciones" ? path.length===2 ? ["GET","POST"] : path.length===3 && (path[2]==="opciones"||uuidPattern.test(path[2])) ? ["GET"] : path.length===4 && uuidPattern.test(path[2]) && ["aceptar","cancelar"].includes(path[3]) ? ["POST"] : null : null;
  const orderReview=path.length===4&&path[0]==="cliente"&&path[1]==="cotizaciones"&&uuidPattern.test(path[2])&&path[3]==="confirmacion"?["GET","POST"]:null;
  const orderMethods=["cliente","operacion"].includes(path[0])&&path[1]==="pedidos"&&(path.length===3&&uuidPattern.test(path[2])||path.length===2&&path[0]==="cliente")?["GET"]:null;
  const orderAction=path.length===4&&uuidPattern.test(path[2]??"")&&path[1]==="pedidos"?(path[0]==="cliente"&&path[3]==="cancelar"?["POST"]:path[0]==="operacion"&&path[3]==="gestion"?["GET","POST"]:path[0]==="operacion"&&path[3]==="observaciones"?["POST"]:null):null;
  const rescheduleRoute=["cliente","operacion"].includes(path[0])&&path[1]==="pedidos"&&uuidPattern.test(path[2]??"")&&path[3]==="reprogramacion";
  const rescheduleMethods=rescheduleRoute?(path.length===4?(path[0]==="operacion"?["GET","POST"]:["GET"]):path.length===5?(path[0]==="operacion"&&path[4]==="franjas"?["GET"]:path[0]==="operacion"&&path[4]==="retirar"||path[0]==="cliente"&&path[4]==="responder"?["POST"]:null):null):null;
  const fulfillmentRoute=["cliente","operacion"].includes(path[0])&&path[1]==="pedidos"&&uuidPattern.test(path[2]??"")&&path[3]==="entrega";
  const fulfillmentMethods=fulfillmentRoute?(path.length===4?["GET"]:path.length===5&&(path[0]==="cliente"&&path[4]==="codigo"||path[0]==="operacion"&&["movimientos","validar","confirmar","recibir","cobrar-efectivo","cerrar"].includes(path[4]))?["POST"]:null):null;
  const productionRoute=path[0]==="operacion"&&path[1]==="pedidos"&&uuidPattern.test(path[2]??"")&&path[3]==="produccion";
  const productionMethods=productionRoute?(path.length===4?["GET"]:path.length===5&&["iniciar","registrar-manual","reasignar","enviar-local"].includes(path[4])?["POST"]:path.length===7&&path[4]==="trabajos"&&uuidPattern.test(path[5])&&["estado","calidad","finalizar-calidad","verificar","confirmar-resultado-local"].includes(path[6])?["POST"]:null):null;
  const correctionRoute=["cliente","operacion"].includes(path[0])&&path[1]==="pedidos"&&uuidPattern.test(path[2]??"")&&path[3]==="correcciones";
  const correctionQuote=correctionRoute&&path[0]==="cliente"&&path.length===6&&uuidPattern.test(path[4])&&path[5]==="cotizaciones";
  const correctionMethods=correctionRoute?(path.length===4?(path[0]==="operacion"?["GET","POST"]:["GET"]):path[0]==="cliente"&&path.length===5&&path[4]==="respuesta"?["GET","POST"]:correctionQuote?["POST"]:null):null;
  const branchPickup=path[0]==="operacion"&&path[1]==="sucursales"&&uuidPattern.test(path[2]??"")&&path[3]==="retiros";
  const branchPickupMethods=branchPickup?(path.length===4?["GET"]:uuidPattern.test(path[4]??"")?(path.length===5?["GET"]:path.length===6&&path[5]==="pagos"?["GET"]:path.length===7&&path[5]==="pagos"&&path[6]==="recibir"?["POST"]:path.length===6&&["llegada","entregar","cobrar-efectivo"].includes(path[5])?["POST"]:null):null):null;
  const orderQueue=path.length===4&&path[0]==="operacion"&&path[1]==="sucursales"&&uuidPattern.test(path[2])&&path[3]==="pedidos"?["GET"]:null;
  const collectionResolution=path.length===5&&path[0]==="operacion"&&path[1]==="pedidos"&&uuidPattern.test(path[2])&&path[3]==="cobro"&&path[4]==="resolver"?["POST"]:null;
  const paymentRoute=["cliente","operacion"].includes(path[0])&&path[1]==="cotizaciones"&&uuidPattern.test(path[2]??"")&&path[3]==="pagos";
  const paymentMethods=paymentRoute?(path.length===4?["GET"]:path.length===5&&(["descartar"].includes(path[4])||path[0]==="cliente"&&path[4]==="informar"||path[0]==="operacion"&&["recibir","aplicar","devolver"].includes(path[4]))?["POST"]:null):null;
  const paymentQueue=path.length===4&&path[0]==="operacion"&&path[1]==="sucursales"&&uuidPattern.test(path[2])&&path[3]==="pagos"?["GET"]:null;
  const preparedRoute=["cliente","operacion"].includes(path[0])&&path[1]==="preparaciones";
  const preparedMethods=preparedRoute?(path.length===2?["POST"]:uuidPattern.test(path[2]??"")?(path.length===3?["GET"]:path.length===4&&(path[3]==="resumen"||path[0]==="operacion"&&path[3]==="opciones")?["GET"]:path.length===4&&["presupuesto","cotizar","confirmar"].includes(path[3])?["POST"]:null):null):null;
  const fileRoute = (["cliente","operacion"].includes(path[0]) && path[1]==="cotizaciones" || preparedRoute) && uuidPattern.test(path[2]??"") && path[3]==="archivos";
  const fileMethods = fileRoute ? path.length===4 ? (path[0]==="cliente"||preparedRoute?["GET","POST"]:["GET"]) : uuidPattern.test(path[4]??"") ? path.length===5 ? ["GET"] : path.length===6 && path[5]==="original" ? ["GET"] : path.length===7 && path[5]==="paginas" && /^[1-9][0-9]{0,4}$/.test(path[6]) ? ["GET"] : path.length===6 && (path[0]==="cliente"||preparedRoute) ? path[5]==="contenido" ? ["PUT"] : path[5]==="aceptar" || preparedRoute&&path[5]==="quitar" ? ["POST"] : path[5]==="carga" ? ["GET"] : null : null : null : null;
  const proofRoute=["cliente","operacion"].includes(path[0])&&path[1]==="cotizaciones"&&uuidPattern.test(path[2]??"")&&path[3]==="comprobantes";
  const proofMethods=proofRoute?(path.length===4?["GET","POST"]:uuidPattern.test(path[4]??"")?(path.length===5?["GET"]:path.length===6&&["original","carga"].includes(path[5])?["GET"]:path.length===6&&path[5]==="contenido"?["PUT"]:path.length===7&&path[5]==="paginas"&&/^[1-9][0-9]{0,4}$/.test(path[6])?["GET"]:null):null):null;
  const websiteAdmin = path[0]==="admin"&&path[1]==="pagina-web";
  const websitePublic = path[0]==="publico"&&path[1]==="pagina-web";
  const websiteImage = (websiteAdmin||websitePublic)&&path[2]==="imagenes"&&uuidPattern.test(path[3]??"")&&(path.length===4||path.length===5&&path[4]==="miniatura");
  const websiteSourceThumb = websiteAdmin&&path.length===4&&path[2]==="origen"&&path[3]==="miniatura";
  const websiteUpload = route === "admin/pagina-web/imagenes/subir";
  const websiteList = websiteAdmin && path.length === 3 && ["imagenes", "origen", "opciones"].includes(path[2]);
  const websiteMethods = websiteImage || websiteSourceThumb || websiteList ? ["GET"]
    : websiteUpload || route === "admin/pagina-web/imagenes/importar" ? ["POST"] : null;
  const websiteBinary = request.method==="GET"&&(websiteImage||websiteSourceThumb);
  const binaryUpload=!!(fileMethods||proofMethods)&&request.method==="PUT";
  const binaryDownload=!!(fileMethods||proofMethods)&&request.method==="GET"&&(path[5]==="original"||path[5]==="paginas");
  const receivedMethods=path.length===4&&path[0]==="operacion"&&path[1]==="sucursales"&&uuidPattern.test(path[2])&&path[3]==="archivos"?["GET"]:null;
  const branchDeletion=path.length===4&&path[0]==="admin"&&path[1]==="sucursales"&&uuidPattern.test(path[2])&&path[3]==="eliminar"?["GET","POST"]:
    path.length===4&&path[0]==="admin"&&path[1]==="empleados"&&uuidPattern.test(path[2])&&["eliminar","clave-local"].includes(path[3])?["POST"]:null;
  const catalogServiceMethods=path[0]==="admin"&&path[1]==="catalogo"&&path[2]==="servicios"&&uuidPattern.test(path[3]??"")?(path.length===4?["DELETE"]:path.length===5&&path[4]==="estado"?["PUT"]:null):null;
  const supportRoute = path[0] === "admin" && path[1] === "asistencia";
  const supportId = (id?:string) => /^[A-Za-z0-9_-]{1,100}$/.test(id ?? "");
  const supportReceipt = supportRoute && path.length===5 && path[2]==="tickets" && supportId(path[3]) && ["receipts","attachments"].includes(path[4]);
  const supportDownload = supportRoute && path.length===4 && path[2]==="attachments" && supportId(path[3]);
  const supportMethods = supportRoute && path.length===3 && ["conexion","tickets"].includes(path[2]) ? ["GET"]
    : supportRoute && path.length===3 && ["activar","credencial","validar","consultas"].includes(path[2]) ? ["POST"]
    : supportDownload || supportRoute && path.length===4 && path[2]==="tickets" && supportId(path[3]) ? ["GET"]
    : supportRoute && path[2]==="tickets" && supportId(path[3]) && (path.length===5 && ["messages","decision","receipts","attachments"].includes(path[4]) || path.length===7 && path[4]==="messages" && supportId(path[5]) && path[6]==="ack") ? ["POST"] : null;
  const dailyPrinter=path[0]==="operacion"&&path[1]==="impresoras"&&uuidPattern.test(path[2]??"")?(path.length===3?["POST"]:path.length===4&&path[3]==="historial"?["GET"]:path.length===4&&path[3]==="conexion-local"?["POST"]:null):null;
  const dailyPoint=["admin","operacion"].includes(path[0])&&path[1]==="puntos-entrega"&&path[2]==="disponibilidad"&&uuidPattern.test(path[3]??"")?(path.length===4?["PUT"]:path.length===5&&path[4]==="historial"?["GET"]:null):null;
  const accountPoint=path.length===4&&path[0]==="admin"&&path[1]==="puntos-entrega"&&path[2]==="cuentas"&&uuidPattern.test(path[3])?["POST","PUT"]:null;
  const pointDocument = path.length === 4 && path[0] === "punto" && path[1] === "pedidos" && uuidPattern.test(path[2]) && ["comprobante-entrega", "transferencia-entrega"].includes(path[3]);
  const counterOrder=path[0]==="punto"&&path[1]==="pedidos"&&uuidPattern.test(path[2]??"")?(path.length===3?["GET"]:(pointDocument || path.length===4&&["avisos","entregar","efectivo-entrega","cobrar","cobro-entrega","validar-codigo","entrega-con-aviso"].includes(path[3]))?["POST"]:null):null;
  const riderAction=path.length===4&&path[0]==="rider"&&uuidPattern.test(path[2])&&(
    path[1]==="pedidos"&&["parada","entregar"].includes(path[3])||path[1]==="recorridos"&&path[3]==="presentar")?["POST"]:null;
  const cashRoute=path[0]==="operacion"&&path[1]==="sucursales"&&uuidPattern.test(path[2]??"")&&path[3]==="caja";
  const cashExpense=cashRoute&&path.length===5&&path[4]==="egresos";
  const cashReceipt=cashRoute&&path.length===7&&path[4]==="egresos"&&uuidPattern.test(path[5])&&path[6]==="comprobante";
  const cashLedger = cashRoute && path.length === 5 && path[4] === "movimientos";
  const cashValidation = cashRoute && path[4] === "validaciones" && ["RENDICION","TRANSFERENCIA","REGISTRO"].includes(path[5]) && uuidPattern.test(path[6] ?? "");
  const cashMethods = cashValidation && path.length === 7 && path[5] !== "REGISTRO" ? ["POST"]
    : cashValidation && path.length === 8 && path[7] === "comprobante" ? ["GET"]
    : cashRoute && (path.length === 4 || cashReceipt || cashLedger) ? ["GET"] :
    cashExpense||cashRoute&&path.length===5&&path[4]==="arqueos"?["POST"]:null;
  const pointNetwork=path.length===3&&path[0]==="admin"&&path[1]==="red-puntos"&&uuidPattern.test(path[2])?["PUT"]:null;
  const remittance=path[0]==="operacion"&&path[1]==="sucursales"&&uuidPattern.test(path[2]??"")&&path[3]==="rendiciones-puntos";
  const remittanceProof=remittance&&path.length===6&&uuidPattern.test(path[4])&&path[5]==="comprobante";
  const remittanceMethods=remittance&&(path.length===4||remittanceProof||path.length===5&&path[4]==="cuentas")?["GET"]:remittance&&(path.length===5&&uuidPattern.test(path[4])||path.length===6&&path[4]==="informes"&&uuidPattern.test(path[5]))?["POST"]:null;
  const beneficiaryMethods=path.length===4&&path[0]==="operacion"&&path[1]==="sucursales"&&uuidPattern.test(path[2])&&path[3]==="puntos-beneficiarios"?["GET"]:null;
  const pointProof=path[0]==="punto"&&path[1]==="avisos"&&uuidPattern.test(path[2]??"")&&path.length===4&&path[3]==="comprobante";
  const localSettings=path[0]==="admin"&&path[1]==="instalacion";
  const localSettingsMethods=localSettings?(path.length===3&&["estado","configuracion"].includes(path[2])?["GET"]:path.length===3&&["solicitudes","correo","publicacion","presencia"].includes(path[2])?["POST"]:path.length===4&&path[2]==="solicitudes"&&uuidPattern.test(path[3])?["GET"]:path.length===4&&path[2]==="correo"&&path[3]==="confirmar"?["POST"]:null):null;
  const methods = localSettingsMethods ?? mpAccount ?? (webhook || mpOrder ? ["POST"] : null) ?? supportMethods ?? (pointProof?["POST"]:null) ?? beneficiaryMethods ?? remittanceMethods ?? pointNetwork ?? cashMethods ?? branchPickupMethods ?? riderAction ?? accountPoint ?? counterOrder ?? dailyPrinter ?? dailyPoint ?? preparedMethods ?? collectionResolution ?? catalogServiceMethods ?? branchDeletion ?? websiteMethods ?? rescheduleMethods ?? fulfillmentMethods ?? productionMethods ?? correctionMethods ?? orderAction ?? orderReview ?? orderMethods ?? orderQueue ?? proofMethods ?? paymentMethods ?? paymentQueue ?? receivedMethods ?? fileMethods ?? quoteMethods ?? rollbackMethods ?? copyMethods ?? historyMethods ?? scheduledReview ?? scheduledActivation ?? scheduleCancellation ?? activationMethods ?? reviewMethods ?? availabilityMethods ?? pointMethods ?? deliveryMethods ?? resourceMethods ?? (Object.hasOwn(allowed, route) ? allowed[route]
    : path.length === 3 && uuidPattern.test(path[2]) && path[0] === "admin" && ["empleados", "sucursales"].includes(path[1]) ? ["PUT"]
      : path.length === 3 && uuidPattern.test(path[2]) && path[0] === "operacion" && path[1] === "sucursales" ? ["GET"]
        : path.length === 4 && path[0] === "admin" && path[1] === "catalogo" && path[2] === "revisiones" && uuidPattern.test(path[3]) ? ["GET"] : path.length === 5 && path[0] === "admin" && path[1] === "catalogo" && path[2] === "programaciones" && uuidPattern.test(path[3]) && path[4] === "cancelar" ? ["POST"] : path.length === 5 && path[0] === "admin" && path[1] === "configuracion" && path[2] === "borradores" && uuidPattern.test(path[3]) && ["modelo", "pagos"].includes(path[4]) ? ["PUT"] : path.length === 6 && path[0] === "admin" && path[1] === "configuracion" && path[2] === "borradores" && uuidPattern.test(path[3]) && ((path[4] === "cancelacion" && ["solicitar", "confirmar", "revocar"].includes(path[5])) || (path[4] === "pagos" && path[5] === "simular")) ? ["POST"] : null);
  if (!methods) return error(404, "Ruta no disponible.");
  if (!methods.includes(request.method)) return error(405, "Método no permitido.");
  const base = process.env.BACKEND_INTERNAL_URL;
  if (!base) return error(503, "La conexión con el sistema no está configurada.");
  let responseHeaders: Headers | undefined;
  try {
    const headers = new Headers();
    for (const name of webhook ? ["Content-Type","X-Request-Id","X-Signature"] : ["Cookie", "Content-Type", "X-CSRF-TOKEN"]) {
      const value = request.headers.get(name);
      if (value) headers.set(name, value);
    }
    let body:BodyInit|undefined;
    if(binaryUpload){
      if(request.headers.get("Content-Type")?.split(";")[0]!=="application/pdf")return error(415,"Sólo se recibe contenido PDF.");
      if(Number(request.headers.get("Content-Length")??0)>maxUploadBytes)return error(413,"El PDF supera el máximo de 10 MiB.");
      const check=await fetch(`${base.replace(/\/+$/, "")}/api/${path.slice(0,5).join("/")}/carga`,{headers,cache:"no-store",redirect:"manual",signal:AbortSignal.timeout(8000)});
      if(!check.ok){const data=await check.json().catch(()=>null);return error(check.status,typeof data?.mensaje==="string"?data.mensaje:"No se autorizó la carga.");}
      const gate=await check.json();
      if(gate.habilitada!==true){
        const current=await fetch(`${base.replace(/\/+$/, "")}/api/${path.slice(0,5).join("/")}`,{headers,cache:"no-store",redirect:"manual",signal:AbortSignal.timeout(8000)});
        if(current.ok){const saved=await current.json();if(typeof saved.estado==="string"&&saved.estado!=="PENDIENTE")return Response.json(saved,{headers:{"Cache-Control":"no-store"}});}
        return error(409,typeof gate.motivo==="string"?gate.motivo:"La carga está bloqueada.");
      }
    }
    if (websiteUpload) {
      if (request.headers.get("Content-Type")?.split(";")[0] !== "application/octet-stream") return error(415, "Enviá la imagen como archivo binario.");
      if (Number(request.headers.get("Content-Length") ?? 0) > maxUploadBytes) return error(413, "La imagen supera los 10 MiB.");
    }
    if ((webhook || mpAccount || mpOrder) && request.method==="POST") {
      if(request.headers.get("Content-Type")?.split(";")[0]!=="application/json")return error(415,"Se requiere JSON.");
      const data=await readUpload(request,"la solicitud",webhook?65536:4096);
      if(data instanceof Response)return data;
      body=data;
    } else if (binaryUpload || websiteUpload || supportReceipt) {
      const upload = await readUpload(request, supportReceipt ? "el comprobante" : websiteUpload ? "la imagen" : "el PDF");
      if (upload instanceof Response) return upload;
      body = upload;
    } else if (cashExpense || pointDocument) {
      const max=2_810_000,reader=request.body?.getReader();
      if(headers.get("Content-Type")?.split(";")[0]!=="application/json"||!reader)return error(400,cashExpense ? "Se requieren los datos del egreso." : "Se requieren los datos de la entrega en JSON.");
      const decoder=new TextDecoder();
      let total=0, payload="";
      try {
        for (;;) {
          const part=await reader.read();
          if(part.done)break;
          total+=part.value.length;
          if(total>max){await reader.cancel();return error(413,"El comprobante no puede superar 2 MiB.");}
          payload+=decoder.decode(part.value,{stream:true});
        }
      } finally {reader.releaseLock();}
      body=payload+decoder.decode();
    } else if (["POST", "PUT"].includes(request.method)) {
      // fetch agrega Content-Type: text/plain si recibe una cadena, incluso vacía.
      body = (await request.text()) || undefined;
    }
    const maxBytes = cashExpense||pointDocument||pointProof||remittance||route==="punto/rendiciones"?2_810_000:route==="admin/pagina-web/borrador"?1048576:(route === "admin/catalogo/revisiones" || pointNetwork || route==="admin/red-puntos" || pointMethods || quoteMethods || correctionQuote || preparedMethods) ? 131072 : 16384;
    if (typeof body==="string" && new TextEncoder().encode(body).length > maxBytes) return error(413, "Los datos enviados son demasiado extensos.");
    const query = webhook || route==="tutorial" || supportRoute || cashRoute&&path.length===4 || cashLedger || route==="punto/movimientos" || route==="rider/recorridos" || branchPickupMethods || route==="punto/finanzas" || route==="admin/finanzas-puntos/historial" || route==="admin/caja/resumen" || route==="admin/pedidos" || websiteMethods || rescheduleMethods || orderMethods || orderQueue || historyMethods || quoteMethods || receivedMethods || paymentQueue || proofRoute ? new URL(request.url).search : "";
    const response = await fetch(`${base.replace(/\/+$/, "")}/api/${route}${query}`, {
      method: request.method, headers, body, redirect: "manual", cache: "no-store", signal: AbortSignal.timeout(binaryUpload||supportReceipt?90000:mpAccount||mpOrder||webhook||binaryDownload||websiteMethods||supportRoute?30000:8000),
    });
    const resultHeaders = new Headers({ "Cache-Control": "no-store" });
    responseHeaders = resultHeaders;
    for (const cookie of response.headers.getSetCookie()) resultHeaders.append("Set-Cookie", cookie);
    const contentType = response.headers.get("Content-Type");
    if (contentType) resultHeaders.set("Content-Type", contentType);
    if (response.status >= 300 && response.status < 400) {
      return error(502, "El sistema respondió con una redirección inesperada.", resultHeaders);
    }
    if (response.status === 503 && contentType?.includes("application/json")) {
      const detalle = await response.json().catch(() => null);
      if (["SMTP_SIN_CONFIGURAR", "SMTP_ENVIO_FALLIDO"].includes(detalle?.codigo) && typeof detalle.mensaje === "string") {
        return error(503, detalle.mensaje, resultHeaders);
      }
    }
    if (response.status >= 500) return error(response.status === 503 ? 503 : 502, "El sistema no está disponible. Intentá nuevamente.", resultHeaders);
    if (webhook && response.status === 200) return new Response(null, { status: 200, headers: resultHeaders });
    if (response.status === 204) return new Response(null, { status: 204, headers: resultHeaders });
    if (["setup/propietario", "auth/registro"].includes(route) && response.status === 201) {
      resultHeaders.set("Content-Type", "application/json");
      return Response.json({ mensaje: route === "auth/registro" ? "Cuenta de cliente creada." : "Propietario creado." }, { status: 201, headers: resultHeaders });
    }
    if(websiteBinary&&response.ok&&contentType==="image/png"){
      resultHeaders.set("X-Content-Type-Options","nosniff");resultHeaders.set("Content-Security-Policy","default-src 'none'; sandbox");
      return new Response(response.body,{status:response.status,headers:resultHeaders});
    }
    if((cashReceipt||remittanceProof)&&response.ok&&contentType==="application/octet-stream"){
      resultHeaders.set("X-Content-Type-Options","nosniff");
      resultHeaders.set("Content-Security-Policy","default-src 'none'; sandbox");
      resultHeaders.set("Content-Disposition",response.headers.get("Content-Disposition")??"attachment");
      return new Response(response.body,{status:response.status,headers:resultHeaders});
    }
    if((binaryDownload || supportDownload)&&response.ok&&(supportDownload || ["application/pdf","image/png"].includes(contentType??""))){
      resultHeaders.set("X-Content-Type-Options","nosniff");resultHeaders.set("Content-Security-Policy","default-src 'none'; sandbox");
      const disposition=response.headers.get("Content-Disposition");if(disposition)resultHeaders.set("Content-Disposition",disposition);else if(supportDownload)resultHeaders.set("Content-Disposition","attachment");
      return new Response(await response.arrayBuffer(),{status:response.status,headers:resultHeaders});
    }
    if (!contentType?.includes("application/json")) return error(502, "El sistema respondió con un formato inesperado.", resultHeaders);
    const data = await response.json();
    if (!response.ok) {
      const mensaje = typeof data?.mensaje === "string" ? data.mensaje.slice(0, 300) : "No fue posible completar la operación.";
      // Preserve separate Set-Cookie values, including CSRF/session changes on errors.
      return Response.json({ mensaje }, { status: response.status, headers: resultHeaders });
    }
    return Response.json(data, { status: response.status, headers: resultHeaders });
  } catch { return error(502, "No pudimos conectar con el sistema. Intentá nuevamente.", responseHeaders); }
}

export const GET = proxy;
export const POST = proxy;

export const PUT = proxy;
export const DELETE = proxy;
