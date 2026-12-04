import { api } from './estimationService';
export type Kind = 'MATERIAL'|'LABOR'|'EQUIPMENT';
export type Source = 'AREA'|'LENGTH'|'VOLUME'|'PIECES'|'MANUAL'|'STRUCTURAL';
export interface Resource { key:string; kind:Kind; catalogId:number; mode:'CONSUMPTION'|'PIECEWORK'|'TIME'; consumption:number; waste:number|null; price:number|null; productivityUnit:'HOUR'|'DAY'|null; hoursPerDay:number|null; covers:string[]; name?:string; unit?:string; priceOrigin?:string }
export interface Work { key:string; name:string; unit:string; source:Source; component:'COMMON'|'FACE_FINISH'; resources:Resource[] }
export interface Definition { name:string; description:string; unit:string; works:Work[] }
export interface Catalog { id:number; kind:Kind; name:string; unit:string; price:number; active:boolean; revision:number }
export interface Version { id:number; number:number; definition:Definition; createdAt:string }
export interface Recipe { id:number; active:boolean; revision:number; versions:Version[] }
export interface Binding { workKey:string; elementId:number|null; manualQuantity:number|null; provenance:string }
export interface Report { lines:{workKey:string;resourceKey:string;work:string;name:string;kind:Kind;basis:number|null;workUnit:string;quantity:number|null;unit:string;price:number;waste:number;cost:number|null;origin:string}[]; pending:string[];materials:number;labor:number;equipment:number;total:number }
export interface Snapshot { versionId:number;definition:Definition;bindings:Binding[];report:Report;adjusted:boolean }
export interface Application { elementId:number;recipeId:number;revision:number;snapshot:Snapshot;pending:string[] }
export interface Apply { versionId:number;expectedRevision:number;bindings:Binding[];adjustment:Definition|null;previewToken?:string }
export interface Preview {token:string;proposed:Snapshot;previous:Application|null}
export const recipesApi = {
 catalog:()=>api<Catalog[]>('/recipe-resources'), list:()=>api<Recipe[]>('/recipes'),
 save:(id:number|null,definition:Definition,expectedRevision:number)=>api<Recipe>(id?`/recipes/${id}`:'/recipes',id?'PUT':'POST',{definition,expectedRevision}),
 active:(r:Recipe)=>api<Recipe>(`/recipes/${r.id}/active`,'PUT',{active:!r.active,expectedRevision:r.revision}),
 duplicate:(id:number)=>api<Recipe>(`/recipes/${id}/duplicate`,'POST'),
 application:(id:number)=>api<Application|null>(`/construction-elements/${id}/recipe`),
 preview:(id:number,request:Apply)=>api<Preview>(`/construction-elements/${id}/recipe/preview`,'POST',request),
 apply:(id:number,request:Apply)=>api<Application>(`/construction-elements/${id}/recipe`,'PUT',request),
};
