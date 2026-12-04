import {ContextHelp} from "@/components/context-help";
import {getPractice} from "@/lib/tutorial-server";
//#region ENCABEZADO · src/app/cuenta/seguridad/page.tsx
/*
 * ========================================================================
 * ARCHIVO: src/app/cuenta/seguridad/page.tsx
 * ========================================================================
 * FUNCIÓN
 * Presenta las acciones de seguridad de la cuenta autenticada, incluyendo verificación de correo y
 * cambio de contraseña.
 *
 * ------------------------------------------------------------------------
 * COMPONENTES, FUNCIONES Y MÉTODOS DECLARADOS
 * Incluye funciones nombradas, auxiliares anidadas y callbacks asignados a un nombre. Ámbito ::
 * firma identifica funciones internas; el retorno se muestra cuando está declarado explícitamente.
 * - [export, default, async] AccountSecurityPage()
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

import { redirect } from "next/navigation";
import { IdentityShell } from "@/components/identity-shell";
import { LogoutButton } from "@/components/identity-forms";
import { EmailVerificationForm, PasswordChangeForm } from "@/components/security-forms";
import { getSession } from "@/lib/identity-server";
import { roleHome } from "@/lib/roles";

export const dynamic = "force-dynamic";
export default async function AccountSecurityPage() {
  const session = await getSession();
  if (session.state === "anonymous") redirect("/acceso");
  if (session.state === "unavailable") return <IdentityShell title="Seguridad de la cuenta" description="Verificación de tu sesión."><p className="form-message error-message" role="alert">No pudimos verificar la sesión. <a href="/cuenta/seguridad" data-action="retry">Volver a comprobar</a></p></IdentityShell>;
  if (session.state !== "authenticated") return null;
  const { profile } = session;
  const practice=profile.debeCambiarContrasena?null:await getPractice();
  return <IdentityShell title="Seguridad de la cuenta" description="Verificá tu correo y administrá tu contraseña.">
    <ContextHelp area="seguridad" role={practice?.status==="ok"?practice.progress.recorrido:"cliente"} practiceLink={practice?.status==="ok"}>
    <div className="owner-profile"><h2>{profile.nombre} {profile.apellido}</h2><p>{profile.correo}</p></div>
    {profile.debeCambiarContrasena && <p className="form-message security-notice" role="status">Antes de continuar, cambiá tu contraseña inicial. Luego podrás volver a ingresar y acceder a tus sucursales.</p>}
    {profile.debeCambiarContrasena && <PasswordChangeForm />}
    {profile.correoLocal ? <p>Tu cuenta usa un correo de prueba local. Pedí al administrador que cambie tu contraseña.</p> : <EmailVerificationForm correo={profile.correo} verified={profile.correoVerificado} />}
    {profile.rol==="ADMIN_ADMIN" && <details className="edit-details"><summary data-action="help">Cómo configurar y probar el correo SMTP</summary><ol>
      <li>En la PC de la imprenta, abrí La Montaña → Mantenimiento → Configurar red y correo.</li>
      <li>En Standard, copiá el servidor, puerto y cifrado indicados por el proveedor. Los valores habituales son 587 con STARTTLS y 465 con TLS. Completá el remitente autorizado y, si corresponde, el usuario y la contraseña SMTP o de aplicación.</li>
      <li>Guardá. En Mantenimiento, elegí Comprobar publicación y correo. Enviá la prueba a una dirección real e ingresá el código recibido. Si tarda, revisá el correo no deseado.</li>
      <li>El perfil Desarrollo entrega en su buzón de pruebas. Un empleado con correo de prueba local recibe su clave directamente de un administrador.</li>
    </ol></details>}
    {!profile.correoLocal && !profile.debeCambiarContrasena && <PasswordChangeForm />}
    <div className="page-actions">{!profile.debeCambiarContrasena && <a className="secondary-link" href={profile.puntoRetiro?"/punto-retiro":roleHome(profile.rol)} data-action="back">Volver a mi espacio</a>}<LogoutButton /></div>
  </ContextHelp></IdentityShell>;
}
