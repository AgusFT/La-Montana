import {ContextHelp} from "@/components/context-help";
import {TutorialLink} from "@/components/tutorial-link";
import {redirect} from "next/navigation";
import {AdminShell} from "@/components/admin-shell";
import {LogoutButton} from "@/components/identity-forms";
import {RiderDesk} from "@/components/rider-desk";
import {getSession} from "@/lib/identity-server";
import {getOperationContext} from "@/lib/organization-server";
import {sessionHome} from "@/lib/roles";
import "@/app/admin.css";

export const dynamic="force-dynamic";

export default async function RepartoPage(){
  const session=await getSession();
  if(session.state==="anonymous")redirect("/acceso");
  if(session.state!=="authenticated")return <main className="shell"><p role="alert">No pudimos verificar tu sesión. <a href="/reparto" data-action="retry">Reintentar</a></p></main>;
  const profile=session.profile;
  const admin=profile.rol==="ADMIN_ADMIN";
  if(profile.debeCambiarContrasena||profile.puntoRetiro||(!admin&&!(profile.rol==="EMPLEADO"&&profile.repartidor)))
    redirect(sessionHome(profile));
  const name=`${profile.nombre} ${profile.apellido}`;
  const desk=profile.repartidor?<ContextHelp area="reparto" role="repartidor"><RiderDesk enabled admin={admin}/></ContextHelp>:<RiderDesk enabled={false} admin={admin}/>;
  if(admin)return <AdminShell title="Mis repartos" description="Pedidos asignados a tu cuenta y próximos destinos." name={name} active="reparto">{desk}</AdminShell>;
  const context=await getOperationContext();
  return <div className="standalone-account-layout">
  <aside className="standalone-account-art account-sidebar-art" aria-hidden="true"/>
  <div className="admin-layout"><div className="admin-main">
    <header className="admin-topbar"><strong>La Montaña · Reparto</strong><div className="admin-user"><strong>{name}</strong><LogoutButton/></div></header>
    <main className="admin-content">
      <h1>Mis repartos</h1>
      <nav className="client-actions" aria-label="Mi cuenta">
        {!!context?.permisos.length&&<a className="admin-button secondary" href="/operacion" data-action="next">Mi operación</a>}
        <TutorialLink recorrido="repartidor"/>
        <a className="admin-button secondary" href="/cuenta/seguridad" data-action="team">Seguridad de la cuenta</a>
      </nav>
      {desk}
    </main>
  </div></div></div>;
}
