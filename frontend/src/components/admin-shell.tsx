import {ContextHelp} from "./context-help";
import {getPractice} from "@/lib/tutorial-server";
//#region ENCABEZADO · src/components/admin-shell.tsx
/*
 * ========================================================================
 * ARCHIVO: src/components/admin-shell.tsx
 * ========================================================================
 * FUNCIÓN
 * Proporciona el marco administrativo compartido: menú lateral, navegación adaptable, identidad
 * del usuario, selector claro/oscuro y cierre de sesión. Carga el progreso persistido para
 * bloquear pantallas prematuras durante la primera instalación.
 *
 * ------------------------------------------------------------------------
 * COMPONENTES, FUNCIONES Y MÉTODOS DECLARADOS
 * Incluye funciones nombradas, auxiliares anidadas y callbacks asignados a un nombre. Ámbito ::
 * firma identifica funciones internas; el retorno se muestra cuando está declarado explícitamente.
 * - AdminIcon({ kind }: { kind: "home" | "catalog" | "people" | "branch" | "lock" })
 *   Componente de interfaz.
 * - [export, async] AdminShell({ title, description, name, children, active="catalogo",
 *   userRole="Administración", administration=true }: { title:string; description:string;
 *   name:string; userRole?:string; administration?:boolean; children:React.ReactNode;
 *   active?:"asistencia"|"impresoras"|"caja"|"web"|"dashboard"|"catalogo"|"configuracion"|"puntos"|"operacion"|"retiros"|"reparto"|"sucursales"|"empleados"
 *   })
 *   Componente de interfaz.
 *
 * ------------------------------------------------------------------------
 * TIPOS DECLARADOS
 * - No declara tipos con nombre.
 * ========================================================================
 */
//#endregion

import {TutorialLink} from "./tutorial-link";
import {NavigationBoundary} from "./navigation-boundary";
import {MountainMark} from "./mountain-brand";
import { LogoutButton } from "@/components/identity-forms";
import "@/app/admin.css";
import {ThemeSwitch} from "./theme-switch";
import {getPreparation} from "@/lib/installation-server";
import {InstallationProvider,InstallationGate,GuidedNavLink} from "./installation-guide";
import "@/app/installation.css";
import {getOperationContext} from "@/lib/organization-server";
import {getSession} from "@/lib/identity-server";

function AdminIcon({ kind }: { kind: "home" | "catalog" | "people" | "branch" | "cash" | "lock" }) {
  return <svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" strokeWidth="1.6" aria-hidden="true">{kind==="home"?<path d="m3 11 9-8 9 8M5 9v12h5v-7h4v7h5V9"/>:kind==="catalog"?<><path d="m3 7 9-5 9 5v11l-9 4-9-4V7Zm0 0 9 5 9-5M12 12v10"/></>:kind==="people"?<><circle cx="9" cy="7" r="3"/><path d="M2 21v-4a7 7 0 0 1 14 0v4M17 4a3 3 0 0 1 0 6m2 4c3 1 3 4 3 7"/></>:kind==="branch"?<><path d="M4 22V3h12v19M16 9h5v13M1 22h23M8 7h4m-4 4h4m-4 4h4m-4 4h4"/></>:kind==="cash"?<><rect x="2.5" y="5" width="19" height="14" rx="2"/><circle cx="12" cy="12" r="3"/><path d="M6 9H5v1M18 15h1v-1"/></>:<><rect x="5" y="10" width="14" height="12" rx="2"/><path d="M8 10V6a4 4 0 0 1 8 0v4M12 15v3"/></>}</svg>;
}
export async function AdminShell({ title, description, name, children, active="catalogo", userRole="Administración", administration=true }: { title:string; description:string; name:string; userRole?:string; administration?:boolean; children:React.ReactNode; active?:"asistencia"|"web"|"dashboard"|"catalogo"|"configuracion"|"puntos"|"impresoras"|"operacion"|"retiros"|"reparto"|"caja"|"sucursales"|"empleados" }) {
  const [session, preparation, context] = await Promise.all([
    getSession(), administration ? getPreparation() : null, administration ? null : getOperationContext()
  ]);
  const practice=await getPractice(administration?undefined:"empleado");
  const helpArea=practice.status==="ok"&&practice.progress.recorrido==="soporte"?"soporte":active==="retiros"?"entregas":active;
  const content=practice.status==="ok"?<ContextHelp area={helpArea} role={practice.progress.recorrido} permissions={practice.progress.permisos}>{children}</ContextHelp>:children;
  const owner=administration && session?.state==="authenticated" && session.profile.propietario===true;
  const riderAccess=administration||session?.state==="authenticated"&&session.profile.repartidor;
  const printerAccess=administration||context?.permisos.some(p=>p==="GESTIONAR_PRODUCCION"||p==="GESTIONAR_IMPRESORAS"),pointAccess=administration||context?.permisos.includes("GESTIONAR_PUNTOS_ENTREGA");
  return <InstallationProvider initial={preparation} enabled={administration}><NavigationBoundary><div className={`admin-layout${active==="configuracion"?" configuration-mode":""}${!administration?" operation-mode":""}`}>
    <aside className="admin-sidebar account-sidebar-art"><a href={administration?"/administracion":"/operacion"} className="admin-brand"><MountainMark sun/><span>La Montaña<small>IMPRESIONES</small></span></a><p className="admin-nav-label">{administration?"ADMINISTRACIÓN":"OPERACIÓN"}</p>
      <nav aria-label={administration?"Navegación administrativa":"Navegación operativa"}>
       <TutorialLink recorrido={administration?undefined:"empleado"}/>
       {administration&&<GuidedNavLink area="dashboard" href="/administracion" current={active==="dashboard"}><AdminIcon kind="home"/>Dashboard</GuidedNavLink>}
       <GuidedNavLink area="operacion" href={administration?"/administracion/pedidos":"/operacion"} current={active==="operacion"}><AdminIcon kind="branch"/>Pedidos y tareas</GuidedNavLink>
       {(administration||context?.permisos.includes("GESTIONAR_ENTREGAS"))&&<GuidedNavLink area="retiros" href="/operacion/retiros" current={active==="retiros"}><AdminIcon kind="catalog"/>Retiros en sucursal</GuidedNavLink>}
       {riderAccess&&<GuidedNavLink area="reparto" href="/reparto" current={active==="reparto"}><AdminIcon kind="branch"/>Mis repartos</GuidedNavLink>}
       {administration&&<GuidedNavLink area="caja" href="/administracion/caja" current={active==="caja"}><AdminIcon kind="cash"/>Caja</GuidedNavLink>}
       {!administration&&(context?.cajaSucursal||context?.permisos.some(p=>p==="CONFIRMAR_RENDICION_PUNTO"||p==="INFORMAR_RENDICION_PUNTO"))&&<GuidedNavLink area="caja" href="/operacion/caja" current={active==="caja"}><AdminIcon kind="cash"/>Caja</GuidedNavLink>}
       {printerAccess&&<GuidedNavLink area="impresoras" href={administration?"/administracion/impresoras":"/operacion/impresoras"} current={active==="impresoras"}><AdminIcon kind="catalog"/>Impresoras y papel</GuidedNavLink>}
       {pointAccess&&<GuidedNavLink area="puntos" href={administration?"/administracion/puntos-entrega":"/operacion/puntos-entrega"} current={active==="puntos"}><AdminIcon kind="branch"/>Puntos de entrega</GuidedNavLink>}
       {administration&&<><GuidedNavLink area="catalogo" href="/administracion/catalogo" current={active==="catalogo"}><AdminIcon kind="catalog"/>Servicios y precios</GuidedNavLink><GuidedNavLink unrestricted={owner} area="configuracion" href="/administracion/configuracion" current={active==="configuracion"}><AdminIcon kind="lock"/>Configuración</GuidedNavLink><GuidedNavLink area="web" href="/administracion/pagina-web" current={active==="web"}><AdminIcon kind="home"/>Configurador de página web</GuidedNavLink><GuidedNavLink area="sucursales" href="/administracion/sucursales" current={active==="sucursales"}><AdminIcon kind="branch"/>Sucursales</GuidedNavLink><GuidedNavLink area="empleados" href="/administracion/empleados" current={active==="empleados"}><AdminIcon kind="people"/>Usuarios</GuidedNavLink></>}
       {!administration&&<a href="/operacion/pagina-web" aria-current={active==="web"?"page":undefined}><AdminIcon kind="home"/>Editar página web</a>}{owner&&<a href="/administracion/soporte" aria-current={active==="asistencia"?"page":undefined}><AdminIcon kind="lock"/>Asistencia de YG Soluciones</a>}
       <a href="/cuenta/seguridad"><AdminIcon kind="lock"/>Seguridad de la cuenta</a></nav>
      <div className="admin-sidebar-pending"><span>CUPS, pagos en línea y reclamos</span><small>En construcción</small></div><ThemeSwitch/><p className="admin-sidebar-version">La Montaña</p>
    </aside>
    <div className="admin-main"><header className="admin-topbar"><span>{administration?"Administración de la imprenta":"Operación de sucursal"}</span><div className="admin-user"><span className="admin-avatar" aria-hidden="true">{name.slice(0,1).toUpperCase()}</span><div><strong>{name}</strong><small>{userRole}</small></div><LogoutButton/></div></header>
      <main className="admin-content"><p className="admin-breadcrumb"><a href={administration?"/administracion":"/operacion"}>{administration?"Administración":"Operación"}</a><span aria-hidden="true">›</span>{title}</p><div className="admin-title"><AdminIcon kind="catalog"/><div><h1>{title}</h1><p>{description}</p></div></div>{(active==="asistencia"||active==="configuracion")?content:<InstallationGate area={active}>{content}</InstallationGate>}</main>
    </div>
  </div></NavigationBoundary></InstallationProvider>;
}
