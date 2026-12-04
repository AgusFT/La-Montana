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

import { useId, useState, useTransition, type FormEvent } from "react";
import { useRouter } from "next/navigation";
import { useCreationFeedback } from "./creation-feedback";
import { secureMutation } from "@/lib/secure-mutation";
import { permissionLabels, type Branch, type Employee } from "@/lib/organization-types";

export { BranchForm } from "./branch-form";

export function EmployeeForm({ employee, branches, owner = false }: { employee?: Employee; branches: Branch[]; owner?: boolean }) {
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");
  const [saved, setSaved] = useState("");
  const [role, setRole] = useState(employee?.rol ?? "EMPLEADO");
  const [local, setLocal] = useState(employee?.correoLocal ?? false);
  const [estado, setEstado] = useState(employee?.estado ?? "ACTIVO");
  const [refreshing, startRefresh] = useTransition();
  const creation = useCreationFeedback("usuario");
  const admin = role === "ADMIN_ADMIN";
  const needsBranch = !admin && estado === "ACTIVO";
  const activeBranches = branches.filter(branch => branch.estado === "ACTIVA");
  const missingBranches = needsBranch && activeBranches.length === 0;
  const id = useId();
  const router = useRouter();

  function clearFeedback() {
    setMessage("");
    setSaved("");
    creation.clear();
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy || missingBranches) return;
    const form = event.currentTarget;
    const data = new FormData(form);
    const sucursales = data.getAll("sucursales").map(String);
    const encargadoSucursal = data.has("encargadoSucursal");
    clearFeedback();

    function explain(input: HTMLInputElement, reason: string) {
      if (!employee) { creation.fail(reason, input); return; }
      setMessage(reason);
      const group = input.closest("details");
      if (group) group.open = true;
      input.setCustomValidity(reason);
      input.reportValidity();
      input.setCustomValidity("");
    }
    const invalid = form.querySelector<HTMLInputElement>("input:invalid");
    if (invalid) {
      const label = invalid.labels?.[0]?.textContent?.trim() ?? invalid.name;
      let reason = `Completá el campo «${label}».`;
      if (invalid.validity.typeMismatch) reason = "Escribí una dirección de correo con el formato usuario@dominio.";
      if (invalid.validity.tooShort) reason = `«${label}» debe tener entre ${invalid.minLength} y ${invalid.maxLength} caracteres.`;
      if (invalid.validity.tooLong) reason = `«${label}» admite hasta ${invalid.maxLength} caracteres.`;
      explain(invalid, reason);
      return;
    }
    if (!employee && data.get("contrasena") !== data.get("confirmacion")) {
      explain(form.elements.namedItem("confirmacion") as HTMLInputElement, "Las contraseñas no coinciden. Volvé a escribir la confirmación.");
      return;
    }
    if (needsBranch && !activeBranches.some(branch => sucursales.includes(branch.codigoPublico))) {
      const firstActive = form.querySelector<HTMLInputElement>(`input[name="sucursales"][value="${activeBranches[0].codigoPublico}"]`)!;
      explain(firstActive, "Elegí al menos una sucursal activa para este empleado.");
      return;
    }
    if (encargadoSucursal && (estado !== "ACTIVO" || sucursales.length !== 1)) {
      explain(form.elements.namedItem("encargadoSucursal") as HTMLInputElement, "Para designar un encargado, dejá su cuenta activa y asignale exactamente una sucursal.");
      return;
    }

    const common = { nombre: String(data.get("nombre")).trim(), apellido: String(data.get("apellido")).trim(), correo: String(data.get("correo")).trim(), sucursales, permisos: data.getAll("permisos").map(String), repartidor: data.has("repartidor"), encargadoSucursal };
    const payload = employee ? { ...common, estado, version: employee.version } : { ...common, rol: role, correoLocal: !admin && local, contrasena: String(data.get("contrasena")) };
    setBusy(true);
    try {
      const response = await secureMutation(`/api/admin/empleados${employee ? `/${employee.codigoPublico}` : ""}`, JSON.stringify(payload), "application/json", employee ? "PUT" : "POST");
      if (!employee) {
        form.reset();
        setRole("EMPLEADO");
        setLocal(false);
        await creation.success(response, `${common.nombre} ${common.apellido}`);
      } else {
        setSaved("Cambios guardados.");
        router.refresh();
      }
    } catch (error) {
      const reason = error instanceof Error ? error.message : "No pudimos guardar el usuario.";
      if (employee) setMessage(reason);
      else creation.fail(reason, reason === "Ya existe una cuenta con ese correo." ? form.querySelector<HTMLInputElement>('[name="correo"]') : null);
    } finally { setBusy(false); }
  }

  return <><form className="identity-form user-form" noValidate onSubmit={submit} onChange={clearFeedback}>
    <h2 id={employee ? undefined : "nuevo-usuario"}>{employee ? "Editar usuario" : "Nuevo usuario"}</h2>
    {creation.error}
    <fieldset className="plain-fieldset" disabled={busy}>
      {!employee && owner && <label>Tipo de cuenta<select value={role} onChange={e => setRole(e.target.value as Employee["rol"])}><option value="EMPLEADO">Empleado</option><option value="ADMIN_ADMIN">Administrador</option></select></label>}
      <div className="form-columns"><label>Nombre<input name="nombre" required pattern=".*\S.*" title="Escribí el nombre." maxLength={100} defaultValue={employee?.nombre ?? ""} /></label><label>Apellido<input name="apellido" required pattern=".*\S.*" title="Escribí el apellido." maxLength={100} defaultValue={employee?.apellido ?? ""} /></label></div>
      {!employee && !admin && <label className="checkbox-label"><input type="checkbox" checked={local} onChange={e => setLocal(e.target.checked)}/>Correo de prueba local</label>}
      <label>Correo electrónico<input name="correo" type="email" required maxLength={254} defaultValue={employee?.correo ?? ""} aria-describedby={!admin && local ? id + "-correo" : undefined}/></label>
      {!admin && local && <p id={id + "-correo"} className="field-help">Podés usar una dirección como prueba@prueba. El empleado podrá ingresar de inmediato y pedirle al administrador un cambio de contraseña.</p>}
      {!employee && <><label>Contraseña inicial<input name="contrasena" type="password" autoComplete="new-password" required minLength={12} maxLength={128} aria-describedby={id + "-clave"} /></label><p id={id + "-clave"} className="field-help">Entre 12 y 128 caracteres. {(!local || admin) && "Deberá cambiarla en su primer ingreso."}</p><label>Repetir contraseña<input name="confirmacion" type="password" autoComplete="new-password" required minLength={12} maxLength={128} /></label></>}
      {employee && <label>Estado<select name="estado" value={estado} onChange={e => setEstado(e.target.value as Employee["estado"])}><option value="ACTIVO">Activo</option><option value="DESACTIVADO">Desactivado</option></select></label>}
      {!admin && <>
        <fieldset className="choice-fieldset"><legend>Sucursales asignadas</legend>
          {branches.length > 0 && <p className="empty-note">Un empleado activo necesita al menos una sucursal activa.</p>}
          {branches.map(branch => <label className="checkbox-label" key={branch.codigoPublico}><input type="checkbox" name="sucursales" value={branch.codigoPublico} defaultChecked={employee?.sucursales.includes(branch.codigoPublico) ?? false} disabled={branch.estado !== "ACTIVA" && !employee?.sucursales.includes(branch.codigoPublico)} /><span>{branch.nombre} ({branch.codigo}){branch.estado !== "ACTIVA" ? " · Desactivada" : ""}</span></label>)}
          {branches.length === 0 && <p className="empty-note">Todavía no hay sucursales registradas.</p>}
        </fieldset>
        <details className="user-permissions"><summary data-action="settings">Funciones y permisos opcionales</summary>
          <fieldset className="choice-fieldset"><legend>Funciones</legend>
            <label className="checkbox-label"><input type="checkbox" name="repartidor" defaultChecked={employee?.repartidor ?? false}/><span>Habilitar como rider para recibir recorridos y pedidos asignados</span></label>
            <label className="checkbox-label"><input type="checkbox" name="encargadoSucursal" defaultChecked={employee?.encargadoSucursal ?? false}/><span>Designar como encargado de la única sucursal asignada</span></label>
            <p className="empty-note">Cada sucursal admite un encargado. Si ya tenía otro, esta designación lo reemplaza.</p>
          </fieldset>
          <fieldset className="choice-fieldset"><legend>Permisos</legend><p className="empty-note">Elegí las acciones que puede realizar en sus sucursales.</p>
            {Object.entries(permissionLabels).map(([code, label]) => <label className="checkbox-label" key={code}><input type="checkbox" name="permisos" value={code} defaultChecked={employee?.permisos.includes(code as keyof typeof permissionLabels) ?? false} /><span>{label}</span></label>)}
          </fieldset>
        </details>
      </>}
    </fieldset>
    {missingBranches && <div className="user-branch-notice">
      <p id={id + "-sucursal"}>{branches.length ? "Todas las sucursales están desactivadas. Activá una o creá otra para asignársela al empleado." : "Para guardar un empleado activo, primero creá una sucursal y asignásela."}</p>
      <a href="/administracion/sucursales" target="_blank" rel="noopener noreferrer" data-action="branch">Administrar sucursales (otra pestaña)</a>
      <button type="button" className="secondary-link" disabled={refreshing} onClick={() => startRefresh(() => router.refresh())} data-action="retry">{refreshing ? "Actualizando…" : "Actualizar sucursales"}</button>
    </div>}
    {message && <p className="form-message error-message" role="alert">{message}</p>}
    {saved && <p className="form-message" role="status">{saved}</p>}
    <button className="refresh" disabled={busy || missingBranches} aria-busy={busy} aria-describedby={missingBranches ? id + "-sucursal" : undefined}>{busy ? "Guardando…" : employee ? "Guardar cambios" : admin ? "Crear administrador" : "Crear empleado"}</button>
  </form>{creation.modal}{employee && <AccountActions employee={employee}/>}</>;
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
    <button className="admin-button secondary" data-action={remove?"remove":"edit"} disabled={busy}>{remove?"Eliminar cuenta":"Reemplazar contraseña y cerrar sesiones"}</button>
    {message && <p role="status">{message}</p>}
  </form>;
}
