"use strict";
const token=location.hash.slice(1);history.replaceState(null,"",location.pathname);
const estado=document.querySelector("#estado");
async function api(path,datos){const r=await fetch(`/api/${path}`,{method:datos?"POST":"GET",headers:{Authorization:`Bearer ${token}`},body:datos?new URLSearchParams(datos):undefined,credentials:"omit"});const value=await r.json();if(!r.ok)throw new Error(value.error);return value;}
api("estado").then(v=>{estado.textContent=`${v.sistema} · Versión ${v.version}. ${v.mensaje}`;}).catch(e=>{estado.textContent=e.message;});
document.querySelector("#cerrar").onclick=async()=>{try{const v=await api("cerrar",{});estado.textContent=v.mensaje;}catch(e){estado.textContent=e.message;}};
