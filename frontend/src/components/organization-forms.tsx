//#region ENCABEZADO · src/components/organization-forms.tsx
/*
 * ========================================================================
 * ARCHIVO: src/components/organization-forms.tsx
 * ========================================================================
 * FUNCIÓN
 * Gestiona alta y edición de empleados, sus sucursales, permisos y estado, con validación,
 * protección CSRF y tratamiento de conflictos.
 *
 * ------------------------------------------------------------------------
 * COMPONENTES, FUNCIONES Y MÉTODOS DECLARADOS
 * Incluye funciones nombradas, auxiliares anidadas y callbacks asignados a un nombre. Ámbito ::
 * firma identifica funciones internas; el retorno se muestra cuando está declarado explícitamente.
 * - [export] EmployeeForm({ employee, branches, owner=false }: { employee?: Employee; branches: Branch[]; owner?:boolean })
 *   Componente de interfaz.
 * - [async] EmployeeForm :: submit(event: FormEvent<HTMLFormElement>)
 *
 * ------------------------------------------------------------------------
 * TIPOS DECLARADOS
 * - No declara tipos con nombre.
 *
 * ------------------------------------------------------------------------
 * VALORES DE MÓDULO Y REEXPORTACIONES
 * - reexportación: export { BranchForm } from "./branch-form";
 * ========================================================================
 */
//#endregion

"use client";

import { useId, useState, type FormEvent } from "react";
import { useRouter } from "next/navigation";
import { secureMutation } from "@/lib/secure-mutation";
import { permissionLabels, type Branch, type Employee } from "@/lib/organization-types";

export { BranchForm } from "./branch-form";

export function EmployeeForm({ employee, branches, owner=false }: { employee?: Employee; branches: Branch[]; owner?:boolean }) {
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");
  const [saved, setSaved] = useState(false);
  const [role,setRole]=useState(employee?.rol??"EMPLEADO");
  const [local,setLocal]=useState(employee?.correoLocal??false);
  const admin=role==="ADMIN_ADMIN";
  const helpId = useId();
  const router = useRouter();
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy) return;
    const form = event.currentTarget, data = new FormData(form);
    const sucursales = data.getAll("sucursales").map(String);
    const estado = employee ? String(data.get("estado")) : "ACTIVO";
    if (!admin && estado === "ACTIVO" && !branches.some(branch => branch.estado === "ACTIVA" && sucursales.includes(branch.codigoPublico))) {
      setMessage("Asigná al menos una sucursal activa al empleado activo."); return;
    }
    const encargadoSucursal=data.get("encargadoSucursal")==="on";
    if(encargadoSucursal&&(estado!=="ACTIVO"||sucursales.length!==1)){setMessage("Un encargado activo debe tener exactamente una sucursal asignada.");return;}
    if (!employee && data.get("contrasena") !== data.get("confirmacion")) { setMessage("Las contraseñas no coinciden."); return; }
    const common = { nombre: String(data.get("nombre")).trim(), apellido: String(data.get("apellido")).trim(), correo: String(data.get("correo")).trim(), sucursales, permisos: data.getAll("permisos").map(String), repartidor: data.get("repartidor")==="on",encargadoSucursal };
    const payload = employee ? { ...common, estado, version: employee.version } : { ...common, rol:role, correoLocal:!admin && local, contrasena: String(data.get("contrasena")) };
    setBusy(true); setMessage(""); setSaved(false);
    try {
      await secureMutation(`/api/admin/empleados${employee ? `/${employee.codigoPublico}` : ""}`, JSON.stringify(payload), "application/json", employee ? "PUT" : "POST");
      if (!employee) { form.reset(); setRole("EMPLEADO"); setLocal(false); }
      setSaved(true); router.refresh();
    } catch (error) { setMessage(error instanceof Error ? error.message : "No pudimos guardar el empleado."); }
    finally { setBusy(false); }
  }
  return <><form className="identity-form" onSubmit={submit}>
    <h2>{employee ? "Editar cuenta" : "Nueva cuenta de personal"}</h2>
    <fieldset className="plain-fieldset" disabled={busy}>
      {!employee && owner && <label>Tipo de cuenta<select value={role} onChange={e=>setRole(e.target.value as Employee["rol"])}><option value="EMPLEADO">Empleado</option><option value="ADMIN_ADMIN">Administrador</option></select></label>}
      {!employee && !admin && <label className="checkbox-label"><input type="checkbox" checked={local} onChange={e=>setLocal(e.target.checked)}/>Correo de prueba local</label>}
      {!admin && local && <p>El empleado podrá ingresar sin recibir correo. Solo un administrador podrá reemplazar su contraseña.</p>}
      <div className="form-columns"><label>Nombre<input name="nombre" required maxLength={100} defaultValue={employee?.nombre ?? ""} /></label><label>Apellido<input name="apellido" required maxLength={100} defaultValue={employee?.apellido ?? ""} /></label></div>
      <label>Correo electrónico<input name="correo" type="email" required maxLength={254} defaultValue={employee?.correo ?? ""} /></label>
      {!employee && <><label>Contraseña inicial<input name="contrasena" type="password" autoComplete="new-password" required minLength={12} maxLength={128} aria-describedby={helpId} /></label><p id={helpId} className="field-help">Entre 12 y 128 caracteres. {(!local||admin) && "Deberá cambiarla en su primer ingreso."}</p><label>Repetir contraseña<input name="confirmacion" type="password" autoComplete="new-password" required minLength={12} maxLength={128} /></label></>}
      {employee && <label>Estado<select name="estado" defaultValue={employee.estado}><option value="ACTIVO">Activo</option><option value="DESACTIVADO">Desactivado</option></select></label>}
      {!admin && <><fieldset className="choice-fieldset"><legend>Reparto y recorridos</legend><label className="checkbox-label"><input type="checkbox" name="repartidor" defaultChecked={employee?.repartidor??false}/><span>Habilitar como rider para recibir recorridos y pedidos asignados</span></label><p className="empty-note">Asignale pedidos desde Entregas pendientes al iniciar el reparto. Sólo aparecen riders activos.</p></fieldset>
      <fieldset className="choice-fieldset"><legend>Responsabilidad de sucursal</legend><label className="checkbox-label"><input type="checkbox" name="encargadoSucursal" defaultChecked={employee?.encargadoSucursal??false}/><span>Designar como encargado de la única sucursal asignada</span></label><p className="empty-note">Cada sucursal admite un encargado. Si ya tenía otro, esta designación lo reemplaza.</p></fieldset>
      <fieldset className="choice-fieldset"><legend>Sucursales asignadas</legend><p className="empty-note">Un empleado activo necesita al menos una sucursal activa.</p>
        {branches.length === 0 ? <p className="empty-note">Primero creá una sucursal.</p> : branches.map(branch => <label className="checkbox-label" key={branch.codigoPublico}><input type="checkbox" name="sucursales" value={branch.codigoPublico} defaultChecked={employee?.sucursales.includes(branch.codigoPublico) ?? false} disabled={branch.estado !== "ACTIVA" && !employee?.sucursales.includes(branch.codigoPublico)} /><span>{branch.nombre} ({branch.codigo}){branch.estado !== "ACTIVA" ? " · Desactivada" : ""}</span></label>)}
      </fieldset>
      <fieldset className="choice-fieldset"><legend>Permisos</legend><p className="empty-note">Estos permisos habilitan acciones sobre los pedidos, pagos y entregas de las sucursales asignadas.</p>
        {Object.entries(permissionLabels).map(([code, label]) => <label className="checkbox-label" key={code}><input type="checkbox" name="permisos" value={code} defaultChecked={employee?.permisos.some(permission => permission === code) ?? false} /><span>{label}</span></label>)}
      </fieldset></>}
    </fieldset>
    {message && <p className="form-message error-message" role="alert">{message}</p>}
    {saved && <p className="form-message" role="status">Cuenta guardada.</p>}
    <button className="refresh" disabled={busy || (!admin && !employee && !branches.some(branch => branch.estado === "ACTIVA"))}>{busy ? "Guardando…" : employee ? "Guardar cambios" : admin ? "Crear administrador" : "Crear empleado"}</button>
  </form>{employee && <AccountActions employee={employee}/>}</>;
}

function AccountActions({employee}:{employee:Employee}) {
  const router=useRouter();
  const [busy,setBusy]=useState(false),[message,setMessage]=useState(""),[visible,setVisible]=useState(false);
  const remove=employee.estado==="DESACTIVADO";
  if (!remove && !employee.correoLocal) return null;
  async function submit(event:FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form=event.currentTarget;
    if (busy || (remove && !window.confirm("¿Eliminar esta cuenta definitivamente? Se conservará su historial."))) return;
    setBusy(true);setMessage("");
    try {
      const payload=remove ? {version:employee.version} : {version:employee.version,contrasena:new FormData(form).get("clave")};
      await secureMutation("/api/admin/empleados/"+employee.codigoPublico+(remove?"/eliminar":"/clave-local"),JSON.stringify(payload),"application/json");
      form.reset();setVisible(false);setMessage(remove?"Cuenta eliminada.":"Contraseña reemplazada. Entregale la nueva clave al empleado.");router.refresh();
    } catch (error) { setMessage(error instanceof Error?error.message:"No pudimos completar la operación."); }
    finally {setBusy(false);}
  }
  return <form className="identity-form" onSubmit={submit}>
    {!remove && <><label>Nueva contraseña local<input name="clave" type={visible?"text":"password"} autoComplete="new-password" minLength={12} maxLength={128} required/></label>
      <label className="checkbox-label"><input type="checkbox" checked={visible} onChange={e=>setVisible(e.target.checked)}/>Ver la nueva clave para entregarla antes de guardar</label></>}
    <button className="admin-button secondary" disabled={busy}>{remove?"Eliminar cuenta":"Reemplazar contraseña y cerrar sesiones"}</button>
    {message && <p role="status">{message}</p>}
  </form>;
}
