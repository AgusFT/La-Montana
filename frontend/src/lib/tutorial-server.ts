import "server-only";
import {cookies} from "next/headers";
import {isPracticeState, type PracticeState} from "./tutorial-practice";

type Result = {status:"ok"; progress:PracticeState} | {status:"denied"|"anonymous"|"unavailable"};
export async function getPractice(recorrido?:string): Promise<Result> {
  const base = process.env.BACKEND_INTERNAL_URL;
  if (!base) return {status:"unavailable"};
  try {
    const response = await fetch(`${base.replace(/\/+$/, "")}/api/tutorial${recorrido?`?recorrido=${encodeURIComponent(recorrido)}`:""}`, {
      headers: {Cookie:(await cookies()).toString()}, cache:"no-store", redirect:"error", signal:AbortSignal.timeout(8000),
    });
    if (response.status===403) return {status:"denied"};
    if (response.status===401) return {status:"anonymous"};
    if (response.ok) {
      const progress:unknown=await response.json();
      if (isPracticeState(progress)) return {status:"ok",progress};
    }
  } catch { /* La vista permite reintentar sin modificar el progreso. */ }
  return {status:"unavailable"};
}
