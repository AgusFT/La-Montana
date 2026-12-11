//#region ENCABEZADO · src/lib/payment-types.ts
/*
 * ========================================================================
 * ARCHIVO: src/lib/payment-types.ts
 * ========================================================================
 * FUNCIÓN
 * Define y valida la vista de pagos, movimientos, saldos y condiciones que utiliza el panel
 * financiero.
 *
 * ------------------------------------------------------------------------
 * COMPONENTES, FUNCIONES Y MÉTODOS DECLARADOS
 * Incluye funciones nombradas, auxiliares anidadas y callbacks asignados a un nombre. Ámbito ::
 * firma identifica funciones internas; el retorno se muestra cuando está declarado explícitamente.
 * - [export] isPaymentView(v: unknown): v is PaymentView
 *   Validador de datos recibidos en tiempo de ejecución.
 *
 * ------------------------------------------------------------------------
 * TIPOS DECLARADOS
 * - Payment (tipo).
 * - PaymentView (tipo).
 * ========================================================================
 */
//#endregion

export type PaymentDestination={tipo:"PUNTO_ENTREGA"|"SUCURSAL_ORIGEN";nombre:string};
export type Payment={saldoReembolsable?:string;puedeOrdenarDevolucion?:boolean;destinoCobro?:PaymentDestination|null;codigoPublico:string;cotizacionOrigen:string;numeroOrigen:number;sucursal:string;medio:string;importe:string;referencia:string;recibidoEn:string;aplicado:string;devuelto:string;disponible:string;maximoAplicable:string;version:number;puedeAplicar:boolean;puedeDevolver:boolean;aplicaciones:{cotizacion:string;numero:number;importe:string;vigente:string;fecha:string;motivo:string}[];devoluciones:{codigoPublico:string;importe:string;medio:string;referencia:string;fecha:string|null;motivo:string}[]};
export type PaymentView={checkoutDigital?:boolean;pruebaDigital?:boolean;operacionesDigitales?:{concepto:string;importe:string;estado:string;revision:string|null;comision:string|null;neto:string|null;operacion:string;referencia:string|null;conciliable:boolean}[];plazoPago?:import("@/components/payment-deadline").PaymentDeadline|null;pedidoCerrado:boolean;pedidoFinalizado:boolean;cotizacionSustituida:boolean;cotizacion:string;numero:number;cliente:string;sucursal:string;estado:string;aceptada:boolean;total:string;aplicado:string;pendiente:string;anticipoOfertado:string;coberturaAnticipoOfertado:string;anticipoActual:string|null;coberturaAnticipoActual:string|null;mediosAnticipo:string[];puedeInformar:boolean;mediosRecepcion:string[];permisos:string[];intentos:{cuentaDestino?:string|null;codigoPublico:string;cotizacion:string;importe:string;referencia:string;estado:string;fecha:string}[];pagos:Payment[];relacionadas:{codigoPublico:string;numero:number;total:string;estado:string;aceptada:boolean;sucursal:string}[];historial:{tipo:string;actor:string;rol:string;fecha:string;motivo:string;importe?:string|null;medio?:string|null;referencia?:string|null;movimientoEn?:string|null}[]};
export function isPaymentView(v:unknown):v is PaymentView{if(!v||typeof v!=="object")return false;const o=v as Record<string,unknown>;return typeof o.cotizacion==="string"&&typeof o.total==="string"&&typeof o.aplicado==="string"&&typeof o.pendiente==="string"&&Array.isArray(o.pagos)&&Array.isArray(o.intentos)&&Array.isArray(o.historial)&&Array.isArray(o.permisos)&&Array.isArray(o.relacionadas);}
