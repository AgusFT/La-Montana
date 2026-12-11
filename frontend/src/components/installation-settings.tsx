"use client";
import {useCallback,useEffect,useRef,useState} from "react";
import {InstallationContinue,useInstallation} from "./installation-guide";
import {useNavigationGuard} from "@/components/navigation-boundary";
import {MutationError,secureMutation} from "@/lib/secure-mutation";

type Settings={entradaLocal:string;entradaPublica:string;perfil:string;valores:Record<string,string>;tieneClave:boolean;version:string;estado:string;detalle:string;buzon:string};
type RequestState={id:string;accion:string;estado:string;resultado:string;vence:number;enlace?:string};
type Access={disponible:boolean;autorizado:boolean;entradaServidor?:string;control?:number;reto?:string;correo:{gestionada:boolean;modo:string;configurado:boolean}};
type Area = "guardar" | "impresoras" | "estado";
type Notice = {area:Area; kind:"progreso"|"exito"|"error"; text:string};
function mailLabel(mode:string){return mode==="LOCAL"?"buzón local Mailpit":mode==="REAL"?"proveedor de correo real":"sin configurar";}
function openSection(id:string){const section=document.getElementById(id==="instalacion-prueba"?"instalacion-correo":id);if(section instanceof HTMLDetailsElement){section.open=true;section.scrollIntoView({block:"start",behavior:"smooth"});section.querySelector("summary")?.focus();}}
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
 const [notice,setNotice]=useState<Notice|null>(null);
 const noticeElement=useRef<HTMLDivElement>(null);
 const {refresh:refreshGuide}=useInstallation();
 useEffect(()=>{
   const element=noticeElement.current;
   if(!element||!notice)return;
   const section=element.closest("details");
   if(section)section.open=true;
   element.focus({preventScroll:true});
   const rect=element.getBoundingClientRect();
   if(rect.top<72||rect.bottom>window.innerHeight-12)element.scrollIntoView({block:"center",behavior:"instant"});
 },[notice]);
 const [busy,setBusy]=useState(false),[error,setError]=useState(""),[printers,setPrinters]=useState<{cola:string;nombre:string}[]>([]);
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
   setError("");return a;
  }catch(e){setError(failure(e,"No pudimos conectar con el servidor. Si cambiaste la red o el puerto, abrí la dirección indicada en la ventana de Windows."));}
 },[]);
 useEffect(()=>{void refresh();function focus(){void refresh();}window.addEventListener("focus",focus);return()=>window.removeEventListener("focus",focus);},[refresh]);
 useEffect(()=>{
   if(!pending)return;
   const {id,accion,estado,resultado}=pending;
   const area=accion==="CONFIGURAR"?"guardar":"impresoras";
   let active=true;
   if(estado==="PENDIENTE"||estado==="EN_CURSO"){
     const text=estado==="PENDIENTE"?"Esperando el permiso de Windows.":area==="guardar"?"Guardando los ajustes del servidor…":"Preparando las impresoras en Windows…";
     setNotice({area,kind:"progreso",text});
     let timer:ReturnType<typeof setTimeout>;
     async function poll(){
       try{
         const r=await read<RequestState>(api+"/solicitudes/"+id);
         if(!active)return;
         if(r.estado!==estado){setPending(r);return;}
       }catch{
         if(active)setNotice(previous=>previous?.text==="Esperando el reinicio del servidor…" ? previous : {area,kind:"progreso",text:"Esperando el reinicio del servidor…"});
       }
       if(active)timer=setTimeout(poll,1500);
     }
     timer=setTimeout(poll,700);
     return ()=>{active=false;clearTimeout(timer);};
   }
   operation.current=null;
   sessionStorage.removeItem("lamontana-operacion-local");
   async function finish(){
     const applied=estado==="COMPLETADA";
     const saved=await refresh(applied&&area==="guardar");
     if(!active)return;
     if(applied&&area==="guardar"){
       const text=saved ? "Cambios guardados. Correo guardado: "+mailLabel(saved.correo.modo)+"." : "Windows aplicó los cambios. Volvé a cargar la página para consultar los ajustes guardados.";
       setNotice({area,kind:"exito",text});void refreshGuide();
     }else{
       setNotice({area,kind:applied?"exito":"error",text:resultado||"La operación no se completó. Revisá los datos y volvé a intentarlo."});
     }
     setPending(null);
   }
   void finish();
   return ()=>{active=false;};
 },[pending,refresh,refreshGuide]);
 async function request(action:string,retry=false){
   if(running.current)return;
   const area=action==="CONFIGURAR"?"guardar":"impresoras";
   if(!retry)operation.current={operacion:idOperacion(),accion:action,...action==="CONFIGURAR"?{valores:values,version:settings?.version}:{}};
   running.current=true;setBusy(true);setError("");
   setNotice({area,kind:"progreso",text:"Preparando la solicitud para Windows…"});
   try{
     const r=await secureMutation(api+"/solicitudes",JSON.stringify(operation.current),"application/json");
     const v=await r.json() as RequestState;
     sessionStorage.setItem("lamontana-operacion-local",v.id);
     setPending(v);
     if(v.estado==="PENDIENTE"&&v.enlace&&asistente.current)asistente.current.src=v.enlace;
   }catch(e){
     if(e instanceof MutationError&&!e.uncertain)operation.current=null;
     setNotice({area,kind:"error",text:failure(e,"No pudimos preparar la operación. Revisá la conexión con el servidor y volvé a intentarlo.")});
   }finally{running.current=false;setBusy(false);}
 }
 async function checkPublication(){
   if(running.current)return;
   running.current=true;setBusy(true);setNotice(null);
   try{const r=await secureMutation(api+"/publicacion");setNotice({area:"estado",kind:"exito",text:(await r.json()).mensaje});}
   catch(e){setNotice({area:"estado",kind:"error",text:failure(e,"No pudimos comprobar la dirección HTTPS del servidor.")});}
   finally{running.current=false;setBusy(false);}
 }
 async function refreshPrinters(){
   setBusy(true);setNotice(null);
   try{
     const v=await read<{colas:{cola:string;nombre:string}[]}>("/api/operacion/impresoras/conexiones-locales");
     setPrinters(v.colas);setNotice({area:"impresoras",kind:"exito",text:v.colas.length?"Se actualizó la lista de impresoras instaladas.":"Windows no tiene impresoras instaladas."});
   }catch(e){setNotice({area:"impresoras",kind:"error",text:failure(e,"No pudimos consultar las impresoras instaladas en el servidor.")});}
   finally{setBusy(false);}
 }
 function change(key:string,value:string){setNotice(null);operation.current=null;setValues(v=>({...v,[key]:value}));setDirty(true);dirtyRef.current=true;}
 function save(form:HTMLFormElement){
   const invalid=form.querySelector<HTMLInputElement>("input:invalid");
   if(invalid){
     const section=invalid.closest("details");if(section)section.open=true;
     const label=invalid.labels?.[0]?.firstChild?.textContent??invalid.name;
     setNotice({area:"guardar",kind:"error",text:"Revisá el campo «"+label+"». "+invalid.validationMessage});return;
   }
   void request("CONFIGURAR");
 }
 const locked=busy||!!pending;
 useNavigationGuard({dirty,blocked:locked});
 function feedback(area:Area){
   if(!notice||notice.area!==area)return null;
   return <div className="installation-operation" data-result={notice.kind} ref={noticeElement} tabIndex={-1} role={notice.kind==="error"?"alert":"status"}>
     <strong>{notice.text}</strong>
     {pending?.estado==="PENDIENTE"&&pending.enlace&&<a className="admin-button secondary" href={pending.enlace} target="asistente-windows">Volver a abrir Windows</a>}
     {notice.kind==="error"&&operation.current&&!pending&&<button type="button" className="admin-button secondary" disabled={busy} onClick={()=>void request(operation.current!.accion,true)}>Recuperar la misma solicitud</button>}
     {area==="guardar"&&notice.kind==="exito"&&access?.correo.configurado&&<InstallationContinue disabled={locked||dirty}/>}
   </div>;
 }
 const field=(key:string,label:string,type="text",required=false)=><label>{label}<input aria-describedby={`help-${key}`} name={key} type={type} min={type==="number"?1:undefined} max={key==="smtpPuerto"?65535:undefined} value={values[key]??""} onChange={e=>change(key,e.target.value)} required={required} maxLength={key==="smtpPassword"?512:254} autoComplete={key==="smtpPassword"?"new-password":"off"}/><small id={`help-${key}`}>{fieldHelp[key]}</small></label>;
 return <section className="installation-settings admin-card" aria-labelledby="installation-settings-title">
  <iframe name="asistente-windows" ref={asistente} title="Herramienta de Windows" hidden/>
  <header><div><h2 id="installation-settings-title">Configuración del servidor</h2><p>Desde la PC que hace de servidor para el programa podés configurar el correo, cambiar la dirección de acceso y preparar las impresoras.</p></div></header>
  {error&&<p className="admin-warning" role="alert">{error}</p>}
  {!access&&<p role="status">Consultando el servidor…</p>}
  {access&&!access.disponible&&<p>Esta función requiere el instalador de Windows actualizado. La configuración operativa de la imprenta sigue disponible debajo.</p>}
  {access?.disponible&&<div className="installation-saved-status"><strong>Correo guardado: {mailLabel(access.correo.modo)}</strong>
    {access.correo.configurado ? !(notice?.area==="guardar"&&notice.kind==="exito")&&<InstallationContinue disabled={locked||dirty}/> : <p>Elegí el modo de correo y pulsá Guardar cambios para completar este paso.</p>}
  </div>}
  {access?.disponible&&!access.autorizado&&<p className="admin-note">Para editar estos ajustes, abrí La Montaña en la PC servidor{access.entradaServidor&&<> desde <strong>{access.entradaServidor}</strong></>} e ingresá con tu cuenta de propietario.</p>}
  {access?.autorizado&&settings&&<>
   <form noValidate onSubmit={e=>{e.preventDefault();save(e.currentTarget);}}><fieldset disabled={locked}>
    <details id="instalacion-correo" open><summary>Correo</summary><p>La Montaña envía códigos para recuperar cuentas, comprobar acciones y activar la configuración. Elegí cómo se enviarán: a destinatarios reales con un proveedor SMTP, o a Mailpit para practicar en esta PC. Guardá el modo que quieras usar y elegí Continuar para abrir el siguiente paso pendiente.</p>
     <label>Cómo enviar los mensajes<select value={values.correoModo} onChange={e=>change("correoModo",e.target.value)} disabled={settings.perfil==="DESARROLLO"}><option value="NINGUNO">Sin configurar</option><option value="REAL">Correo real</option><option value="LOCAL">Buzón local de pruebas</option></select><small>Con «Sin configurar», la imprenta todavía no puede enviar mensajes. En Standard podés elegir correo real o el buzón de pruebas. El perfil Desarrollo usa el buzón de pruebas.</small></label>
     {values.correoModo==="LOCAL"?<p className="admin-warning"><strong>Buzón local de pruebas.</strong> Los mensajes se guardan en esta PC y no llegan a destinatarios reales. Mailpit se inicia con La Montaña y conserva los mensajes después de reiniciar.</p>:values.correoModo==="NINGUNO"?<p>La imprenta todavía no puede enviar mensajes. Elegí correo real o un buzón local para las pruebas.</p>:<><p>Usá los datos que te entregó tu proveedor de correo. Una contraseña vacía conserva la guardada si mantenés el mismo usuario.</p><div className="installation-fields">{field("smtpHost","Servidor SMTP","text",true)}{field("smtpPuerto","Puerto SMTP","number",true)}<label>Cifrado<select value={values.seguridad} onChange={e=>change("seguridad",e.target.value)}><option>STARTTLS</option><option>TLS</option><option>Sin cifrado</option></select><small>STARTTLS y TLS cifran la conexión de formas distintas. Seleccioná la opción indicada por tu proveedor; «Sin cifrado» solo corresponde a un servidor que lo requiera expresamente.</small></label>{field("smtpFrom","Dirección remitente","email",true)}{field("smtpUser","Usuario del proveedor")}{field("smtpPassword",settings.tieneClave?"Nueva contraseña (ya hay una guardada)":"Contraseña del proveedor","password")}</div><p>Los valores habituales son 587 con STARTTLS o 465 con TLS; confirmalos con tu proveedor.</p></>}
     {settings.buzon&&<a className="admin-button secondary" href={settings.buzon} target="_blank" rel="noopener noreferrer">Abrir buzón local en esta PC</a>}
    </details>
    <details id="instalacion-red"><summary>Red y publicación</summary><p>Este apartado decide desde dónde se abre la app; es independiente del modo de correo. Para comenzar solo en esta PC, conservá la dirección y el puerto instalados y dejá vacíos dominio y proxy. No necesitás Internet, HTTPS ni Funnel para probar localmente.</p><p>Acceso local: <a href={settings.entradaLocal}>{settings.entradaLocal}</a>{settings.entradaPublica&&<> · Acceso público: <a href={settings.entradaPublica}>{settings.entradaPublica}</a></>}</p><p>Conservá 127.0.0.1 para trabajar solo en esta PC. Para la red de la imprenta, indicá una IPv4 asignada a este equipo. Los cambios pueden modificar la dirección de acceso.</p><div className="installation-fields">{field("bind","Dirección IPv4 de esta PC","text",true)}{field("webPuerto","Puerto inicial de La Montaña","number",true)}{settings.perfil==="STANDARD"&&field("dominio","Dominio HTTPS atendido por La Montaña (Caddy)")}{settings.perfil==="STANDARD"&&field("origenProxy","Origen HTTPS de un proxy externo o Funnel")}</div><p>Elegí dominio de Caddy u origen del proxy externo, dejando vacío el otro. DNS, túnel y reglas de red se preparan por separado.</p></details>
    <div className="installation-save-row"><p>{dirty?"Al guardar, La Montaña reiniciará sus servicios. Si Windows te pide permiso, aceptá para aplicar los cambios.":"El formulario muestra los ajustes que usa el servidor."}</p>
     <button type="submit" className="admin-button" disabled={!dirty||locked}>Guardar cambios</button></div>
   </fieldset></form>
   {feedback("guardar")}
   <details id="instalacion-impresoras"><summary>Impresoras</summary><p>Para enviar un trabajo desde La Montaña hacen falta dos registros: una cola instalada en Windows y un equipo de la imprenta asociado a esa cola. El controlador es el software del fabricante que permite a Windows comunicarse con la impresora. La cola es el destino al que se envían los trabajos.</p><ol><li>Conectá la impresora por USB o a la red y pulsá Agregar o preparar impresora en Windows. Seguí el asistente; si pide un controlador, usá el de su fabricante.</li><li>Al terminar, pulsá Consultar impresoras instaladas para actualizar la lista de colas detectadas.</li><li>En el paso Recursos registrá el equipo, su sucursal y capacidades. Después abrí Asociar impresora y gestionar papel para elegir la cola detectada y cargar su stock.</li></ol><p>Si un trabajo ya se imprimió fuera de La Montaña, podés registrar esa producción manual sin enviar a una cola. Registrar papel disponible y asociar una cola son acciones distintas.</p><div className="admin-actions"><button className="admin-button" disabled={locked} onClick={()=>void request("IMPRESORAS")}>Agregar o preparar impresora en Windows</button><button className="admin-button secondary" disabled={busy} onClick={()=>void refreshPrinters()}>Consultar impresoras instaladas</button><a className="admin-button secondary" href="/administracion/impresoras">Asociar impresora y gestionar papel</a></div>{feedback("impresoras")}{printers.length>0&&<ul>{printers.map(p=><li key={p.cola}>{p.nombre}</li>)}</ul>}<p>Agregar una impresora no imprime una prueba ni cambia la predeterminada.</p></details>
   <details id="instalacion-estado"><summary>Estado y comprobaciones</summary><p>El estado siguiente corresponde al arranque de los servicios del servidor, no a la activación comercial de la imprenta. «LISTA» indica que el supervisor terminó las comprobaciones de arranque; si aparece un problema, leé el detalle antes de reintentar.</p><p><strong>{settings.estado}</strong> · {settings.detalle}</p><p>Perfil: {settings.perfil}. Si la aplicación no arranca, abrí Mantenimiento desde Inicio en Windows y elegí Iniciar o recuperar La Montaña.</p><button className="admin-button secondary" disabled={locked||dirty} onClick={()=>void checkPublication()}>Comprobar HTTPS desde esta PC</button>{feedback("estado")}<p>Comprobar HTTPS verifica la respuesta y el certificado de la dirección pública desde esta PC. Solo sirve si configuraste dominio o proxy: no es necesario para acceso local y no confirma que otra red pueda entrar. Para esa comprobación abrí la dirección pública desde otro dispositivo y otra conexión.
    Los respaldos y la restauración están en Mantenimiento: respaldar crea una copia de los datos; restaurar reemplaza los datos con una copia elegida. No los uses para guardar ajustes cotidianos: correo y red se guardan con Guardar cambios. Si la app no abre, Mantenimiento permite iniciar o recuperar sus servicios.</p></details>
  </>}
 </section>;
}
