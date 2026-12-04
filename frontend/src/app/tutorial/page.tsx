import {tutorialHomes} from "@/lib/tutorial-practice";
import {redirect} from "next/navigation";
import {getSession} from "@/lib/identity-server";
import {sessionHome} from "@/lib/roles";
import {getPractice} from "@/lib/tutorial-server";
import {IdentityShell} from "@/components/identity-shell";
import {PracticeWorkspace} from "@/components/tutorial-workspace";
import "./practice.css";

export const dynamic="force-dynamic";
export const metadata={title:"Tutorial de práctica · La Montaña"};

export default async function TutorialPage({searchParams}:{searchParams:Promise<{recorrido?:string}>}) {
  const session=await getSession();
  if (session.state==="anonymous") redirect("/acceso?tutorial=1");
  if (session.state==="authenticated" && session.profile.debeCambiarContrasena) redirect("/cuenta/seguridad");
  if (session.state==="authenticated") {
    const home=sessionHome(session.profile);
    const result=await getPractice((await searchParams).recorrido);
    if (result.status==="anonymous") redirect("/acceso?tutorial=1");
    if (result.status==="denied") return <IdentityShell title="Tutorial de práctica" description="Esta cuenta no tiene un recorrido habilitado."><a href={home} data-action="back">Volver a mi panel</a></IdentityShell>;
    if (result.status==="ok") return <PracticeWorkspace initial={result.progress} home={tutorialHomes[result.progress.recorrido]} account={session.profile.codigoPublico}/>;
  }
  return <IdentityShell title="Tutorial de práctica" description="No pudimos recuperar tu recorrido."><a href="/tutorial" data-action="retry">Volver a intentar</a></IdentityShell>;
}
