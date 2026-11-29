import {getPractice} from "@/lib/tutorial-server";

export async function TutorialLink() {
  const result=await getPractice();
  if (result.status==="denied" || result.status==="anonymous") return null;
  return <a href="/tutorial"><span aria-hidden="true">▷</span> Tutorial</a>;
}
