//#region ENCABEZADO · src/app/administracion/page.tsx
/*
 * ========================================================================
 * ARCHIVO: src/app/administracion/page.tsx
 * ========================================================================
 * FUNCIÓN
 * Construye el dashboard del propietario con mapa de primera instalación hasta activar la
 * configuración, consultas por sucursal, disponibilidad de puntos y accesos administrativos.
 *
 * ------------------------------------------------------------------------
 * COMPONENTES, FUNCIONES Y MÉTODOS DECLARADOS
 * Incluye funciones nombradas, auxiliares anidadas y callbacks asignados a un nombre. Ámbito ::
 * firma identifica funciones internas; el retorno se muestra cuando está declarado explícitamente.
 * - [export, default, async] AdministrationPage()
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

import { getPointAvailability } from "@/lib/point-availability-server";
import { redirect } from "next/navigation";
import { roleHome } from "@/lib/roles";
import { IdentityShell } from "@/components/identity-shell";
import {AdminShell} from "@/components/admin-shell";
import {GuidedNavLink} from "@/components/installation-guide";
import {PreparationMap} from "@/components/preparation-map";
import {AdminDashboard} from "@/components/admin-dashboard";
import { getSession } from "@/lib/identity-server";

export const dynamic = "force-dynamic";
export default async function AdministrationPage() {
  const session = await getSession();
  if (session.state === "anonymous") redirect("/acceso");
  if (session.state === "unavailable") return <IdentityShell title="Administración" description="Verificación de tu sesión."><p className="form-message error-message" role="alert">No pudimos verificar la sesión. Intentá nuevamente cuando el sistema esté disponible.</p><a className="refresh" href="/administracion" data-action="retry">Volver a comprobar</a></IdentityShell>;
  if (session.state !== "authenticated") return null;
  if (session.profile.debeCambiarContrasena) redirect("/cuenta/seguridad");
  if (session.profile.rol !== "ADMIN_ADMIN") redirect(roleHome(session.profile.rol));
  const owner = session.profile;
  const points=await getPointAvailability();
  return <AdminShell title="Dashboard administrativo" description={`Bienvenido, ${owner.nombre}. Consultá todos los pedidos de la imprenta y sus destinos de entrega.`} name={`${owner.nombre} ${owner.apellido}`} active="dashboard">
    <PreparationMap/>
    <div className="dashboard-layout"><div><AdminDashboard/></div>
    <aside className="dashboard-aside"><section className="dashboard-side-card"><h2>Disponibilidad de puntos</h2>{!points?<p role="alert">No pudimos consultar la disponibilidad.</p>:points.deshabilitados>0?<p className="dashboard-notice" role="status">{points.deshabilitados} {points.deshabilitados===1?"punto de entrega deshabilitado":"puntos de entrega deshabilitados"}.</p>:<p>Sin puntos deshabilitados en la configuración consultada.</p>}<a href="/administracion/puntos-entrega" data-action="view">Revisar disponibilidad</a></section>
    <section className="dashboard-side-card"><h2>Acciones rápidas</h2>
      <nav className="dashboard-shortcuts" aria-label="Acciones rápidas">
        <div><h3>Operación y catálogo</h3>
          <GuidedNavLink area="operacion" action="orders" href="/administracion/pedidos">Pedidos, producción y entregas</GuidedNavLink>
          <GuidedNavLink area="catalogo" action="catalog" href="/administracion/catalogo">Servicios y precios</GuidedNavLink>
        </div>
        <div><h3>Equipo y sucursales</h3>
          <GuidedNavLink area="empleados" action="team" href="/administracion/empleados">Administrar usuarios</GuidedNavLink>
          <GuidedNavLink area="sucursales" action="branch" href="/administracion/sucursales">Administrar sucursales</GuidedNavLink>
        </div>
        <div><h3>Configuración</h3>
          <GuidedNavLink unrestricted={session.profile.propietario} area="configuracion" action="settings" href="/administracion/configuracion">Configurar la imprenta</GuidedNavLink>
          <GuidedNavLink area="configuracion" action="history" href="/administracion/configuracion/historial">Historial de configuraciones</GuidedNavLink>
        </div>
      </nav>
    </section>
    <section className="dashboard-side-card"><h2>Funciones del piloto</h2><p>La producción se registra manualmente y los pagos se verifican por personal autorizado.</p><p><span className="configuration-badge">En construcción</span></p><p>CUPS, pagos en línea, reclamos, gestión de clientes y reportes de facturación.</p></section></aside></div>
  </AdminShell>;
}
