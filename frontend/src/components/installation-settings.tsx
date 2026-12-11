"use client";
import {useCallback,useEffect,useRef,useState} from "react";
import {InstallationContinue} from "./installation-guide";
import {useNavigationGuard} from "@/components/navigation-boundary";
import {secureMutation} from "@/lib/secure-mutation";

type Settings={entradaLocal:string;entradaPublica:string;perfil:string;valores:Record<string,string>;tieneClave:boolean;version:string;estado:string;detalle:string;buzon:string};
type RequestState={id:string;accion:string;estado:string;resultado:string;vence:number;enlace?:string};
type Access={disponible:boolean;autorizado:boolean;entradaServidor?:string;control?:number;reto?:string;correo:{gestionada:boolean;modo:string;configurado:boolean;comprobado:boolean;fecha:string}};
function openSection(id:string){const section=document.getElementById(id);if(section instanceof HTMLDetailsElement){section.open=true;section.scrollIntoView({block:"start",behavior:"smooth"});section.querySelector("summary")?.focus();}}
const fieldHelp:Record<string,string>={
 smtpHost:"Nombre del servidor de envío de tu proveedor, por ejemplo smtp.tuproveedor.com. No es la dirección de tu página web.",
 smtpPuerto:"Puerto del servidor SMTP: suele ser 587 con STARTTLS o 465 con TLS. Usá el número que te indique el proveedor.",
 smtpFrom:"Dirección que verán los destinatarios, por ejemplo pedidos@tuimprenta.com. El proveedor debe permitir enviar desde ella.",
 smtpUser:"Usuario para iniciar sesión en el servidor SMTP; suele ser la dirección de correo completa. Dejalo vacío solo si el servidor no requiere autenticación.",
 smtpPassword:"Contraseña SMTP o contraseña de aplicación emitida por el proveedor. Dejala vacía para conservar la guardada si no cambiaste el usuario; nunca se muestra la clave existente.",
 bind:"127.0.0.1 permite abrir La Montaña solo en esta PC. Para otras PC de la misma red, indicá la IPv4 asignada a esta máquina, por ejemplo 192.168.1.50. Esa dirección debe mantenerse estable.",
 webPuerto:"Conservá el valor instalado si el acceso funciona. Es el primer número de un bloque de siete puertos consecutivos que usa La Montaña; el asistente comprueba que estén libres. Cambiarlo modifica las direcciones de la app y de Mailpit.",
 dominio:"Opcional: solo el nombre, por ejemplo imprenta.ejemplo.com, sin https:// ni barras. Caddy es el servidor incluido que administra HTTPS y el certificado para ese dominio. Requiere preparar DNS y conexión desde Internet.",
 origenProxy:"Opcional: dirección HTTPS pública completa, por ejemplo https://imprenta.ejemplo.ts.net. Usala si un proxy o Tailscale Funnel ya dirige las conexiones hacia La Montaña. El túnel se prepara fuera de este formulario."
};
const api="/api/admin/instalacion";
function failure(error:unknown,fallback:string){return error instanceof Error&&!(error instanceof TypeError)?error.message:fallback;}
async function read<T>(path:string):Promise<T>{const r=await fetch(path,{cache:"no-store",credentials:"same-origin"});const value=await r.json();if(!r.ok)throw Error(value?.mensaje??"No pudimos consultar el servidor.");return value as T;}
async function accesoDesdeServidor():Promise<Access>{
 const access=await read<Access>(api+"/estado");
 if(access.autorizado||!access.disponible||access.entradaServidor!==location.origin||!access.reto||!access.control)return access;
 try{
   // Este puerto pertenece al equipo donde corre el navegador, incluso al conectarse por LAN.
   const proof=await fetch(`http://127.0.0.1:${access.control}/api/instalador/presencia/${access.reto}`,{
     credentials:"omit",cache:"no-store",redirect:"error",referrerPolicy:"no-referrer",signal:AbortSignal.timeout(4000)
   });
   if(!proof.ok)return access;
   const {firma}=await proof.json();
   await secureMutation(api+"/presencia",JSON.stringify({reto:access.reto,firma}),"application/json");
   return {...access,autorizado:true};
 }catch{return access;}
}
function idOperacion(){
 const bytes=crypto.getRandomValues(new Uint8Array(16));
 bytes[6]=(bytes[6]&15)|64;bytes[8]=(bytes[8]&63)|128;
 return Array.from(bytes,(b,i)=>([4,6,8,10].includes(i)?"-":"")+b.toString(16).padStart(2,"0")).join("");
}
export function InstallationSettings(){
 const [access,setAccess]=useState<Access|null>(null),[settings,setSettings]=useState<Settings|null>(null);
 const [values,setValues]=useState<Record<string,string>>({}),[pending,setPending]=useState<RequestState|null>(null);
 const [busy,setBusy]=useState(false),[error,setError]=useState(""),[message,setMessage]=useState(""),[printers,setPrinters]=useState<{cola:string;nombre:string}[]>([]);
 const asistente=useRef<HTMLIFrameElement>(null);
 const running=useRef(false),operation=useRef<{operacion:string;accion:string;valores?:Record<string,string>;version?:string}|null>(null);
 const [dirty,setDirty]=useState(false),dirtyRef=useRef(false);
 useEffect(()=>{const show=()=>openSection(location.hash.slice(1));show();window.addEventListener("hashchange",show);return()=>window.removeEventListener("hashchange",show);},[!!settings]);
 useEffect(()=>{
  const id=sessionStorage.getItem("lamontana-operacion-local");
  if(id&&/^[a-f0-9-]{36}$/.test(id))void read<RequestState>(api+"/solicitudes/"+id).then(setPending).catch(()=>sessionStorage.removeItem("lamontana-operacion-local"));
 },[]);
 const accesoPendiente=useRef<Promise<Access>|null>(null);
 const refresh=useCallback(async(force=false)=>{
  try{accesoPendiente.current??=accesoDesdeServidor().finally(()=>{accesoPendiente.current=null;});
   const a=await accesoPendiente.current;setAccess(a);
   if(a.autorizado&&(!dirtyRef.current||force)){const v=await read<Settings>(api+"/configuracion");setSettings(v);setValues({...v.valores,smtpPassword:""});setDirty(false);dirtyRef.current=false;}
   if(!a.autorizado){setSettings(null);setValues({});setDirty(false);dirtyRef.current=false;}
  }catch(e){setError(failure(e,"No pudimos conectar con el servidor. Si cambiaste la red o el puerto, abrí la dirección indicada en la ventana de Windows."));}
 },[]);
 useEffect(()=>{void refresh();function focus(){void refresh();}window.addEventListener("focus",focus);return()=>window.removeEventListener("focus",focus);},[refresh]);
 useEffect(()=>{
  if(!pending||!["PENDIENTE","EN_CURSO"].includes(pending.estado))return;
  let active=true;
  const timer=setInterval(()=>{void read<RequestState>(api+"/solicitudes/"+pending.id).then(r=>{
   if(!active)return;setPending(old=>({...r,enlace:old?.enlace}));
   if(!["PENDIENTE","EN_CURSO"].includes(r.estado)){operation.current=null;setMessage("");sessionStorage.removeItem("lamontana-operacion-local");
     const applied=r.accion==="CONFIGURAR"&&r.estado==="COMPLETADA";
     void refresh(applied).then(()=>{if(applied)openSection("instalacion-prueba");});}
  }).catch(()=>{if(active)setMessage("Esperando a que el servidor vuelva a responder. Consultá también la ventana de Windows.");});},2500);
  return()=>{active=false;clearInterval(timer);};
 },[pending?.id,pending?.estado,refresh]);
 async function request(action:string,retry=false){
  if(running.current)return;
  if(!retry){
   operation.current={operacion:idOperacion(),accion:action,...action==="CONFIGURAR"?{valores:values,version:settings?.version}:{}};
  }
  running.current=true;setBusy(true);setError("");setMessage("");
  try{const r=await secureMutation(api+"/solicitudes",JSON.stringify(operation.current),"application/json");const v=await r.json() as RequestState;
   const profile=settings?.perfil??"STANDARD";
   sessionStorage.setItem("lamontana-operacion-local",v.id);
   const enlace=`lamontana-${profile.toLowerCase()}://local/${v.id}`;
   setPending({...v,enlace});
   if(v.estado==="PENDIENTE"&&asistente.current)asistente.current.src=enlace;
  }catch(e){setError(failure(e,"No se pudo conectar para preparar la operación. Podés recuperar la misma solicitud."));}
  finally{running.current=false;setBusy(false);}
 }
 async function check(path:string,body?:unknown){if(running.current)return;running.current=true;setBusy(true);setError("");try{const r=await secureMutation(api+path,body?JSON.stringify(body):undefined,body?"application/json":undefined);setMessage((await r.json()).mensaje);await refresh();}catch(e){setError(failure(e,"No se pudo conectar para completar la prueba."));}finally{running.current=false;setBusy(false);}}
 async function refreshPrinters(){setBusy(true);setError("");try{const v=await read<{colas:{cola:string;nombre:string}[]}>("/api/operacion/impresoras/conexiones-locales");setPrinters(v.colas);}catch(e){setError(failure(e,"No pudimos conectar para consultar las impresoras."));}finally{setBusy(false);}}
 function change(key:string,value:string){setValues(v=>({...v,[key]:value}));setDirty(true);dirtyRef.current=true;}
 const locked=busy||!!pending&&["PENDIENTE","EN_CURSO"].includes(pending.estado);
 useNavigationGuard({dirty,blocked:locked});
 const field=(key:string,label:string,type="text",required=false)=><label>{label}<input aria-describedby={`help-${key}`} name={key} type={type} value={values[key]??""} onChange={e=>change(key,e.target.value)} required={required} maxLength={key==="smtpPassword"?512:254} autoComplete={key==="smtpPassword"?"new-password":"off"}/><small id={`help-${key}`}>{fieldHelp[key]}</small></label>;
 return <section className="installation-settings admin-card" aria-labelledby="installation-settings-title">
  <iframe name="asistente-windows" ref={asistente} title="Herramienta de Windows" hidden/>
  <header><div><h2 id="installation-settings-title">Configuración del servidor</h2><p>Desde la PC que hace de servidor para el programa podés configurar el correo, cambiar la dirección de acceso y preparar las impresoras.</p></div></header>
  {error&&<p className="admin-warning" role="alert">{error}{operation.current&&!pending&&<button type="button" className="admin-button secondary" disabled={busy} onClick={()=>void request(operation.current!.accion,true)}>Recuperar la misma solicitud</button>}</p>}
  {message&&<p role="status" className="client-note">{message}</p>}
  {!access&&<p role="status">Consultando el servidor…</p>}
  {access&&!access.disponible&&<p>Esta función requiere el instalador de Windows actualizado. La configuración operativa de la imprenta sigue disponible debajo.</p>}
  {access?.disponible&&<div className="installation-saved-status"><strong>Correo guardado: {access.correo.modo==="LOCAL"?"buzón local Mailpit":access.correo.modo==="REAL"?"proveedor de correo real":"sin configurar"}</strong><p>{access.correo.comprobado?`Recepción comprobada y guardada${access.correo.fecha?" el "+new Date(access.correo.fecha).toLocaleString("es-AR"):""}.`:access.correo.configurado?"Los parámetros están guardados. Falta enviar una prueba y confirmar el código recibido para completar este paso.":"Elegí un modo de correo y aplicalo. Después enviá y confirmá una prueba para completar el primer paso."}</p>{access.correo.comprobado&&<InstallationContinue disabled={locked||dirty}/>}</div>}
  {access?.disponible&&!access.autorizado&&<p className="admin-note">Para editar estos ajustes, abrí La Montaña en la PC servidor{access.entradaServidor&&<> desde <strong>{access.entradaServidor}</strong></>} e ingresá con tu cuenta de propietario.</p>}
  {pending&&<div className="installation-operation" role="status"><strong>{({PENDIENTE:"Esperando el permiso de Windows",EN_CURSO:"Aplicando cambios",COMPLETADA:"Operación completada",RECUPERADA:"Configuración anterior recuperada",CANCELADA:"Operación cancelada",VENCIDA:"Solicitud vencida",ERROR:"Se requiere atención"} as Record<string,string>)[pending.estado]??pending.estado}</strong><p>{pending.resultado}</p>{pending.estado==="PENDIENTE"&&pending.enlace&&<a className="admin-button secondary" href={pending.enlace} target="asistente-windows">Volver a abrir Windows</a>}</div>}
  {access?.autorizado&&settings&&<>
   <form onSubmit={e=>{e.preventDefault();void request("CONFIGURAR");}}><fieldset disabled={locked}>
    <details id="instalacion-correo" open><summary>Correo</summary><p>La Montaña envía códigos para recuperar cuentas, comprobar acciones y activar la configuración. Elegí cómo se enviarán: a destinatarios reales con un proveedor SMTP, o a Mailpit para practicar en esta PC. Después de guardar, enviá una prueba desde «Comprobar el correo guardado».</p>
     <label>Cómo enviar los mensajes<select value={values.correoModo} onChange={e=>change("correoModo",e.target.value)} disabled={settings.perfil==="DESARROLLO"}><option value="NINGUNO">Sin configurar</option><option value="REAL">Correo real</option><option value="LOCAL">Buzón local de pruebas</option></select><small>Con «Sin configurar», la imprenta todavía no puede enviar mensajes. En Standard podés elegir correo real o el buzón de pruebas. El perfil Desarrollo usa el buzón de pruebas.</small></label>
     {values.correoModo==="LOCAL"?<p className="admin-warning"><strong>Buzón local de pruebas.</strong> Los mensajes se guardan en esta PC y no llegan a destinatarios reales. Mailpit se inicia con La Montaña y conserva los mensajes después de reiniciar. Para verlo, usá «Abrir buzón local en esta PC» en Comprobar el correo guardado.</p>:values.correoModo==="NINGUNO"?<p>La imprenta todavía no puede enviar mensajes. Elegí correo real o un buzón local para las pruebas.</p>:<><p>Usá los datos que te entregó tu proveedor de correo. Una contraseña vacía conserva la guardada si mantenés el mismo usuario.</p><div className="installation-fields">{field("smtpHost","Servidor SMTP","text",true)}{field("smtpPuerto","Puerto SMTP","number",true)}<label>Cifrado<select value={values.seguridad} onChange={e=>change("seguridad",e.target.value)}><option>STARTTLS</option><option>TLS</option><option>Sin cifrado</option></select><small>STARTTLS y TLS cifran la conexión de formas distintas. Seleccioná la opción indicada por tu proveedor; «Sin cifrado» solo corresponde a un servidor que lo requiera expresamente.</small></label>{field("smtpFrom","Dirección remitente","email",true)}{field("smtpUser","Usuario del proveedor")}{field("smtpPassword",settings.tieneClave?"Nueva contraseña (ya hay una guardada)":"Contraseña del proveedor","password")}</div><p>Los valores habituales son 587 con STARTTLS o 465 con TLS; confirmalos con tu proveedor.</p></>}
    </details>
    <details id="instalacion-red"><summary>Red y publicación</summary><p>Este apartado decide desde dónde se abre la app; es independiente del modo de correo. Para comenzar solo en esta PC, conservá la dirección y el puerto instalados y dejá vacíos dominio y proxy. No necesitás Internet, HTTPS ni Funnel para probar localmente.</p><p>Acceso local: <a href={settings.entradaLocal}>{settings.entradaLocal}</a>{settings.entradaPublica&&<> · Acceso público: <a href={settings.entradaPublica}>{settings.entradaPublica}</a></>}</p><p>Conservá 127.0.0.1 para trabajar solo en esta PC. Para la red de la imprenta, indicá una IPv4 asignada a este equipo. Los cambios pueden modificar la dirección de acceso.</p><div className="installation-fields">{field("bind","Dirección IPv4 de esta PC","text",true)}{field("webPuerto","Puerto inicial de La Montaña","number",true)}{settings.perfil==="STANDARD"&&field("dominio","Dominio HTTPS atendido por La Montaña (Caddy)")}{settings.perfil==="STANDARD"&&field("origenProxy","Origen HTTPS de un proxy externo o Funnel")}</div><p>Elegí dominio de Caddy u origen del proxy externo, dejando vacío el otro. DNS, túnel y reglas de red se preparan por separado.</p></details>
    <div className="installation-save-row"><p>{dirty?"Al guardar, La Montaña reiniciará sus servicios. Si Windows te pide permiso, aceptá para aplicar los cambios.":"El formulario muestra los ajustes que usa el servidor."}</p>
     <button type="submit" className="admin-button" disabled={!dirty||locked}>Guardar cambios</button></div>
   </fieldset></form>
   <details id="instalacion-prueba"><summary>Comprobar el correo guardado</summary><ol><li>Aplicá primero el modo y los parámetros de Correo; esperá a que termine el reinicio.</li><li>Escribí una dirección de prueba y pulsá Enviar código. Con correo real debe ser una casilla que puedas abrir. Con Mailpit podés usar, por ejemplo, prueba@imprenta.test: el mensaje queda solo en el buzón de esta PC.</li><li>Abrí el mensaje «Comprobación de correo de la imprenta» en la casilla real o en Mailpit, según el modo guardado.</li><li>Copiá el código de 12 caracteres y pulsá Confirmar recepción. Ingresá el código dentro de los 15 minutos.</li></ol><p>«Envío aceptado» indica que el servidor recibió el mensaje. El paso se completa al confirmar el código, porque así comprobamos también que podés recibirlo. Si después cambiás los parámetros del correo, repetí esta prueba.</p>{settings.buzon&&<a className="admin-button secondary" href={settings.buzon} target="_blank" rel="noopener noreferrer">Abrir buzón local en esta PC</a>}<form onSubmit={e=>{e.preventDefault();void check("/correo",{destino:new FormData(e.currentTarget).get("destino")});}} className="installation-check"><label>Dirección de prueba<input name="destino" type="email" required maxLength={254}/><small>Destino del mensaje de prueba; no cambia la dirección remitente ni la cuenta propietaria.</small></label><button className="admin-button" disabled={locked||dirty||settings.valores.correoModo==="NINGUNO"}>Enviar código</button></form><form onSubmit={e=>{e.preventDefault();void check("/correo/confirmar",{codigo:String(new FormData(e.currentTarget).get("codigo")).trim().toUpperCase()});}} className="installation-check"><label>Código recibido<input name="codigo" required maxLength={12} minLength={12} autoComplete="one-time-code"/><small>Usá el código del último mensaje de prueba enviado desde esta sesión. Los códigos de activación o de recuperación de cuenta son distintos.</small></label><button className="admin-button secondary" disabled={locked||dirty}>Confirmar recepción</button></form></details>
   <details id="instalacion-impresoras"><summary>Impresoras</summary><p>Para enviar un trabajo desde La Montaña hacen falta dos registros: una cola instalada en Windows y un equipo de la imprenta asociado a esa cola. El controlador es el software del fabricante que permite a Windows comunicarse con la impresora. La cola es el destino al que se envían los trabajos.</p><ol><li>Conectá la impresora por USB o a la red y pulsá Agregar o preparar impresora en Windows. Seguí el asistente; si pide un controlador, usá el de su fabricante.</li><li>Al terminar, pulsá Consultar impresoras instaladas para actualizar la lista de colas detectadas.</li><li>En el paso Recursos registrá el equipo, su sucursal y capacidades. Después abrí Asociar impresora y gestionar papel para elegir la cola detectada y cargar su stock.</li></ol><p>Si un trabajo ya se imprimió fuera de La Montaña, podés registrar esa producción manual sin enviar a una cola. Registrar papel disponible y asociar una cola son acciones distintas.</p><div className="admin-actions"><button className="admin-button" disabled={locked} onClick={()=>void request("IMPRESORAS")}>Agregar o preparar impresora en Windows</button><button className="admin-button secondary" disabled={busy} onClick={()=>void refreshPrinters()}>Consultar impresoras instaladas</button><a className="admin-button secondary" href="/administracion/impresoras">Asociar impresora y gestionar papel</a></div>{printers.length>0&&<ul>{printers.map(p=><li key={p.cola}>{p.nombre}</li>)}</ul>}<p>Agregar una impresora no imprime una prueba ni cambia la predeterminada.</p></details>
   <details id="instalacion-estado"><summary>Estado y comprobaciones</summary><p>El estado siguiente corresponde al arranque de los servicios del servidor, no a la activación comercial de la imprenta. «LISTA» indica que el supervisor terminó las comprobaciones de arranque; si aparece un problema, leé el detalle antes de reintentar.</p><p><strong>{settings.estado}</strong> · {settings.detalle}</p><p>Perfil: {settings.perfil}. Si la aplicación no arranca, abrí Mantenimiento desde Inicio en Windows y elegí Iniciar o recuperar La Montaña.</p><button className="admin-button secondary" disabled={locked||dirty} onClick={()=>void check("/publicacion")}>Comprobar HTTPS desde esta PC</button><p>Comprobar HTTPS verifica la respuesta y el certificado de la dirección pública desde esta PC. Solo sirve si configuraste dominio o proxy: no es necesario para acceso local y no confirma que otra red pueda entrar. Para esa comprobación abrí la dirección pública desde otro dispositivo y otra conexión.
    Los respaldos y la restauración están en Mantenimiento: respaldar crea una copia de los datos; restaurar reemplaza los datos con una copia elegida. No los uses para guardar ajustes cotidianos: correo y red se guardan con Guardar cambios. Si la app no abre, Mantenimiento permite iniciar o recuperar sus servicios.</p></details>
  </>}
 </section>;
}
