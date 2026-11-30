import {getPractice} from "@/lib/tutorial-server";

export async function TutorialLink({recorrido}:{recorrido?:string}={}) {
  const result=await getPractice(recorrido);
  if (result.status==="denied" || result.status==="anonymous") return null;
  return <a href={recorrido?`/tutorial?recorrido=${recorrido}`:"/tutorial"}><span aria-hidden="true">▷</span> Tutorial</a>;
}
