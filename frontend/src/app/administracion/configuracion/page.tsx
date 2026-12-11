//#region ENCABEZADO · src/app/administracion/configuracion/page.tsx
/*
 * ========================================================================
 * ARCHIVO: src/app/administracion/configuracion/page.tsx
 * ========================================================================
 * FUNCIÓN
 * Comprueba el acceso del propietario y carga el estado inicial del asistente de configuración
 * operativa, con navegación administrativa permanente.
 *
 * ------------------------------------------------------------------------
 * COMPONENTES, FUNCIONES Y MÉTODOS DECLARADOS
 * Incluye funciones nombradas, auxiliares anidadas y callbacks asignados a un nombre. Ámbito ::
 * firma identifica funciones internas; el retorno se muestra cuando está declarado explícitamente.
 * - [export, default, async] ConfigurationPage({searchParams}:
 *   {searchParams:Promise<{borrador?:string;fase?:string}>})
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

import {redirect} from "next/navigation";
import {AdminShell} from "@/components/admin-shell";
import {MercadoPagoCuenta,RevisionesMercadoPago} from "@/components/mercado-pago";
import {InstallationSettings} from "@/components/installation-settings";
import {InstallationGate} from "@/components/installation-guide";
import "@/app/installation-settings.css";
import {ConfigurationWorkspace} from "@/components/configuration-workspace";
import {getSession} from "@/lib/identity-server";
import {roleHome} from "@/lib/roles";
import {getConfiguration} from "@/lib/configuration-server";
export const dynamic="force-dynamic";
export default async function ConfigurationPage({searchParams}:{searchParams:Promise<{borrador?:string;fase?:string}>}){
  const session=await getSession();
  if(session.state==="anonymous")redirect("/acceso");
  if(session.state==="unavailable")return <main className="shell"><h1>Configuración</h1><p role="alert">No pudimos verificar tu sesión.</p><a href="/administracion/configuracion" data-action="retry">Volver a intentar</a></main>;
  if(session.state!=="authenticated")return null;
  if(session.profile.debeCambiarContrasena)redirect("/cuenta/seguridad");
  if(session.profile.rol!=="ADMIN_ADMIN")redirect(roleHome(session.profile.rol));
  const state=await getConfiguration();const query=await searchParams;
  return <AdminShell title="Configuración" description="Funcionamiento de la imprenta y ajustes de esta instalación" name={`${session.profile.nombre} ${session.profile.apellido}`} active="configuracion">
    {session.profile.propietario&&<InstallationSettings/>}
    <h2 id="configuracion-operativa" tabIndex={-1}>Funcionamiento de la imprenta</h2>
    <InstallationGate area="configuracion"><MercadoPagoCuenta/><RevisionesMercadoPago/>
    {state?<ConfigurationWorkspace initial={state} initialPhase={state.borrador?.codigoPublico===query.borrador?2:/^[1-6]$/.test(query.fase??"")?Number(query.fase):undefined} tourOwner={session.profile.codigoPublico}/>:<div className="admin-card"><p role="alert">No pudimos consultar la configuración.</p><a className="admin-button" href="/administracion/configuracion" data-action="retry">Volver a intentar</a></div>}
    </InstallationGate>
  </AdminShell>;
}
