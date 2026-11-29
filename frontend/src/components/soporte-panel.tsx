"use client";

import {useEffect, useRef, useState, type FormEvent} from "react";
import {secureMutation} from "@/lib/secure-mutation";

type Estado = {
  cuenta: {correo: string; habilitado: boolean}[];
  autorizaciones: {id_autorizacion_soporte: number; motivo: string; estado: string; fecha_inicio: string; fecha_fin: string; autorizante: string; ticket_yg?: string}[];
};
type Ticket = {id: string; subject: string; recordKind: string; status: string};
type Accion = "configurar" | "rotar" | "autorizar" | "revocar";
const base = "/api/admin/soporte";
const errorTexto = (e: unknown) => e instanceof Error ? e.message : "No se pudo completar la operación.";
const fecha = (valor: string) => new Date(valor).toLocaleString("es-AR");

async function leer<T>(url: string): Promise<T> {
  const respuesta = await fetch(url, {cache: "no-store"});
  const datos = await respuesta.json();
  if (!respuesta.ok) throw new Error(datos.mensaje || "No pudimos consultar los datos. Volvé a intentar.");
  return datos;
}
function ConfirmarIdentidad() {
  return <label>Tu contraseña de propietario<input required type="password" name="actual" maxLength={128} autoComplete="current-password"/></label>;
}
function ClaveTecnica() {
  return <label>Contraseña para la cuenta técnica<input required type="password" name="nueva" minLength={12} maxLength={128} autoComplete="new-password"/><small>Entre 12 y 128 caracteres.</small></label>;
}

export function SoportePanel() {
  const [estado, setEstado] = useState<Estado>();
  const [mensaje, setMensaje] = useState(""), [error, setError] = useState("");
  const [ocupado, setOcupado] = useState(false);
  const [asociar, setAsociar] = useState(false), [tickets, setTickets] = useState<Ticket[]>([]);
  const [cursor, setCursor] = useState(""), [buscando, setBuscando] = useState(false), [errorLista, setErrorLista] = useState("");
  const enCurso = useRef(false), buscandoPagina = useRef(false);
  const cargar = () => leer<Estado>(base).then(setEstado);
  useEffect(() => {let vigente=true; leer<Estado>(base).then(d=>{if(vigente)setEstado(d);}).catch(e=>{if(vigente)setError(errorTexto(e));}); return ()=>{vigente=false;};}, []);
  async function cargarTickets(siguiente = "") {
    if (buscandoPagina.current) return;
    buscandoPagina.current=true; setBuscando(true); setErrorLista("");
    try {
      const pagina=await leer<{items: Ticket[]; nextCursor?: string}>("/api/admin/asistencia/tickets?limit=100"+(siguiente?"&cursor="+encodeURIComponent(siguiente):""));
      const abiertos=pagina.items.filter(item=>item.recordKind==="ticket" && item.status!=="resolved");
      setTickets(anteriores=>siguiente?[...anteriores,...abiertos.filter(t=>!anteriores.some(a=>a.id===t.id))]:abiertos);
      setCursor(pagina.nextCursor || "");
    } catch(e){setErrorLista(errorTexto(e));}
    finally{buscandoPagina.current=false;setBuscando(false);}
  }
  async function enviar(e: FormEvent<HTMLFormElement>, accion: Accion) {
    e.preventDefault();
    if(enCurso.current)return;
    const form=e.currentTarget, datos=new FormData(form);
    const clave=datos.get("actual");
    const cuerpo=accion==="configurar"
      ? {nombre:datos.get("nombre"),apellido:datos.get("apellido"),correo:datos.get("correo"),contrasena:datos.get("nueva"),contrasenaActual:clave}
      : accion==="rotar"
        ? {contrasenaActual:clave,contrasena:datos.get("nueva")}
        : accion==="autorizar"
          ? {contrasena:clave,motivo:datos.get("motivo"),horas:Number(datos.get("horas")),...(asociar?{ticketId:datos.get("ticket")}: {})}
          : {contrasena:clave};
    enCurso.current=true;setOcupado(true);setMensaje("");setError("");
    form.querySelectorAll<HTMLInputElement>('input[type="password"]').forEach(input=>{input.value="";});
    try {
      const respuesta=await secureMutation(base+(accion==="configurar"?"":"/"+accion),JSON.stringify(cuerpo),"application/json");
      const {mensaje:confirmacion}=await respuesta.json();
      form.reset();setAsociar(false);setMensaje(confirmacion);
      await cargar();
    } catch(e){setError(errorTexto(e));}
    finally{enCurso.current=false;setOcupado(false);}
  }
  const cuenta=estado?.cuenta[0];
  const actual=estado?.autorizaciones.find(a=>a.estado==="VIGENTE");
  return <>
    <header className="help-heading"><div><h2>Acceso técnico</h2><p>Vos decidís cuándo puede ingresar el equipo de YG. Cada autorización tiene un motivo y un vencimiento.</p></div></header>
    {error&&<p role="alert" className="help-error">{error} {!estado&&<button type="button" onClick={()=>cargar().then(()=>setError("")).catch(e=>setError(errorTexto(e)))}>Volver a intentar</button>}</p>}
    {mensaje&&<p role="status" className="help-notice">{mensaje}</p>}
    {!estado&&!error&&<p role="status">Consultando el acceso de tu instalación…</p>}
    {estado&&<>
      <div className="help-box"><strong>{cuenta?.habilitado?"Acceso autorizado":"Acceso bloqueado"}</strong>
        <p>{!cuenta?"La instalación reservó la cuenta técnica. Definí sus credenciales para poder autorizar una intervención cuando la necesites.":cuenta.habilitado&&actual?"La cuenta "+cuenta.correo+" tiene acceso hasta el "+fecha(actual.fecha_fin)+".":"La cuenta "+cuenta.correo+" está preparada. Podés autorizar una intervención por entre 1 y 24 horas."}</p>
      </div>
      {!cuenta?<section className="help-box"><h3>Definir las credenciales técnicas</h3>
        <form onSubmit={e=>enviar(e,"configurar")}><fieldset disabled={ocupado}>
          <label>Nombre de la cuenta técnica<input name="nombre" defaultValue="Soporte" maxLength={100} required/></label>
          <label>Apellido o equipo<input name="apellido" defaultValue="YG Soluciones" maxLength={100} required/></label>
          <label>Correo para el ingreso técnico<input type="email" name="correo" maxLength={254} autoComplete="off" required/></label>
          <ClaveTecnica/><ConfirmarIdentidad/><button>Guardar credenciales</button>
        </fieldset></form></section>:<>
        {cuenta.habilitado?<section className="help-box"><h3>Revocar el acceso</h3><p>Se cerrarán las sesiones técnicas de esta intervención.</p>
          <form onSubmit={e=>enviar(e,"revocar")}><fieldset disabled={ocupado}><ConfirmarIdentidad/><button>Revocar acceso</button></fieldset></form></section>
        :<section className="help-box"><h3>Autorizar una intervención</h3>
          <form onSubmit={e=>enviar(e,"autorizar")}><fieldset disabled={ocupado}>
            <label>Motivo del acceso<textarea required name="motivo" maxLength={2000} rows={2}/></label>
            <label>Duración en horas<input required type="number" name="horas" min={1} max={24} step={1} defaultValue={1}/></label>
            <label>Asociación con un ticket<select value={asociar?"si":"no"} onChange={e=>{const elegido=e.target.value==="si";setAsociar(elegido);if(elegido)void cargarTickets();}}>
              <option value="no">Autorizar sólo en esta instalación</option><option value="si">Asociar con un ticket abierto de mi imprenta</option></select></label>
            {asociar&&<><label>Ticket abierto<select name="ticket" aria-label="Ticket abierto" required defaultValue=""><option value="">Elegí un ticket</option>{tickets.map(t=><option key={t.id} value={t.id}>{t.subject} · {t.id}</option>)}</select></label>
              {buscando&&<small role="status">Buscando tickets en YG…</small>}
              {!buscando&&!tickets.length&&!errorLista&&<small>Todavía no aparecen tickets abiertos en esta página.</small>}
              {errorLista&&<small role="alert">{errorLista} <button type="button" onClick={()=>cargarTickets(cursor)}>Reintentar</button></small>}
              {cursor&&!buscando&&<button type="button" onClick={()=>cargarTickets(cursor)}>Cargar más tickets</button>}
            </>}
            <ConfirmarIdentidad/><button disabled={asociar&&!tickets.length}>Autorizar acceso técnico</button>
          </fieldset></form></section>}
        <details className="help-box"><summary>Cambiar la contraseña técnica</summary>
          <p>Al guardar la nueva contraseña se revocan la autorización vigente y las sesiones de la cuenta técnica.</p>
          <form onSubmit={e=>enviar(e,"rotar")}><fieldset disabled={ocupado}><ClaveTecnica/><ConfirmarIdentidad/><button>Cambiar contraseña</button></fieldset></form>
        </details>
      </>}
      <section className="help-box"><h3>Historial de autorizaciones</h3>
        {estado.autorizaciones.length?<ul>{estado.autorizaciones.map(a=><li key={a.id_autorizacion_soporte}><strong>{a.estado}</strong> · {a.motivo}<br/>{a.autorizante} · Del {fecha(a.fecha_inicio)} al {fecha(a.fecha_fin)}{a.ticket_yg&&<> · Ticket {a.ticket_yg}</>}</li>)}</ul>:<p>Todavía no hay intervenciones autorizadas.</p>}
      </section>
    </>}
  </>;
}
