"use client";
import {useCallback,useEffect,useRef,useState} from "react";
import {secureMutation} from "@/lib/secure-mutation";

type Settings={entradaLocal:string;entradaPublica:string;perfil:string;valores:Record<string,string>;tieneClave:boolean;version:string;estado:string;detalle:string;buzon:string};
type RequestState={id:string;accion:string;estado:string;resultado:string;vence:number;enlace?:string};
const api="/api/admin/instalacion";
function failure(error:unknown,fallback:string){return error instanceof Error&&!(error instanceof TypeError)?error.message:fallback;}
async function read<T>(path:string):Promise<T>{const r=await fetch(path,{cache:"no-store",credentials:"same-origin"});const value=await r.json();if(!r.ok)throw Error(value?.mensaje??"No pudimos consultar la instalación.");return value as T;}
export function InstallationSettings(){
 const [access,setAccess]=useState<{disponible:boolean;autorizado:boolean}|null>(null),[settings,setSettings]=useState<Settings|null>(null);
 const [values,setValues]=useState<Record<string,string>>({}),[pending,setPending]=useState<RequestState|null>(null);
 const [busy,setBusy]=useState(false),[error,setError]=useState(""),[message,setMessage]=useState(""),[printers,setPrinters]=useState<{cola:string;nombre:string}[]>([]);
 const running=useRef(false),operation=useRef<{operacion:string;accion:string;valores?:Record<string,string>;version?:string}|null>(null);
 const [dirty,setDirty]=useState(false),dirtyRef=useRef(false);
 useEffect(()=>{
  const id=sessionStorage.getItem("lamontana-operacion-local");
  if(id&&/^[a-f0-9-]{36}$/.test(id))void read<RequestState>(api+"/solicitudes/"+id).then(setPending).catch(()=>sessionStorage.removeItem("lamontana-operacion-local"));
 },[]);
 const refresh=useCallback(async(force=false)=>{
  try{const a=await read<{disponible:boolean;autorizado:boolean}>(api+"/estado");setAccess(a);
   if(a.autorizado&&(!dirtyRef.current||force)){const v=await read<Settings>(api+"/configuracion");setSettings(v);setValues({...v.valores,smtpPassword:""});setDirty(false);dirtyRef.current=false;}
   if(!a.autorizado){setSettings(null);setValues({});setDirty(false);dirtyRef.current=false;}
  }catch(e){setError(failure(e,"No pudimos conectar con la instalación. Si cambiaste la red o el puerto, abrí la dirección indicada en la ventana de Windows."));}
 },[]);
 useEffect(()=>{void refresh();function focus(){void refresh();}window.addEventListener("focus",focus);return()=>window.removeEventListener("focus",focus);},[refresh]);
 useEffect(()=>{
  if(!pending||!["PENDIENTE","EN_CURSO"].includes(pending.estado))return;
  let active=true;
  const timer=setInterval(()=>{void read<RequestState>(api+"/solicitudes/"+pending.id).then(r=>{
   if(!active)return;setPending(old=>({...r,enlace:old?.enlace}));
   if(!["PENDIENTE","EN_CURSO"].includes(r.estado)){operation.current=null;setMessage(r.resultado);void refresh(r.accion==="CONFIGURAR");}
  }).catch(()=>{if(active)setMessage("Esperando a que la instalación vuelva a responder. Consultá también la ventana de Windows.");});},2500);
  return()=>{active=false;clearInterval(timer);};
 },[pending?.id,pending?.estado,refresh]);
 async function request(action:string,retry=false){
  if(running.current)return;
  if(!retry){
   if(action==="CONFIGURAR"&&!window.confirm("Se aplicarán los cambios de correo y red y se reiniciará La Montaña. Guardá antes cualquier trabajo pendiente. Si falla el arranque, se recuperará la configuración anterior. ¿Continuar?"))return;
   operation.current={operacion:crypto.randomUUID(),accion:action,...action==="CONFIGURAR"?{valores:values,version:settings?.version}:{}};
  }
  running.current=true;setBusy(true);setError("");setMessage("");
  try{const r=await secureMutation(api+"/solicitudes",JSON.stringify(operation.current),"application/json");const v=await r.json() as RequestState;
   const profile=settings?.perfil??"STANDARD";
   sessionStorage.setItem("lamontana-operacion-local",v.id);
   setPending({...v,enlace:v.enlace??`lamontana-${profile.toLowerCase()}://local/${v.id}`});
   if(action==="CONFIGURAR")setValues(old=>({...old,smtpPassword:""}));
  }catch(e){setError(failure(e,"No se pudo conectar para preparar la operación. Podés recuperar la misma solicitud."));}
  finally{running.current=false;setBusy(false);}
 }
 async function check(path:string,body?:unknown){if(running.current)return;running.current=true;setBusy(true);setError("");try{const r=await secureMutation(api+path,body?JSON.stringify(body):undefined,body?"application/json":undefined);setMessage((await r.json()).mensaje);}catch(e){setError(failure(e,"No se pudo conectar para completar la prueba."));}finally{running.current=false;setBusy(false);}}
 async function refreshPrinters(){setBusy(true);setError("");try{const v=await read<{colas:{cola:string;nombre:string}[]}>("/api/operacion/impresoras/conexiones-locales");setPrinters(v.colas);}catch(e){setError(failure(e,"No pudimos conectar para consultar las impresoras."));}finally{setBusy(false);}}
 function change(key:string,value:string){setValues(v=>({...v,[key]:value}));setDirty(true);dirtyRef.current=true;}
 const locked=busy||!!pending&&["PENDIENTE","EN_CURSO"].includes(pending.estado);
 const field=(key:string,label:string,type="text",required=false)=><label>{label}<input name={key} type={type} value={values[key]??""} onChange={e=>change(key,e.target.value)} required={required} maxLength={key==="smtpPassword"?512:254} autoComplete={key==="smtpPassword"?"new-password":"off"}/></label>;
 return <section className="installation-settings admin-card" aria-labelledby="installation-settings-title">
  <header><div><h2 id="installation-settings-title">Esta instalación</h2><p>Correo, conexión e impresoras de la PC. Solo el propietario puede cambiarlos, confirmando el acceso en Windows.</p></div><button className="admin-button secondary" type="button" disabled={busy} onClick={()=>void refresh()}>Actualizar estado</button></header>
  {error&&<p className="admin-warning" role="alert">{error}{operation.current&&!pending&&<button type="button" className="admin-button secondary" disabled={busy} onClick={()=>void request(operation.current!.accion,true)}>Recuperar la misma solicitud</button>}</p>}
  {message&&<p role="status" className="client-note">{message}</p>}
  {!access&&<p role="status">Consultando la instalación…</p>}
  {access&&!access.disponible&&<p>Esta función requiere el instalador de Windows actualizado. La configuración operativa de la imprenta sigue disponible debajo.</p>}
  {access?.disponible&&!access.autorizado&&<div className="installation-local-access"><p>Desde la PC instalada, habilitá esta sesión y aceptá la solicitud en la ventana de Windows. El acceso dura 20 minutos.</p><button className="admin-button" disabled={locked} onClick={()=>void request("AUTORIZAR")}>Habilitar configuración en esta PC</button></div>}
  {pending&&<div className="installation-operation" role="status"><strong>{pending.estado==="PENDIENTE"?"Falta confirmar en Windows":pending.estado==="EN_CURSO"?"Operación en curso":({COMPLETADA:"Operación completada",RECUPERADA:"Configuración anterior recuperada",CANCELADA:"Operación cancelada",VENCIDA:"Solicitud vencida",ERROR:"Se requiere atención"} as Record<string,string>)[pending.estado]??pending.estado}</strong><p>{pending.resultado}</p>{pending.estado==="PENDIENTE"&&pending.enlace&&<a className="admin-button" href={pending.enlace}>Continuar en Windows</a>}{pending.estado==="PENDIENTE"&&<p>Permití abrir la herramienta local. Si cancelás, podés volver a abrirla mientras la solicitud no venza. No cambies de PC para confirmarla.</p>}{!["PENDIENTE","EN_CURSO"].includes(pending.estado)&&<button className="admin-button secondary" onClick={()=>setPending(null)}>Cerrar resultado</button>}</div>}
  {access?.autorizado&&settings&&<>
   <nav className="installation-section-links" aria-label="Ajustes de instalación"><a href="#instalacion-correo">Correo</a><a href="#instalacion-red">Red y publicación</a><a href="#instalacion-impresoras">Impresoras</a><a href="#instalacion-estado">Estado</a></nav>
   <form onSubmit={e=>{e.preventDefault();void request("CONFIGURAR");}}><fieldset disabled={locked}>
    <details id="instalacion-correo" open><summary>Correo</summary>
     <label>Cómo enviar los mensajes<select value={values.correoModo} onChange={e=>change("correoModo",e.target.value)} disabled={settings.perfil==="DESARROLLO"}><option value="NINGUNO">Sin configurar</option><option value="REAL">Correo real</option><option value="LOCAL">Buzón local de pruebas</option></select></label>
     {values.correoModo==="LOCAL"?<p className="admin-warning"><strong>Buzón local de pruebas.</strong> Los mensajes se guardan en esta PC y no llegan a destinatarios reales. El buzón se inicia con La Montaña.</p>:values.correoModo==="NINGUNO"?<p>La imprenta todavía no puede enviar mensajes. Elegí correo real o un buzón local para las pruebas.</p>:<><p>Usá los datos que te entregó tu proveedor de correo. Una contraseña vacía conserva la guardada si mantenés el mismo usuario.</p><div className="installation-fields">{field("smtpHost","Servidor SMTP","text",true)}{field("smtpPuerto","Puerto SMTP","number",true)}<label>Cifrado<select value={values.seguridad} onChange={e=>change("seguridad",e.target.value)}><option>STARTTLS</option><option>TLS</option><option>Sin cifrado</option></select></label>{field("smtpFrom","Dirección remitente","email",true)}{field("smtpUser","Usuario del proveedor")}{field("smtpPassword",settings.tieneClave?"Nueva contraseña (ya hay una guardada)":"Contraseña del proveedor","password")}</div><p>Los valores habituales son 587 con STARTTLS o 465 con TLS; confirmalos con tu proveedor.</p></>}
    </details>
    <details id="instalacion-red"><summary>Red y publicación</summary><p>Acceso local: <a href={settings.entradaLocal}>{settings.entradaLocal}</a>{settings.entradaPublica&&<> · Acceso público: <a href={settings.entradaPublica}>{settings.entradaPublica}</a></>}</p><p>Conservá 127.0.0.1 para trabajar solo en esta PC. Para la red de la imprenta, indicá una IPv4 asignada a este equipo. Los cambios pueden modificar la dirección de acceso.</p><div className="installation-fields">{field("bind","Dirección IPv4 de esta PC","text",true)}{field("webPuerto","Primer puerto TCP (se reservan siete)","number",true)}{settings.perfil==="STANDARD"&&field("dominio","Dominio HTTPS atendido por La Montaña (Caddy)")}{settings.perfil==="STANDARD"&&field("origenProxy","Origen HTTPS de un proxy externo o Funnel")}</div><p>Elegí dominio de Caddy u origen del proxy externo, dejando vacío el otro. DNS, túnel y reglas de red se preparan por separado.</p></details>
    <div className="admin-actions"><button className="admin-button" disabled={!dirty}>Revisar y aplicar cambios en Windows</button>{dirty&&<button className="admin-button secondary" type="button" onClick={()=>{if(window.confirm("¿Descartar los cambios de este formulario?"))void refresh(true);}}>Descartar edición</button>}</div>
   </fieldset></form>
   <details><summary>Comprobar el correo guardado</summary><p>Primero aplicá cualquier cambio. Enviá un código a una dirección que puedas consultar y confirmá su recepción.</p>{settings.buzon&&<a className="admin-button secondary" href={settings.buzon} target="_blank" rel="noopener noreferrer">Abrir buzón local en esta PC</a>}<form onSubmit={e=>{e.preventDefault();void check("/correo",{destino:new FormData(e.currentTarget).get("destino")});}} className="installation-check"><label>Dirección de prueba<input name="destino" type="email" required maxLength={254}/></label><button className="admin-button" disabled={locked||dirty||settings.valores.correoModo==="NINGUNO"}>Enviar código</button></form><form onSubmit={e=>{e.preventDefault();void check("/correo/confirmar",{codigo:String(new FormData(e.currentTarget).get("codigo")).trim().toUpperCase()});}} className="installation-check"><label>Código recibido<input name="codigo" required maxLength={12} minLength={12} autoComplete="one-time-code"/></label><button className="admin-button secondary" disabled={locked}>Confirmar recepción</button></form></details>
   <details id="instalacion-impresoras"><summary>Impresoras</summary><p>Agregá la impresora por USB o red. Si necesita un controlador o permisos de administrador, continuará el asistente de Windows. Después vinculala con el equipo de la sucursal.</p><div className="admin-actions"><button className="admin-button" disabled={locked} onClick={()=>void request("IMPRESORAS")}>Agregar o preparar impresora en Windows</button><button className="admin-button secondary" disabled={busy} onClick={()=>void refreshPrinters()}>Consultar impresoras instaladas</button><a className="admin-button secondary" href="/administracion/impresoras">Asociar impresora y gestionar papel</a></div>{printers.length>0&&<ul>{printers.map(p=><li key={p.cola}>{p.nombre}</li>)}</ul>}<p>Agregar una impresora no imprime una prueba ni cambia la predeterminada.</p></details>
   <details id="instalacion-estado"><summary>Estado y comprobaciones</summary><p><strong>{settings.estado}</strong> · {settings.detalle}</p><p>Perfil: {settings.perfil}. Si la aplicación no arranca, abrí Mantenimiento desde Inicio en Windows y elegí Iniciar o recuperar La Montaña.</p><button className="admin-button secondary" disabled={locked||dirty} onClick={()=>void check("/publicacion")}>Comprobar HTTPS desde esta PC</button><p>Una respuesta desde esta PC no confirma el acceso desde otra red. Los respaldos, la restauración y la desinstalación siguen disponibles en Mantenimiento.</p></details>
  </>}
 </section>;
}
