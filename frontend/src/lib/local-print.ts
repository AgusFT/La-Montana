import {isPrinterPanel,type PrinterEquipment} from './printer-types';
export type LocalConnection={impresora:string;cola:string;habilitada:boolean;version:number;capacidades:{color:boolean;duplex:boolean;copias:number;papeles:{codigo:string;ancho:number;alto:number}[]}};
export type LocalPanel={disponible:boolean;puedeGestionar:boolean;mensaje:string;impresoras:PrinterEquipment[];colas:{cola:string;nombre:string}[];conexiones:LocalConnection[]};
export type LocalPrintState={estado:string;idNativo:number|null;evidencia:string|null;detalle:string;version:number;actualizada:string};
export function isLocalPanel(v:unknown):v is LocalPanel {
 if(!isPrinterPanel(v))return false;
 const p=v as LocalPanel;
 return typeof p.disponible==='boolean'&&typeof p.mensaje==='string'&&Array.isArray(p.colas)&&p.colas.every(c=>typeof c.cola==='string'&&typeof c.nombre==='string')&&Array.isArray(p.conexiones)&&p.conexiones.every(c=>typeof c.impresora==='string'&&typeof c.cola==='string'&&typeof c.habilitada==='boolean'&&Number.isSafeInteger(c.version)&&!!c.capacidades);
}
export const localPrintLabels:Record<string,string>={PENDIENTE:'Pendiente de envío',PREPARANDO:'Preparando documento',ENVIANDO:'Enviando a la cola',EN_COLA:'Aceptado por la cola',IMPRIMIENDO:'Imprimiendo según la cola',ATENCION:'Requiere atención',DESCONOCIDO:'Resultado desconocido',CANCELACION_SOLICITADA:'Cancelación solicitada',FINALIZADO_COLA:'Finalizado según la cola',FINALIZADO_IMPRESORA:'Fin confirmado por la impresora',ERROR:'Error de impresión',CANCELADO:'Cancelación confirmada',VERIFICADO_MANUAL:'Resultado verificado por el personal'};
