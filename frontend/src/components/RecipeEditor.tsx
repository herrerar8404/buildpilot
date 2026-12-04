import type { Catalog,Definition,Resource,Source,Work } from '../services/recipeService';
const field='rounded border p-2 w-full';
const number=(s:string)=>s===''?null:Number(s);
const newWork=():Work=>({key:crypto.randomUUID(),name:'',unit:'M2',source:'AREA',component:'COMMON',resources:[]});
export const newDefinition=():Definition=>({name:'',description:'',unit:'M2',works:[newWork()]});
export function RecipeEditor({value,onChange,catalog}:{value:Definition;onChange:(d:Definition)=>void;catalog:Catalog[]}) {
 const work=(i:number,patch:Partial<Work>)=>onChange({...value,works:value.works.map((w,n)=>n===i?{...w,...patch}:w)});
 const resource=(i:number,j:number,patch:Partial<Resource>)=>work(i,{resources:value.works[i].resources.map((r,n)=>n===j?{...r,...patch}:r)});
 return <div className="space-y-3">
 <label>Nombre de receta<input required maxLength={150} className={field} value={value.name} onChange={e=>onChange({...value,name:e.target.value})}/></label>
 <label>Descripción y especificaciones<textarea maxLength={2000} className={field} value={value.description??''} onChange={e=>onChange({...value,description:e.target.value})}/></label>
 <label>Unidad general de receta<input required className={field} value={value.unit} onChange={e=>onChange({...value,unit:e.target.value.toUpperCase()})}/></label>
 {value.works.map((w,i)=><fieldset key={w.key} className="space-y-2 rounded border p-3"><legend>Trabajo {i+1}</legend>
  <div className="grid gap-2 md:grid-cols-3"><label>Nombre del trabajo<input required className={field} value={w.name} onChange={e=>work(i,{name:e.target.value})}/></label>
  <label>Fuente de cantidad<select className={field} value={w.source} onChange={e=>{const source=e.target.value as Source;work(i,{source,unit:({AREA:'M2',LENGTH:'ML',VOLUME:'M3',PIECES:'PIECE'} as Partial<Record<Source,string>>)[source]??w.unit});}}>{Object.entries({AREA:'Área real',LENGTH:'Longitud de muro',VOLUME:'Volumen real',PIECES:'Piezas del elemento',MANUAL:'Captura manual con motivo',STRUCTURAL:'Resultado estructural (pendiente)'}).map(([v,t])=><option key={v} value={v}>{t}</option>)}</select></label>
  <label>Unidad del trabajo<input required className={field} value={w.unit} onChange={e=>work(i,{unit:e.target.value.toUpperCase()})}/></label>
  <label>Componente<select className={field} value={w.component} onChange={e=>work(i,{component:e.target.value as Work['component']})}><option value="COMMON">Construcción común</option><option value="FACE_FINISH">Acabado de una cara</option></select></label></div>
  {w.resources.map((r,j)=><fieldset key={r.key} className="grid gap-2 rounded bg-slate-50 p-2 md:grid-cols-3"><legend>Recurso {j+1}</legend>
   <label>Concepto de catálogo<select required className={field} value={`${r.kind}:${r.catalogId}`} onChange={e=>{const c=catalog.find(c=>`${c.kind}:${c.id}`===e.target.value);if(c)resource(i,j,{kind:c.kind,catalogId:c.id,name:c.name,unit:c.unit,price:c.price,priceOrigin:'tarifa explícita',mode:c.kind==='LABOR'?'PIECEWORK':'CONSUMPTION',waste:0});}}><option value="">Selecciona un recurso</option>{catalog.filter(c=>c.active).map(c=><option key={`${c.kind}:${c.id}`} value={`${c.kind}:${c.id}`}>{c.name} / {c.unit} ({c.kind})</option>)}</select></label>
   <label>Modalidad<select className={field} value={r.mode} onChange={e=>resource(i,j,{mode:e.target.value as Resource['mode']})}>{r.kind==='LABOR'?<><option value="PIECEWORK">Destajo por unidad del trabajo</option><option value="TIME">Tiempo con rendimiento</option></>:<><option value="CONSUMPTION">Consumo por unidad de trabajo</option>{r.kind==='EQUIPMENT'&&<option value="TIME">Tiempo con rendimiento</option>}</>}</select></label>
   <label>{r.mode==='TIME'?'Rendimiento (unidades de trabajo por tiempo)':'Consumo (unidades del recurso por trabajo)'}<input required type="number" min="0.0001" step="0.0001" className={field} value={r.consumption} onChange={e=>resource(i,j,{consumption:Number(e.target.value)})}/></label>
   <label>Precio / tarifa guardada<input required type="number" min="0" step="0.01" className={field} value={r.price??''} onChange={e=>resource(i,j,{price:number(e.target.value),priceOrigin:'tarifa explícita'})}/></label>
   {r.kind==='MATERIAL'&&<label>Merma %<input type="number" min="0" max="100" step="0.01" className={field} value={r.waste??0} onChange={e=>resource(i,j,{waste:number(e.target.value)})}/></label>}
   {r.mode==='TIME'&&<><label>Unidad del rendimiento<select className={field} value={r.productivityUnit??''} onChange={e=>resource(i,j,{productivityUnit:e.target.value as 'HOUR'|'DAY'})}><option value="">Selecciona</option><option value="HOUR">Hora</option><option value="DAY">Jornada</option></select></label><label>Horas por jornada (solo para conversión)<input type="number" min="0.0001" max="24" step="0.0001" className={field} value={r.hoursPerDay??''} onChange={e=>resource(i,j,{hoursPerDay:number(e.target.value)})}/></label></>}
   {r.kind==='LABOR'&&<label>Otros trabajos incluidos en esta tarifa<select multiple className={field} value={r.covers} onChange={e=>resource(i,j,{covers:Array.from(e.target.selectedOptions,o=>o.value)})}>{value.works.filter(x=>x.key!==w.key).map(x=><option key={x.key} value={x.key}>{x.name||'Trabajo sin nombre'}</option>)}</select></label>}
   <button type="button" onClick={()=>work(i,{resources:w.resources.filter((_,n)=>n!==j)})}>Quitar recurso</button>
  </fieldset>)}
  <button type="button" className="rounded border px-3 py-1" onClick={()=>work(i,{resources:[...w.resources,{key:crypto.randomUUID(),kind:'MATERIAL',catalogId:0,mode:'CONSUMPTION',consumption:1,waste:0,price:null,productivityUnit:null,hoursPerDay:null,covers:[]}]})}>Agregar recurso</button>
  <button type="button" className="ml-3" onClick={()=>onChange({...value,works:value.works.filter((_,n)=>n!==i)})}>Quitar trabajo</button>
 </fieldset>)}
 <button type="button" className="rounded border px-3 py-1" onClick={()=>onChange({...value,works:[...value.works,newWork()]})}>Agregar trabajo</button>
 </div>;
}
