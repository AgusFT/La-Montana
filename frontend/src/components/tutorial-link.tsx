import {getPractice} from "@/lib/tutorial-server";

export async function TutorialLink() {
  const result=await getPractice();
  if (result.status==="denied" || result.status==="anonymous") return null;
  const state=result.status==="ok" ? result.progress.estado : undefined;
  const label = state==="NUEVO" ? "Empezar tutorial" : state==="COMPLETO" ? "Revisar tutorial" : state ? "Retomar tutorial" : "Tutorial de práctica";
  return <a href="/tutorial"><span aria-hidden="true">▷</span> {label}</a>;
}
