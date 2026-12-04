//#region ENCABEZADO · src/app/operacion/page.tsx
/*
 * ========================================================================
 * ARCHIVO: src/app/operacion/page.tsx
 * ========================================================================
 * FUNCIÓN
 * Muestra al personal autenticado sus sucursales activas y permisos, con accesos a pedidos,
 * archivos y pagos de cada sucursal.
 *
 * ------------------------------------------------------------------------
 * COMPONENTES, FUNCIONES Y MÉTODOS DECLARADOS
 * Incluye funciones nombradas, auxiliares anidadas y callbacks asignados a un nombre. Ámbito ::
 * firma identifica funciones internas; el retorno se muestra cuando está declarado explícitamente.
 * - [export, default, async] OperationPage()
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
import { getSession } from "@/lib/identity-server";
import { getOperationContext } from "@/lib/organization-server";
import { permissionLabels } from "@/lib/organization-types";

export const dynamic = "force-dynamic";
export default async function OperationPage() {
  const session = await getSession();
  if (session.state === "anonymous") redirect("/acceso");
  if (session.state === "unavailable") return <IdentityShell title="Operación" description="Verificación de tu sesión."><p className="form-message error-message" role="alert">No pudimos verificar la sesión. <a href="/operacion" data-action="retry">Volver a comprobar</a></p></IdentityShell>;
  if (session.state !== "authenticated") return null;
  if(session.profile.puntoRetiro)redirect("/punto-retiro");
  if (session.profile.debeCambiarContrasena) redirect("/cuenta/seguridad");
  if (session.profile.rol === "CLIENTE") redirect("/cliente");
  if (session.profile.rol === "ADMIN_ADMIN") redirect("/administracion/pedidos");
  const context = await getOperationContext();
  if(session.profile.repartidor&&context?.permisos.length===0)redirect("/reparto");
  const nombre = session.profile.nombre.trim();
  const saludo = nombre && !/^emplead[oa]$/i.test(nombre) ? `Hola, ${nombre}` : "Hola";
  return <AdminShell name={`${session.profile.nombre} ${session.profile.apellido}`} active="operacion" administration={false} userRole={session.profile.rol === "EMPLEADO" ? "Empleado" : "Propietario"} title={saludo} description="Consultá los pedidos, archivos y pagos de tus sucursales habilitadas.">
    <div className="owner-profile"><h2>{session.profile.nombre} {session.profile.apellido}</h2><p>{session.profile.correo}</p><span className="environment">{session.profile.rol === "EMPLEADO" ? "Empleado" : "Propietario"}</span></div>
    {context === null ? <p className="form-message error-message" role="alert">No pudimos consultar tu acceso operativo. <a href="/operacion" data-action="retry">Volver a intentar</a></p> : <>
      {context.permisos.includes("CREAR_PEDIDOS")&&<div className="page-actions"><a className="admin-button" href="/operacion/pedidos/nuevo" data-action="new">Crear pedido</a></div>}
      <section className="branch-list" aria-labelledby="operation-branches"><h2 id="operation-branches">Tus sucursales activas</h2>
        {context.sucursales.length === 0 ? <p className="empty-note">No hay sucursales activas habilitadas para tu cuenta.</p> : context.sucursales.map(branch => <article className="branch-card" key={branch.codigoPublico}><h3>{branch.nombre}</h3><p>{branch.calle} {branch.numero}, {branch.localidad}</p><a className="secondary-link" href={`/operacion/sucursales/${branch.codigoPublico}`} data-action="branch">Ver sucursal</a></article>)}
      </section>
      <h2>Permisos asignados</h2>{context.permisos.length ? <ul className="permission-list">{context.permisos.map(permission => <li key={permission}>{permissionLabels[permission]}</li>)}</ul> : <p className="empty-note">Sin permisos operativos adicionales.</p>}
      <p className="empty-note">Revisión, correcciones, producción manual y calidad están disponibles desde los pedidos de cada sucursal. También están disponibles la logística, entrega física, reprogramación y cierre, según tus permisos.</p>
    </>}
    <div className="page-actions"><a className="secondary-link" href="/cuenta/seguridad" data-action="team">Seguridad de la cuenta</a></div>
  </AdminShell>;
}
