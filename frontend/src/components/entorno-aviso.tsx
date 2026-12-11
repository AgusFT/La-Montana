"use client";
import {useEffect,useState} from "react";
/** El modo viene del servidor; no se infiere de la URL ni de una falla de Internet. */
export function EntornoAviso(){
  const [entorno,setEntorno]=useState<{modo:string;correoDePrueba:boolean}|null>(null);
  useEffect(()=>{const abort=new AbortController();fetch("/api/sistema/entorno",{cache:"no-store",signal:abort.signal}).then(r=>r.ok?r.json():null).then(v=>setEntorno(v)).catch(()=>{});return()=>abort.abort();},[]);
  if(entorno?.modo!=="DESARROLLO")return entorno?.correoDePrueba?<aside className="entorno-desarrollo" role="note"><strong>Correo de prueba local.</strong> Los mensajes se guardan en esta PC y no llegan a destinatarios reales.</aside>:null;
  return <aside className="entorno-desarrollo" role="note"><strong>Modo Desarrollo.</strong> Datos de prueba. El correo se consulta en Mailpit; las integraciones simuladas no realizan operaciones reales.</aside>;
}
