import {getPractice} from "@/lib/tutorial-server";

export async function TutorialLink() {
  const result=await getPractice();
  if (result.status==="denied" || result.status==="anonymous") return null;
  const state=result.status==="ok" ? result.progress.estado : undefined;
  const inProgress=state==="ACTIVO" || state==="PAUSADO";
  const label = inProgress ? "Retomar tutorial" : state==="NUEVO" ? "Empezar tutorial" : state==="COMPLETO" ? "Revisar tutorial" : "Tutorial de práctica";
  return <>
    <a href={inProgress ? "/tutorial#retomar" : "/tutorial"}><span aria-hidden="true">▷</span> {label}</a>
    {(inProgress || state==="COMPLETO") && <a href="/tutorial#empezar-de-nuevo"><span aria-hidden="true">↺</span> Empezar de nuevo</a>}
  </>;
}
