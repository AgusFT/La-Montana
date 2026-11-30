import chapters from "./tutorial/edicion3.json";
export type EditionChapter = {
  id:string; roles:string[]; title:string; path:string; intro:string; facts:string[];
  fields:{key:string;label:string;options:{value:string;label:string}[];answer:string;feedback:string}[];
  result:string; area:string; requirements:Partial<Record<string,string[]>>; delegate:string;
};
export const editionChapters:readonly EditionChapter[] = chapters;
export const editionLessons=(role:string)=>editionChapters.filter(c=>c.roles.includes(role)).map(c=>[c.id,c.title,c.intro] as const);
export const canPractice=(c:EditionChapter,role:string,permissions:readonly string[])=>c.roles.includes(role)&&(c.requirements[role]??[]).every(p=>permissions.includes(p));
