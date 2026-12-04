//#region ENCABEZADO · src/app/administracion/empleados/page.tsx
/*
 * ========================================================================
 * ARCHIVO: src/app/administracion/empleados/page.tsx
 * ========================================================================
 * FUNCIÓN
 * Consulta empleados y sucursales después de verificar la sesión del propietario. Presenta
 * registros, permisos y formularios de alta y edición.
 *
 * ------------------------------------------------------------------------
 * COMPONENTES, FUNCIONES Y MÉTODOS DECLARADOS
 * Incluye funciones nombradas, auxiliares anidadas y callbacks asignados a un nombre. Ámbito ::
 * firma identifica funciones internas; el retorno se muestra cuando está declarado explícitamente.
 * - [export, default, async] EmployeesPage()
 *   Componente de página exportado por la ruta de Next.js.
 *
 * ------------------------------------------------------------------------
 * TIPOS DECLARADOS
 * - No declara tipos con nombre.
 *
 * ------------------------------------------------------------------------
 * VALORES DE MÓDULO Y REEXPORTACIONES
 * - dynamic [const, exportado].
 * ========================================================================
 */
//#endregion

import {AdminShell} from "@/components/admin-shell";
import { redirect } from "next/navigation";
import { IdentityShell } from "@/components/identity-shell";
import { EmployeeForm } from "@/components/organization-forms";
import { getSession } from "@/lib/identity-server";
import { roleHome } from "@/lib/roles";
import { getBranches, getEmployees } from "@/lib/organization-server";
import { permissionLabels } from "@/lib/organization-types";

export const dynamic = "force-dynamic";
export default async function EmployeesPage() {
  const session = await getSession();
  if (session.state === "anonymous") redirect("/acceso");
  if (session.state === "unavailable") return <IdentityShell title="Usuarios" description="Verificación de tu sesión."><p className="form-message error-message" role="alert">No pudimos verificar la sesión. <a href="/administracion/empleados">Volver a comprobar</a></p></IdentityShell>;
  if (session.state !== "authenticated") return null;
  if (session.profile.debeCambiarContrasena) redirect("/cuenta/seguridad");
  if (session.profile.rol !== "ADMIN_ADMIN") redirect(roleHome(session.profile.rol));
  const owner=session.profile.propietario===true;
  const [staff, admins, branches] = await Promise.all([getEmployees(),owner ? getEmployees("administradores") : [],getBranches()]);
  const employees=staff && admins ? [...admins,...staff] : null;
  return <AdminShell name={`${session.profile.nombre} ${session.profile.apellido}`} active="empleados" title="Usuarios" description="Administrá las cuentas, sus permisos y las sucursales asignadas.">
    <nav className="page-actions" aria-label="Administración">{branches !== null && <a className="secondary-link" href="#nuevo-usuario">Ir al alta de usuario</a>}<a className="secondary-link" href="/administracion">Volver al dashboard</a><a className="secondary-link" href="/administracion/sucursales">Administrar sucursales</a></nav>
    <section className="branch-list" aria-labelledby="employees-heading"><h2 id="employees-heading" tabIndex={-1}>Usuarios registrados</h2>
      {employees === null || branches === null ? <p className="form-message error-message" role="alert">No pudimos consultar los usuarios o las sucursales. <a href="/administracion/empleados">Volver a intentar</a></p>
        : employees.length === 0 ? <p className="empty-note">Todavía no hay cuentas adicionales registradas.</p>
          : employees.map(employee => <article className="branch-card" key={employee.codigoPublico} id={"cuenta-"+employee.codigoPublico} aria-labelledby={"nombre-cuenta-"+employee.codigoPublico} tabIndex={-1}>
            <h3 id={"nombre-cuenta-"+employee.codigoPublico}>{employee.nombre} {employee.apellido}</h3><p>{employee.rol==="ADMIN_ADMIN"?"Administrador":"Empleado"} · {employee.correo}{employee.correoLocal?" (correo de prueba local)":""} · {employee.estado === "ACTIVO" ? "Activo" : "Desactivado"}</p>
            {employee.encargadoSucursal&&<p><span className="environment">Encargado de sucursal</span></p>}
            {employee.repartidor&&<p><span className="environment">Rider de reparto</span></p>}
            {employee.rol === "EMPLEADO" && <><p>Sucursales: {employee.sucursales.map(id => branches.find(branch => branch.codigoPublico === id)?.nombre ?? "Sucursal no disponible").join(", ") || "Sin asignaciones"}</p>
            <p>Permisos: {employee.permisos.map(permission => permissionLabels[permission]).join(", ") || "Sin permisos adicionales"}</p></>}
            <details className="edit-details"><summary>Editar usuario</summary><EmployeeForm key={`${employee.codigoPublico}-${employee.version}`} employee={employee} branches={branches} /></details>
          </article>)}
    </section>
    {branches !== null && <EmployeeForm owner={owner} branches={branches} />}
  </AdminShell>;
}
