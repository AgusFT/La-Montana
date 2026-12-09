import {isPrinterPanel,type PrinterEquipment,type PrinterCandidate} from './printer-types';
export type LocalConnection={impresora:string;cola:string;habilitada:boolean;version:number;capacidades:{color:boolean;duplex:boolean;copias:number;papeles:{codigo:string;ancho:number;alto:number}[]}};
export type LocalPanel={disponible:boolean;puedeGestionar:boolean;mensaje:string;impresoras:PrinterEquipment[];colas:{cola:string;nombre:string}[];conexiones:LocalConnection[]};
export type LocalPrintState={estado:string;idNativo:number|null;evidencia:string|null;detalle:string;version:number;actualizada:string};
export type PrintMode='LOCAL'|'MANUAL';
export function localDestination(panel:LocalPanel|null,printer:PrinterCandidate|undefined){
 return panel?.disponible&&printer?.compatible?panel.conexiones.find(c=>c.impresora===printer.codigoPublico&&c.habilitada):undefined;
}
export function productionPrinter(printers:PrinterCandidate[],panel:LocalPanel|null,mode:PrintMode,selected:string){
 if(mode==='MANUAL'&&selected==='MANUAL')return selected;
 const eligible=printers.filter(p=>p.compatible&&(mode==='MANUAL'||!!localDestination(panel,p)));
 return eligible.find(p=>p.codigoPublico===selected)?.codigoPublico??eligible.find(p=>p.recomendada)?.codigoPublico??eligible[0]?.codigoPublico??'';
}
export function canStartProduction(printers:PrinterCandidate[],panel:LocalPanel|null,mode:PrintMode,selected:string,confirmed:boolean){
 const printer=printers.find(p=>p.codigoPublico===selected);
 return mode==='LOCAL'?confirmed&&!!localDestination(panel,printer):selected==='MANUAL'||!!printer?.compatible;
}
export function productionStartRequest(base:string,mode:PrintMode,version:number,item:string,printer:string,motivo:string,operation:string){
 const common={operacion:operation,version,item,impresora:printer==='MANUAL'?null:printer,motivo};
 return mode==='LOCAL'?{path:`${base}/enviar-local`,body:JSON.stringify({...common,confirmacionEnvio:true})}:{path:`${base}/iniciar`,body:JSON.stringify({...common,confirmacionManual:true})};
}
export function isLocalPanel(v:unknown):v is LocalPanel {
 if(!isPrinterPanel(v))return false;
 const p=v as LocalPanel;
 return typeof p.disponible==='boolean'&&typeof p.mensaje==='string'&&Array.isArray(p.colas)&&p.colas.every(c=>typeof c.cola==='string'&&typeof c.nombre==='string')&&Array.isArray(p.conexiones)&&p.conexiones.every(c=>typeof c.impresora==='string'&&typeof c.cola==='string'&&typeof c.habilitada==='boolean'&&Number.isSafeInteger(c.version)&&!!c.capacidades);
}
export const localPrintLabels:Record<string,string>={PENDIENTE:'Pendiente de envío',PREPARANDO:'Preparando documento',ENVIANDO:'Enviando a la cola',EN_COLA:'Aceptado por la cola',IMPRIMIENDO:'Imprimiendo según la cola',ATENCION:'Requiere atención',DESCONOCIDO:'Resultado desconocido',CANCELACION_SOLICITADA:'Cancelación solicitada',FINALIZADO_COLA:'Finalizado según la cola',FINALIZADO_IMPRESORA:'Fin confirmado por la impresora',ERROR:'Error de impresión',CANCELADO:'Cancelación confirmada',VERIFICADO_MANUAL:'Resultado verificado por el personal'};
