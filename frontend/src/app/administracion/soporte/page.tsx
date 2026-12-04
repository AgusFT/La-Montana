import { redirect } from "next/navigation";
import { getSession } from "@/lib/identity-server";
import { roleHome } from "@/lib/roles";
import { AdminShell } from "@/components/admin-shell";
import { AsistenciaYG } from "@/components/asistencia-yg";

export const dynamic = "force-dynamic";
export default async function SoportePage() {
  const session = await getSession();
  if (session.state === "anonymous") redirect("/acceso");
  if (session.state !== "authenticated")
    return (
      <main>
        <p role="alert">
          No pudimos verificar tu sesión.{" "}
          <a href="/administracion/soporte" data-action="retry">Volver a intentar</a>
        </p>
      </main>
    );
  if (session.profile.debeCambiarContrasena) redirect("/cuenta/seguridad");
  if (session.profile.rol !== "ADMIN_ADMIN" || !session.profile.propietario)
    redirect(roleHome(session.profile.rol));
  return (
    <AdminShell
      active="asistencia"
      name={session.profile.nombre + " " + session.profile.apellido}
      title="Asistencia de YG Soluciones"
      description="Consultá por tu plan, seguí tus tickets y administrá el acceso técnico a tu imprenta."
    >
      <AsistenciaYG ownerId={session.profile.codigoPublico} />
    </AdminShell>
  );
}
