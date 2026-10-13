"use strict";
const token=location.hash.slice(1);history.replaceState(null,"",location.pathname);
const estado=document.querySelector("#estado");
async function api(path,datos){const r=await fetch(`/api/${path}`,{method:datos?"POST":"GET",headers:{Authorization:`Bearer ${token}`},body:datos?new URLSearchParams(datos):undefined,credentials:"omit"});const value=await r.json();if(!r.ok)throw new Error(value.error);return value;}
api("estado").then(v=>{estado.textContent=`${v.sistema} · Versión ${v.version}. ${v.mensaje}`;}).catch(e=>{estado.textContent=e.message;});
document.querySelector("#cerrar").onclick=async()=>{try{const v=await api("cerrar",{});estado.textContent=v.mensaje;}catch(e){estado.textContent=e.message;}};

async function verificar(){const v=await api("dependencias");const root=document.querySelector("#dependencias");root.replaceChildren();for(const d of v.dependencias){const p=document.createElement("p");p.textContent=`${d.id}: ${d.estado} — ${d.detalle}`;root.append(p);}}
async function esperar(){for(;;){const v=await api("trabajo");estado.textContent=v.mensaje||v.estado;if(v.estado!=="EJECUTANDO")return v;await new Promise(r=>setTimeout(r,1500));}}
async function accion(button,fn){button.disabled=true;try{await fn();}catch(e){estado.textContent=e.message;}finally{button.disabled=false;}}
document.querySelector("#verificar").onclick=e=>accion(e.target,verificar);
document.querySelector("#resolver").onclick=e=>accion(e.target,async()=>{await api("dependencia",{accion:document.querySelector("#dependencia").value,via:document.querySelector("#via").value});await esperar();await verificar();});

async function resumen(){const v=await api("instalacion");document.querySelector("#resumen").textContent=JSON.stringify(v,null,2);const node=document.querySelector("#enlace-publico");node.replaceChildren();if(v.pruebaPublica){const a=document.createElement("a");a.href=v.pruebaPublica;a.textContent=v.pruebaPublica;a.rel="noreferrer";a.target="_blank";node.append(a);}}
document.querySelector("#seleccionar").onclick=e=>accion(e.target,async()=>{await api("seleccionar",{directorio:document.querySelector("#directorio").value});await resumen();});
document.querySelector("#instalar").onsubmit=e=>{e.preventDefault();const data=Object.fromEntries(new FormData(e.target));accion(e.submitter,async()=>{await api("instalar",data);await esperar();await resumen();});};
document.querySelector("#probar-publico").onclick=e=>accion(e.target,async()=>{await api("publico/iniciar",{});await esperar();await resumen();});
for(const [id,path] of [["confirmar-publico","publico/confirmar"],["enviar-correo","correo/enviar"],["confirmar-correo","correo/confirmar"]])document.querySelector(`#${id}`).onsubmit=e=>{e.preventDefault();const data=Object.fromEntries(new FormData(e.target));accion(e.submitter,async()=>{await api(path,data);await esperar();await resumen();});};

document.querySelector("#mantener").onsubmit=e=>{e.preventDefault();const data=Object.fromEntries(new FormData(e.target));accion(e.submitter,async()=>{await api("mantener",data);await esperar();await resumen();});};
