//#region ENCABEZADO · src/app/administracion/sucursales/page.tsx
/*
 * ========================================================================
 * ARCHIVO: src/app/administracion/sucursales/page.tsx
 * ========================================================================
 * FUNCIÓN
 * Consulta sucursales y ubicaciones permitidas para presentar su listado y los formularios de alta
 * y edición, bajo sesión del propietario.
 *
 * ------------------------------------------------------------------------
 * COMPONENTES, FUNCIONES Y MÉTODOS DECLARADOS
 * Incluye funciones nombradas, auxiliares anidadas y callbacks asignados a un nombre. Ámbito ::
 * firma identifica funciones internas; el retorno se muestra cuando está declarado explícitamente.
 * - [export, default, async] BranchesPage()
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
import { roleHome } from "@/lib/roles";
import { IdentityShell } from "@/components/identity-shell";
import { BranchForm } from "@/components/organization-forms";
import { getSession } from "@/lib/identity-server";
import { getBranches, getBranchLocations } from "@/lib/organization-server";
import { timeZoneLabel } from "@/lib/organization-types";
import {getPointNetwork} from "@/lib/point-network-server";
import {sourcesForBranch} from "@/lib/point-network";
import { BranchHours } from "@/components/branch-hours";
import { BranchOnboarding } from "@/components/branch-onboarding";

export const dynamic = "force-dynamic";
export default async function BranchesPage() {
  const session = await getSession();
  if (session.state === "anonymous") redirect("/acceso");
  if (session.state === "unavailable") return <IdentityShell title="Sucursales" description="Verificación de tu sesión."><p className="form-message error-message" role="alert">No pudimos verificar la sesión. Intentá nuevamente cuando el sistema esté disponible.</p><a className="refresh" href="/administracion/sucursales" data-action="retry">Volver a comprobar</a></IdentityShell>;
  if (session.state !== "authenticated") return null;
  if (session.profile.debeCambiarContrasena) redirect("/cuenta/seguridad");
  if (session.profile.rol !== "ADMIN_ADMIN") redirect(roleHome(session.profile.rol));
  const [branches, locations,network] = await Promise.all([getBranches(), getBranchLocations(),getPointNetwork()]);
  return <AdminShell name={`${session.profile.nombre} ${session.profile.apellido}`} active="sucursales" title="Sucursales" description="Definí la ubicación y los días y horarios de atención. La zona horaria se determina automáticamente. Luego reutilizá estos horarios en el configurador y completá las entregas y sus cupos.">
    <BranchOnboarding branches={branches} owner={session.profile.codigoPublico}/>
    <a className="secondary-link" href="/administracion" data-action="back">Volver a administración</a>
    <section className="branch-list" aria-labelledby="branches-heading"><h2 id="branches-heading" tabIndex={-1}>Sucursales registradas</h2>
      {branches === null ? <p className="form-message error-message" role="alert">No pudimos consultar las sucursales. <a href="/administracion/sucursales" data-action="retry">Volver a intentar</a></p> : branches.length === 0 ? <p className="empty-note">Todavía no hay sucursales registradas.</p> : branches.map(branch => <article className="branch-card" key={branch.codigoPublico} id={"sucursal-"+branch.codigoPublico} aria-labelledby={"nombre-sucursal-"+branch.codigoPublico} tabIndex={-1}>
        <h3 id={"nombre-sucursal-"+branch.codigoPublico}>{branch.nombre}</h3>{branch.casaMatrizVigente&&<p className="admin-success">Casa matriz vigente</p>}{branch.propuestaMatriz&&<p className="admin-info">Propuesta de casa matriz · confirmar en Fase 5</p>}<p>Código: {branch.codigo} · Estado: {branch.estado}</p>{branch.encargado?<p><strong>Encargado:</strong> {branch.encargado}<br/><small>Acceso: {branch.accesoEncargado}</small></p>:<p className="admin-warning">Falta asignar un encargado de sucursal.</p>}
        <p>{branch.calle} {branch.numero}, {branch.localidad}, {branch.provincia} · CP {branch.codigoPostal}</p>
        <p>Hora local: {timeZoneLabel(branch.zonaHoraria)}</p><BranchHours days={branch.horarioAtencion} />
        {branch.correo && <p>Correo: {branch.correo}</p>}{branch.telefono && <p>Teléfono: {branch.telefono}</p>}
        <div className="admin-info"><strong>Puntos de entrega asignados</strong><p>{network?sourcesForBranch(network,branch.codigoPublico).map(p=>p.definicion.nombre).join(" · ")||"Todavía no tiene puntos asignados.":"No pudimos consultar la red de puntos."}</p><a href={`/administracion/puntos-entrega?sucursal=${branch.codigoPublico}`} data-action="edit">Asignar o editar puntos</a></div>
        <details className="edit-details"><summary data-action="edit">Editar datos y estado</summary><BranchForm key={`${branch.codigoPublico}-${branch.version}`} branch={branch} locations={locations} /></details>
      </article>)}
    </section>
    <BranchForm locations={locations} />
  </AdminShell>;
}
