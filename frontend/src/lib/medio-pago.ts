export function nombreMedio(medio:string){
  return ({EFECTIVO:"Efectivo",TRANSFERENCIA:"Transferencia",MERCADO_PAGO:"Mercado Pago"} as Record<string,string>)[medio]??medio;
}
