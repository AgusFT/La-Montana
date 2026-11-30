import {editionLessons,editionChapters} from "./tutorial-edition3";
import {ownerExamples, ownerLessons} from "./tutorial-owner-lessons";
import {clientLessons, employeeLessons, roleExamples} from "./tutorial-role-lessons";

type Chapter = readonly [id:string, title:string, hint:string];
export const lessons: Record<"propietario"|"empleado"|"cliente"|"repartidor"|"punto_retiro"|"soporte", readonly Chapter[]> = {
  cliente:[...clientLessons,...editionLessons("cliente")], empleado:[...employeeLessons,...editionLessons("empleado")], propietario:[...ownerLessons,...editionLessons("propietario")],
  repartidor:editionLessons("repartidor"), punto_retiro:editionLessons("punto_retiro"), soporte:editionLessons("soporte"),
};
export type PracticeRole = keyof typeof lessons;
export const tutorialHomes:Record<PracticeRole,string>={propietario:"/administracion",empleado:"/operacion",cliente:"/cliente",repartidor:"/reparto",punto_retiro:"/punto-retiro",soporte:"/administracion"};
export function chapterExample(role:PracticeRole, chapter:string):Record<string,string> {
  if(editionChapters.some(c=>c.id===chapter))return {};
  if(role!=="propietario"&&role!=="empleado"&&role!=="cliente")return {};
  return role==="propietario" ? ownerExamples(chapter) : roleExamples(role,chapter);
}
export const roleTitles = {cliente:"Cliente", empleado:"Empleado", propietario:"Propietario",repartidor:"Repartidor",punto_retiro:"Punto de retiro",soporte:"Soporte técnico"};
type ProgressStatus = "NUEVO" | "ACTIVO" | "PAUSADO" | "COMPLETO";
type PreviousProgress = {version:number;estado:ProgressStatus; intento:number; completados:string[]; total:number};
export type PracticeState = {
  version:3;
  anterior:PreviousProgress|null;
  recorrido:PracticeRole;
  recorridos:PracticeRole[];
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
  return Number.isSafeInteger(p.version) && Number(p.version)>0 && Number(p.version)<3 && knownStatus(p.estado) && Number.isSafeInteger(p.intento) && Number.isSafeInteger(p.total)
    && stringArray(p.completados) && p.completados.length<=Number(p.total);
}
export function isPracticeState(value:unknown): value is PracticeState {
  if (!value || typeof value!=="object") return false;
  const s=value as Partial<PracticeState>;
  if (s.version!==3 || !isPrevious(s.anterior) || !s.recorrido || !Object.hasOwn(lessons,s.recorrido)) return false;
  if (!Array.isArray(s.recorridos)||!s.recorridos.includes(s.recorrido)||!s.recorridos.every(r=>Object.hasOwn(lessons,r))) return false;
  if (s.segmento != null && typeof s.segmento !== "string") return false;
  const steps=lessons[s.recorrido].map(([id])=>id);
  return typeof s.paso==="string" && steps.includes(s.paso) && knownStatus(s.estado)
    && Number.isSafeInteger(s.intento) && Number.isSafeInteger(s.revision)
    && stringArray(s.permisos) && stringArray(s.completados) && s.completados.every(id=>steps.includes(id))
    && !!s.elecciones && typeof s.elecciones==="object" && !Array.isArray(s.elecciones)
    && Object.values(s.elecciones).every(v=>typeof v==="string");
}
