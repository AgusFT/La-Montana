"use client";
import {useEffect,useRef,useState,type FormEvent} from "react";
import {secureMutation} from "@/lib/secure-mutation";
import type {Payment,PaymentView} from "@/lib/payment-types";

type Account={requiereVinculacion:boolean;publico:boolean;vendedor:string|null;produccion:boolean;aviso:boolean;activa:boolean;webhook:string|null;cuenta:string|null};
const accountPath="/api/admin/mercado-pago";
const ars=(n:string)=>Number(n).toLocaleString("es-AR",{style:"currency",currency:"ARS"});
async function post(path:string,body:unknown){return (await secureMutation(path,JSON.stringify(body),"application/json")).json();}
function message(error:unknown){return error instanceof Error?error.message:"No se pudo completar la operación.";}

export function MercadoPagoCuenta({onEstado}:{onEstado?:(activa:boolean)=>void}){
  const [account,set]=useState<Account|null>(null),[busy,wait]=useState(false),[error,fail]=useState("");
  async function read(){try{
    const r=await fetch(accountPath,{cache:"no-store"});
    if(r.status===403)return;
    if(!r.ok)throw Error("No pudimos consultar la cuenta de Mercado Pago.");
    const a=await r.json();set(a);onEstado?.(a.activa);window.dispatchEvent(new Event("mercado-pago-cuenta"));fail("");
  }catch(e){fail(message(e));}}
  useEffect(()=>{void read();},[]);
  async function save(e:FormEvent<HTMLFormElement>){
    e.preventDefault();const form=e.currentTarget,fields=new FormData(form);wait(true);fail("");
    try{const a=await post(accountPath,{token:fields.get("token"),firma:fields.get("firma"),produccion:fields.get("entorno")==="PRODUCCION"});
      form.reset();set(a);onEstado?.(a.activa);window.dispatchEvent(new Event("mercado-pago-cuenta"));
    }catch(e){fail(message(e));}finally{wait(false);}
  }
  async function change(action:"activar"|"desconectar"){
    wait(true);fail("");try{const a=await post(accountPath+"/"+action,{cuenta:account?.cuenta});set(a);onEstado?.(a.activa);window.dispatchEvent(new Event("mercado-pago-cuenta"));}
    catch(e){fail(message(e));}finally{wait(false);}
  }
  if(!account)return error?<p role="alert">{error}</p>:null;
  return <details className="admin-card"><summary data-action="manage">Cuenta de Mercado Pago · {account.activa?(account.produccion?"Producción activa":"Pruebas activas"):"Inactiva"}</summary>
    {!account.publico?<p>Para vincular la cuenta, configurá la URL HTTPS pública en Mantenimiento → Configurar red y correo.</p>:<>
      {account.requiereVinculacion&&<p role="alert">La clave de esta instalación cambió. Volvé a vincular la cuenta receptora y verificá el webhook para habilitar los cobros.</p>}
      {account.vendedor&&<p>Cuenta receptora {account.vendedor} · {account.produccion?"Producción":"Prueba"} · Todas las sucursales y puntos de entrega</p>}
      {account.webhook&&<><label>URL de Webhooks de esta aplicación<input readOnly value={account.webhook} onFocus={e=>e.target.select()}/></label>
        <p>En Mercado Pago Developers, elegí tu aplicación de Checkout Pro vía Orders, abrí Webhooks, pegá esta URL en el entorno elegido y seleccioná Orders y contracargos. Enviá una prueba firmada.</p>
        <p>{account.aviso?"Notificación firmada recibida.":"A la espera de una notificación firmada."}</p>
        <div className="client-actions"><button type="button" className="admin-button secondary" disabled={busy} onClick={read}>Consultar verificación</button>
        {!account.activa&&<button type="button" className="admin-button" disabled={busy||!account.aviso} onClick={()=>change("activar")}>{account.produccion?"Activar cobros reales":"Activar checkout de prueba"}</button>}
        <button type="button" className="admin-button secondary" disabled={busy} onClick={()=>change("desconectar")}>Desconectar cuenta</button></div></>}
      <form className="admin-form" onSubmit={save} autoComplete="off"><fieldset disabled={busy}><legend>{account.cuenta?"Cambiar credenciales":"Vincular cuenta de la imprenta"}</legend>
        <label>Entorno<select name="entorno"><option value="PRUEBA">Prueba</option><option value="PRODUCCION">Producción</option></select></label>
        <label>Access Token<input name="token" type="password" required maxLength={512} autoComplete="new-password"/></label>
        <label>Clave secreta de Webhooks<input name="firma" type="password" required maxLength={256} autoComplete="new-password"/></label>
        <button className="admin-button" type="submit">Verificar y guardar credenciales</button>
      </fieldset></form></>}{error&&<p role="alert">{error}</p>}</details>;
}
export function MercadoPagoCheckout({v,disabled}:{v:PaymentView;disabled:boolean}){
  const [busy,wait]=useState(false),[error,fail]=useState("");const key=useRef<{tipo:string;id:string}|null>(null);
  const [importe,setImporte]=useState("");
  const [anterior,pendiente]=useState<{id:string;tipo:string}|null>(null);
  async function start(tipo:string,cancelar?:string){
    const intento=tipo==="PARCIAL"?tipo+"-"+importe:tipo;
    wait(true);fail("");if(!key.current||key.current.tipo!==intento)key.current={tipo:intento,id:crypto.randomUUID()};
    try{const result=await post("/api/cliente/mercado-pago/"+v.cotizacion+"/checkout",{concepto:tipo,operacion:key.current.id,cancelar,importe:tipo==="PARCIAL"?importe:null});
      pendiente(null);
      if(result.estado==="CAMBIO_REQUERIDO"){pendiente({id:result.anterior,tipo});return;}
      if(result.checkout){window.location.assign(result.checkout);return;}
      if(["FAILED","CANCELED","CANCELLED","EXPIRED","SIN_ORDEN"].includes(result.estado)){
        key.current=null;
        fail("El intento anterior terminó. Ya podés iniciar un pago nuevo.");
      }else fail("Estado del intento: "+result.estado+". Actualizá los pagos.");
    }catch(e){fail(message(e));}finally{wait(false);}
  }
  const sena=Math.max(Number(v.anticipoOfertado)-Number(v.coberturaAnticipoOfertado),Number(v.anticipoActual)-Number(v.coberturaAnticipoActual));
  return <section className="client-card"><h3>{v.pruebaDigital?"Mercado Pago · Entorno de prueba":"Pagar con Mercado Pago"}</h3>
    {v.pruebaDigital&&<p>Las compras de prueba quedan fuera del saldo y de Caja.</p>}
    <div className="client-actions">{sena>0&&sena<Number(v.pendiente)&&<button className="client-button secondary" disabled={disabled||busy} onClick={()=>start("SENA")}>Pagar seña · {ars(String(sena))}</button>}
    <button className="client-button" disabled={disabled||busy} onClick={()=>start("SALDO")}>Pagar saldo · {ars(v.pendiente)}</button></div>
    <form className="client-actions" onSubmit={e=>{e.preventDefault();void start("PARCIAL");}}>
      <label>Importe parcial en pesos<input value={importe} onChange={e=>setImporte(e.target.value)} type="number" min="0.01" step="0.01" max={v.pendiente} required/></label>
      <button className="client-button secondary" disabled={disabled||busy}>Pagar una parte</button>
    </form>
    {anterior&&<p>Ya hay un pago iniciado. Para cambiarlo, primero cancelá el intento anterior. <button type="button" className="client-button secondary" disabled={disabled||busy} onClick={()=>start(anterior.tipo,anterior.id)}>Cancelar intento anterior</button></p>}
    {error&&<p role="alert">{error}</p>}</section>;
}
export function ConciliarReembolso({operacion,referencia,estado,restaurada,onChange}:{restaurada?:boolean;operacion:string;referencia?:string|null;estado:string;onChange:()=>void}){
  const [ref,set]=useState(referencia??""),[fecha,setFecha]=useState(""),[busy,wait]=useState(false),[error,fail]=useState("");
  const [motivo,setMotivo]=useState(""),[confirmar,confirmacion]=useState(false);
  async function descartar(){
    wait(true);try{await secureMutation(accountPath+"/"+operacion+"/descartar-devolucion",JSON.stringify({motivo}),"application/json");onChange();}
    catch(e){fail(message(e));}finally{wait(false);}
  }
  async function check(){
    wait(true);try{await post("/api/admin/mercado-pago/"+operacion+"/conciliar",{referencia:ref.trim(),fecha:fecha?new Date(fecha).toISOString():null});onChange();}
    catch(e){fail(message(e));}finally{wait(false);}
  }
  return <span className="client-actions"><label>Referencia del reembolso confirmado<input value={ref} onChange={e=>set(e.target.value)} maxLength={100}/></label>
    {estado==="FECHA_PENDIENTE"&&<label>Fecha y hora efectiva según el comprobante de Mercado Pago<input type="datetime-local" value={fecha} onChange={e=>setFecha(e.target.value)}/></label>}
    <button className="client-button secondary" type="button" disabled={busy||!ref.trim()||(estado==="FECHA_PENDIENTE"&&!fecha)} onClick={check}>Conciliar con Mercado Pago</button>
    {restaurada&&!referencia&&estado==="EN_REVISION"&&(confirmar?<><label>Cómo verificaste que la devolución no se hizo<input value={motivo} onChange={e=>setMotivo(e.target.value)} maxLength={300}/></label>
      <button type="button" className="client-button secondary" disabled={busy||!motivo.trim()} onClick={descartar}>Confirmar que no se devolvió dinero</button></>:
      <button type="button" className="client-button secondary" onClick={()=>confirmacion(true)}>Registrar devolución no realizada</button>)}{error&&<span role="alert">{error}</span>}</span>;
}
export function MercadoPagoDevolver({p,disabled,onChange}:{p:Payment;disabled:boolean;onChange:()=>void}){
  const [busy,wait]=useState(false),[info,set]=useState("");const cmd=useRef<{operacion:string;importe:string;motivo:string}|null>(null);
  async function refund(e:FormEvent<HTMLFormElement>){
    e.preventDefault();const form=e.currentTarget,f=new FormData(form);wait(true);set("");
    const importe=String(f.get("importe")),motivo=String(f.get("motivo"));
    if(!cmd.current||cmd.current.importe!==importe||cmd.current.motivo!==motivo)cmd.current={operacion:crypto.randomUUID(),importe,motivo};
    try{const r=await post("/api/admin/mercado-pago/"+p.codigoPublico+"/devolver",cmd.current);
      if(["CONFIRMADA","RECHAZADA"].includes(r.estado)){cmd.current=null;form.reset();}
      set("Devolución: "+r.estado);onChange();}
    catch(e){set(message(e));}finally{wait(false);}
  }
  return <details><summary data-action="manage">Devolver por Mercado Pago</summary><form className="admin-form" onSubmit={refund}>
    <p>COT-{p.numeroOrigen} · {p.sucursal} · Cobro {ars(p.importe)} · Saldo reembolsable {ars(p.saldoReembolsable??"0")}</p>
    <label>Importe a devolver<input name="importe" type="number" step=".01" min=".01" max={p.saldoReembolsable} required/></label>
    <label>Motivo<input name="motivo" maxLength={300} required/></label>
    <label><input type="checkbox" required/> Confirmo el envío del dinero al comprador original.</label>
    <button type="submit" className="client-button" disabled={disabled||busy}>Ordenar devolución</button>
    {info&&<p role="status">{info}</p>}</form></details>;
}

export function CancelarEnlace({pedido,operacion,onChange}:{pedido:string;operacion:string;onChange:()=>void}){
  const [confirmar,setConfirmar]=useState(false),[busy,wait]=useState(false),[error,fail]=useState("");
  async function cancelar(){
    wait(true);fail("");
    try{await post(accountPath+"/"+pedido+"/cancelar",{operacion});setConfirmar(false);onChange();}
    catch(e){fail(message(e));}finally{wait(false);}
  }
  return <span className="client-actions">{confirmar?<><span>Si el enlace sigue abierto, dejará de aceptar pagos.</span>
    <button type="button" className="client-button" disabled={busy} onClick={cancelar}>Confirmar cancelación</button>
    <button type="button" className="client-button secondary" disabled={busy} onClick={()=>setConfirmar(false)}>Volver</button></>:
    <button type="button" className="client-button secondary" onClick={()=>setConfirmar(true)}>Consultar y cancelar enlace</button>}
    {error&&<span role="alert">{error}</span>}</span>;
}

type Recuperacion={id:string;remota:string;cotizacion:string|null;importe:string;estado:string;motivo:string};
export function RevisionesMercadoPago(){
  const [movimientos,set]=useState<Recuperacion[]>([]),[busquedas,contar]=useState(0),[aviso,informar]=useState(""),[error,fail]=useState(""),[busy,wait]=useState(false);
  async function leer(){
    try{const r=await fetch(accountPath+"/recuperaciones",{cache:"no-store"});if(r.status===403)return;
      if(!r.ok)throw Error("No pudimos consultar las recuperaciones de pagos.");
      const datos=await r.json();set(datos.movimientos);contar(datos.busquedas);informar(datos.aviso??"");fail("");
    }catch(e){fail(message(e));}
  }
  useEffect(()=>{void leer();},[]);
  async function resolver(e:FormEvent<HTMLFormElement>,id:string){
    e.preventDefault();const motivo=new FormData(e.currentTarget).get("motivo");wait(true);
    try{await secureMutation(accountPath+"/"+id+"/resolver",JSON.stringify({motivo}),"application/json");await leer();}
    catch(e){fail(message(e));}finally{wait(false);}
  }
  if(!movimientos.length&&!busquedas&&!error)return null;
  return <section className="admin-card"><h3>Revisión manual por restauración</h3>
    {busquedas>0&&<p>Consultas de movimientos pendientes de completar: {busquedas}. {aviso}</p>}
    {movimientos.map(r=><form key={r.id} className="admin-form mp-revision" onSubmit={e=>resolver(e,r.id)}>
      <strong>{ars(r.importe)} · {r.remota} · {r.estado}</strong><p>{r.motivo}</p>
      <p>{r.cotizacion?"Cotización verificada "+r.cotizacion+". Al confirmar se conciliará el movimiento con este pedido.":"Sin pedido verificable. Documentá el cotejo con el comprobante del comercio para cerrar la revisión."}</p>
      <label>Resultado de la verificación<input name="motivo" maxLength={300} required/></label>
      <button className="admin-button" disabled={busy}>Confirmar revisión</button></form>)}
    <button type="button" className="admin-button secondary" disabled={busy} onClick={leer}>Actualizar revisiones</button>
    {error&&<p role="alert">{error}</p>}</section>;
}
