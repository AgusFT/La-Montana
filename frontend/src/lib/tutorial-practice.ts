import {ownerExamples, ownerLessons} from "./tutorial-owner-lessons";
import {clientLessons, employeeLessons, roleExamples} from "./tutorial-role-lessons";

type Chapter = readonly [id:string, title:string, hint:string];
export const lessons: Record<"propietario"|"empleado"|"cliente", readonly Chapter[]> = {
  cliente:clientLessons, empleado:employeeLessons, propietario:ownerLessons,
};
export type PracticeRole = keyof typeof lessons;
export function chapterExample(role:PracticeRole, chapter:string):Record<string,string> {
  return role==="propietario" ? ownerExamples(chapter) : roleExamples(role,chapter);
}
export const roleTitles = {cliente:"Cliente", empleado:"Empleado", propietario:"Propietario"};
type ProgressStatus = "NUEVO" | "ACTIVO" | "PAUSADO" | "COMPLETO";
type PreviousProgress = {estado:ProgressStatus; intento:number; completados:string[]; total:number};
export type PracticeState = {
  version:2;
  anterior:PreviousProgress|null;
  recorrido:PracticeRole;
  permisos:string[];
  estado:ProgressStatus;
  intento:number;
  revision:number;
  paso:string;
  segmento?:string|null;
  completados:string[];
  elecciones:Record<string,string>;
};
export type ScenarioProps = Pick<PracticeState,"recorrido"|"permisos"|"paso"|"elecciones"> & {
  disabled:boolean;
  readOnly?:boolean;
  onChoice:(key:string,value:string)=>void;
  onComplete:(choices?:Record<string,string>)=>void;
};
const stringArray = (value:unknown): value is string[] => Array.isArray(value) && value.every(v=>typeof v==="string");
const knownStatus = (value:unknown) => ["NUEVO","ACTIVO","PAUSADO","COMPLETO"].includes(String(value));
function isPrevious(value:unknown):value is PreviousProgress|null {
  if (value===null) return true;
  if (!value || typeof value!=="object") return false;
  const p=value as Partial<PreviousProgress>;
  return knownStatus(p.estado) && Number.isSafeInteger(p.intento) && Number.isSafeInteger(p.total)
    && stringArray(p.completados) && p.completados.length<=Number(p.total);
}
export function isPracticeState(value:unknown): value is PracticeState {
  if (!value || typeof value!=="object") return false;
  const s=value as Partial<PracticeState>;
  if (s.version!==2 || !isPrevious(s.anterior) || !s.recorrido || !Object.hasOwn(lessons,s.recorrido)) return false;
  if (s.segmento != null && typeof s.segmento !== "string") return false;
  const steps=lessons[s.recorrido].map(([id])=>id);
  return typeof s.paso==="string" && steps.includes(s.paso) && knownStatus(s.estado)
    && Number.isSafeInteger(s.intento) && Number.isSafeInteger(s.revision)
    && stringArray(s.permisos) && stringArray(s.completados) && s.completados.every(id=>steps.includes(id))
    && !!s.elecciones && typeof s.elecciones==="object" && !Array.isArray(s.elecciones)
    && Object.values(s.elecciones).every(v=>typeof v==="string");
}
