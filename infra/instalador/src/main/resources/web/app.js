"use strict";
const token=location.hash.slice(1);history.replaceState(null,"",location.pathname);
const estado=document.querySelector("#estado");
async function api(path,datos){const r=await fetch(`/api/${path}`,{method:datos?"POST":"GET",headers:{Authorization:`Bearer ${token}`},body:datos?new URLSearchParams(datos):undefined,credentials:"omit"});const value=await r.json();if(!r.ok)throw new Error(value.error);return value;}
api("estado").then(v=>{estado.textContent=`${v.sistema} · Versión ${v.version}. ${v.mensaje}`;}).catch(e=>{estado.textContent=e.message;});
async function accion(button,fn){button.disabled=true;estado.classList.remove("error");document.querySelector("#progreso").hidden=false;try{await fn();}catch(e){estado.textContent=e.message;estado.classList.add("error");}finally{button.disabled=false;document.querySelector("#progreso").hidden=true;}}
async function esperar(){for(;;){const v=await api("trabajo");estado.textContent=v.mensaje||v.estado;if(v.estado==="ERROR")throw new Error(v.mensaje);if(v.estado!=="EJECUTANDO")return;await new Promise(r=>setTimeout(r,1500));}}
async function ejecutar(path,datos){await api(path,datos);await esperar();await resumen();}
function texto(root,tag,value){const node=document.createElement(tag);node.textContent=value;root.append(node);return node;}
async function verificar(){const v=await api("dependencias");const root=document.querySelector("#dependencias");root.replaceChildren();for(const d of v.dependencias){const item=document.createElement("details");texto(item,"summary",`${d.id}: ${d.estado.replaceAll("_"," ").toLowerCase()}`);texto(item,"p",d.detalle);root.append(item);}estado.textContent="Verificación terminada. Revisá los componentes pendientes antes de instalar.";}
function mostrarModo(){const modo=document.querySelector("#modo").value;for(const node of document.querySelectorAll("[data-modo]")){node.hidden=node.dataset.modo!==modo;for(const field of node.querySelectorAll("input,select"))field.disabled=node.hidden;}document.querySelector("#descripcion-modo").textContent=modo==="DESARROLLO"?"Acceso desde esta PC, correos de prueba en Mailpit y simulaciones identificadas para los flujos de prueba.":"Alojamiento público con base nueva, HTTPS y SMTP real. Sin Internet no simula operaciones exitosas.";}
async function resumen(){
 const v=await api("instalacion");const root=document.querySelector("#resumen");root.replaceChildren();
 document.querySelector("#publicacion").hidden=!v.existe||v.modo!=="STANDARD";
 document.querySelector("#mantenimiento").hidden=!v.existe||["PREPARADA","CUENTAS_PENDIENTES"].includes(v.estado);
 document.querySelector("#nueva").hidden=v.existe&&!["PREPARADA","CUENTAS_PENDIENTES"].includes(v.estado);
 if(v.existe){
  texto(root,"h3",`${v.modo==="STANDARD"?"Standard":"Modo Desarrollo"} · ${v.version}`);
  texto(root,"p",`Instalación: ${v.estado.replaceAll("_"," ").toLowerCase()}. Servicios: ${v.disponible?"saludables":"detenidos o con comprobaciones pendientes"}.`);
  if(v.url&&v.disponible){const a=texto(root,"a","Abrir La Montaña");a.href=v.url;a.target="_blank";a.rel="noreferrer";}
  if(v.urlMailpit&&v.disponible){const p=document.createElement("p");const a=texto(p,"a","Ver correos de prueba en Mailpit");a.href=v.urlMailpit;a.target="_blank";a.rel="noreferrer";root.append(p);}
  if(v.modo==="STANDARD")texto(root,"p",`Acceso público: ${v.publicoConfirmadoEn?"confirmado":"pendiente"}. SMTP: ${v.smtpConfirmadoEn?"confirmado":"pendiente"}. Arranque tras reinicio: ${v.arranqueVerificado==="true"?"comprobado":"pendiente"}.`);
  const details=document.createElement("details");texto(details,"summary","Estado de los servicios");texto(details,"pre",v.servicios);root.append(details);
  document.querySelector("#modo").value=v.modo;mostrarModo();
 }else texto(root,"p","No se encontró una instalación identificada en esta carpeta. Podés preparar una nueva si está vacía.");
 const node=document.querySelector("#enlace-publico");node.replaceChildren();if(v.pruebaPublica){const a=texto(node,"a",v.pruebaPublica);a.href=v.pruebaPublica;a.rel="noreferrer";a.target="_blank";}
}
function conectarFormulario(id,path){document.querySelector(`#${id}`).onsubmit=e=>{e.preventDefault();const data=Object.fromEntries(new FormData(e.target));for(const password of e.target.querySelectorAll('input[type="password"]'))password.value="";accion(e.submitter,()=>ejecutar(path,data));};}
document.querySelector("#modo").onchange=mostrarModo;mostrarModo();
document.querySelector("#verificar").onclick=e=>accion(e.target,verificar);
document.querySelector("#resolver").onclick=e=>accion(e.target,async()=>{await api("dependencia",{accion:document.querySelector("#dependencia").value,via:document.querySelector("#via").value});await esperar();await verificar();});
document.querySelector("#seleccionar").onclick=e=>accion(e.target,async()=>{await api("seleccionar",{directorio:document.querySelector("#directorio").value});await resumen();});
document.querySelector("#probar-publico").onclick=e=>accion(e.target,()=>ejecutar("publico/iniciar",{}));
for(const b of document.querySelectorAll("[data-sistema]"))b.onclick=()=>accion(b,()=>ejecutar("sistema",{accion:b.dataset.sistema}));
for(const [id,path] of [["instalar","instalar"],["mantener","mantener"],["configurar-publicacion","publico/configurar"],["confirmar-publico","publico/confirmar"],["enviar-correo","correo/enviar"],["confirmar-correo","correo/confirmar"]])conectarFormulario(id,path);
document.querySelector("#cerrar").onclick=e=>accion(e.target,async()=>{const v=await api("cerrar",{});estado.textContent=v.mensaje;});
