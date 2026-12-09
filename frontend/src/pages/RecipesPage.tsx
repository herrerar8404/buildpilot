import { useEffect,useState } from 'react';
import { api,type Quotation } from '../services/estimationService';
import { recipesApi,type Apply,type Application,type Binding,type Catalog,type Definition,type Preview,type Recipe,type Version } from '../services/recipeService';
import { RecipeEditor,newDefinition } from '../components/RecipeEditor';
import { RecipeReport } from '../components/RecipeReport';
const field='w-full rounded border p-2';
export function RecipesPage() {
 const [catalog,setCatalog]=useState<Catalog[]>([]),[recipes,setRecipes]=useState<Recipe[]>([]),[edit,setEdit]=useState<Recipe|null>(null),[definition,setDefinition]=useState<Definition>(newDefinition);
 const [error,setError]=useState(''),[message,setMessage]=useState(''),[busy,setBusy]=useState(false);
 const [project,setProject]=useState(''),[quote,setQuote]=useState<Quotation|null>(null),[target,setTarget]=useState(0),[version,setVersion]=useState<Version|null>(null),[app,setApp]=useState<Application|null>(null);
 const [bindings,setBindings]=useState<Binding[]>([]),[adjust,setAdjust]=useState<Definition|null>(null),[preview,setPreview]=useState<Preview|null>(null);
 const [resource,setResource]=useState({id:0,kind:'LABOR',name:'',unit:'M2',price:0,active:true,expectedRevision:0});
 const run=async(fn:()=>Promise<void>)=>{setBusy(true);setError('');setMessage('');try{await fn();}catch(e){setError(e instanceof Error?e.message:String(e));}finally{setBusy(false);}};
 const reload=async()=>{const [c,r]=await Promise.all([recipesApi.catalog(),recipesApi.list()]);setCatalog(c);setRecipes(r);};
 useEffect(()=>{void run(reload);},[]);
 const inventory=quote?.coverageInventory??quote?.rooms??[];
 const elements=inventory.flatMap(r=>r.elements.map(e=>({...e,location:`${r.levelName} / ${r.name} / ${e.name}`})));
 const applyRequest=():Apply=>({versionId:version!.id,expectedRevision:app?.revision??0,bindings:bindings.filter(b=>(adjust??version!.definition).works.some(w=>w.key===b.workKey)).map(b=>(adjust??version!.definition).works.find(w=>w.key===b.workKey)?.source==='MANUAL'?b:{...b,manualQuantity:null,provenance:''}),adjustment:adjust});
 function chooseVersion(v:Version|null){setVersion(v);setAdjust(null);setPreview(null);setBindings(v?.definition.works.map(w=>({workKey:w.key,elementId:null,manualQuantity:null,provenance:''}))??[]);}
 return <div className="space-y-5"><h2 className="text-2xl font-bold">Recetas de obra</h2>
 <p>Define tus consumos y tarifas. No se incluyen rendimientos constructivos universales. Las aplicaciones conservan su versión y precios hasta confirmar una actualización.</p>
 {error&&<p role="alert" className="text-red-700">{error}</p>}{message&&<p role="status">{message}</p>}
 <fieldset disabled={busy} className="space-y-4">
 <details className="rounded border bg-white p-4"><summary>Catálogo de mano de obra y equipo</summary>
 <p>Los materiales se administran en Materiales. Para tiempo usa HOUR (hora) o DAY (jornada).</p>
 <form className="grid gap-2 md:grid-cols-3" onSubmit={e=>{e.preventDefault();void run(async()=>{await api(resource.id?`/recipe-resources/${resource.id}`:'/recipe-resources',resource.id?'PUT':'POST',resource);await reload();setMessage('Concepto guardado. Las aplicaciones existentes conservan su tarifa.');});}}>
 <label>Tipo<select className={field} value={resource.kind} onChange={e=>setResource({...resource,kind:e.target.value})}><option value="LABOR">Mano de obra</option><option value="EQUIPMENT">Equipo</option></select></label>
 <label>Nombre del concepto<input required className={field} value={resource.name} onChange={e=>setResource({...resource,name:e.target.value})}/></label>
 <label>Unidad de cobro<input required className={field} value={resource.unit} onChange={e=>setResource({...resource,unit:e.target.value.toUpperCase()})}/></label>
 <label>Tarifa del concepto<input required type="number" step="0.01" min="0" className={field} value={resource.price} onChange={e=>setResource({...resource,price:Number(e.target.value)})}/></label>
 <label><input type="checkbox" checked={resource.active} onChange={e=>setResource({...resource,active:e.target.checked})}/> Activo</label><button className="rounded border p-2">Guardar concepto</button>
 </form>
 {catalog.filter(c=>c.kind!=='MATERIAL').map(c=><button key={c.id} className="m-1 rounded border p-2" onClick={()=>setResource({id:c.id,kind:c.kind,name:c.name,unit:c.unit,price:c.price,active:c.active,expectedRevision:c.revision})}>{c.name} / {c.unit} · ${c.price} {c.active?'':'(inactivo)'}</button>)}
 <button onClick={()=>setResource({id:0,kind:'LABOR',name:'',unit:'M2',price:0,active:true,expectedRevision:0})}>Nuevo concepto</button>
 </details>
 <div className="space-y-2 rounded border bg-white p-4"><h3 className="font-bold">Biblioteca y versiones</h3>
 {recipes.map(r=><div key={r.id} className="flex flex-wrap gap-2 border-b p-2"><span>{r.versions[0].definition.name} · v{r.versions[0].number} {r.active?'':'(inactiva)'}</span>
 <button onClick={()=>{setEdit(r);setDefinition(r.versions[0].definition);}}>Editar receta</button>
 <button onClick={()=>void run(async()=>{await recipesApi.duplicate(r.id);await reload();setMessage('Copia independiente creada.');})}>Duplicar</button>
 <button onClick={()=>void run(async()=>{await recipesApi.active(r);await reload();})}>{r.active?'Desactivar':'Reactivar'}</button></div>)}
 <button onClick={()=>{setEdit(null);setDefinition(newDefinition());}}>Nueva receta</button>
 <form className="space-y-3" onSubmit={e=>{e.preventDefault();void run(async()=>{const saved=await recipesApi.save(edit?.id??null,definition,edit?.revision??0);setEdit(saved);setDefinition(saved.versions[0].definition);await reload();setMessage('Versión guardada. Las aplicaciones no se actualizaron automáticamente.');});}}>
 <RecipeEditor value={definition} onChange={setDefinition} catalog={catalog}/><button className="rounded bg-blue-700 px-4 py-2 text-white">Guardar versión de receta</button>
 </form></div>
 <section className="space-y-3 rounded border bg-white p-4"><h3 className="font-bold">Aplicar o actualizar una receta</h3>
 <p>Define primero el alcance en Cotizaciones. La receta cobra sus recursos una sola vez; los importes globales anteriores quedan conservados, fuera del alcance por concepto.</p>
 <div className="flex gap-2"><label>Proyecto ID<input className={field} type="number" min="1" value={project} onChange={e=>{setProject(e.target.value);setQuote(null);setTarget(0);setApp(null);setPreview(null);}}/></label>
 <button onClick={()=>void run(async()=>{const q=await api<Quotation>(`/projects/${project}/quotation`);setQuote(q);setTarget(0);setApp(null);chooseVersion(null);})}>Cargar elementos</button></div>
 <label>Elemento a presupuestar<select className={field} value={target||''} onChange={e=>{const id=Number(e.target.value);setTarget(id);setPreview(null);void run(async()=>{const a=await recipesApi.application(id);setApp(a);if(a){const v=recipes.flatMap(r=>r.versions).find(v=>v.id===a.snapshot.versionId)??null;setVersion(v);setAdjust(a.snapshot.adjusted?a.snapshot.definition:null);setBindings(a.snapshot.bindings);}else chooseVersion(null);});}}><option value="">Selecciona</option>{elements.map(e=><option key={e.id} value={e.id}>{e.location}</option>)}</select></label>
 {app&&<details open><summary>Aplicación actual · revisión {app.revision} {app.snapshot.adjusted?'(ajustada)':''}</summary>{app.pending.map(p=><p key={p}>{p}</p>)}<RecipeReport report={app.snapshot.report}/></details>}
 <label>Versión a aplicar<select className={field} value={version?.id??''} onChange={e=>chooseVersion(recipes.flatMap(r=>r.versions).find(v=>v.id===Number(e.target.value))??null)}><option value="">Selecciona</option>{recipes.filter(r=>r.active).flatMap(r=>r.versions.map(v=><option key={v.id} value={v.id}>{v.definition.name} · v{v.number}</option>))}</select></label>
 {version&&<>
 <label><input type="checkbox" checked={!!adjust} onChange={e=>{setAdjust(e.target.checked?version.definition:null);setPreview(null);}}/> Ajustar solamente esta aplicación (no modifica la receta)</label>
 {adjust&&<RecipeEditor value={adjust} onChange={d=>{setAdjust(d);setPreview(null);}} catalog={catalog}/>}
 {(adjust??version.definition).works.map(w=>{const b=bindings.find(b=>b.workKey===w.key)??{workKey:w.key,elementId:null,manualQuantity:null,provenance:''};const change=(p:Partial<Binding>)=>{setBindings([...bindings.filter(x=>x.workKey!==w.key),{...b,...p}]);setPreview(null);};return <fieldset key={w.key} className="space-y-2 rounded border p-3"><legend>{w.name} · {w.source} / {w.unit}</legend>
 <label>Fuente del trabajo<select className={field} value={b.elementId??''} onChange={e=>change({elementId:e.target.value?Number(e.target.value):null})}><option value="">El elemento a presupuestar</option>{elements.map(e=><option key={e.id} value={e.id}>{e.location}</option>)}</select></label>
 {w.source==='MANUAL'&&<><label>Cantidad manual<input className={field} type="number" min="0.0001" step="0.0001" value={b.manualQuantity??''} onChange={e=>change({manualQuantity:e.target.value?Number(e.target.value):null})}/></label><label>Procedencia / motivo<input className={field} value={b.provenance} onChange={e=>change({provenance:e.target.value})}/></label></>}
 </fieldset>;})}
 <button disabled={!target} className="rounded border p-2" onClick={()=>void run(async()=>{setPreview(await recipesApi.preview(target,applyRequest()));})}>Previsualizar diferencias</button>
 {preview&&<div className="space-y-3"><p>Anterior: ${preview.previous?.snapshot.report.total.toFixed(2)??'0.00'} → Propuesto: ${preview.proposed.report.total.toFixed(2)}. Revisa cantidades, recursos y tarifas antes de confirmar.</p>{preview.previous&&<details><summary>Cantidades y costos anteriores</summary><RecipeReport report={preview.previous.snapshot.report}/></details>}<RecipeReport report={preview.proposed.report}/><button className="rounded bg-blue-700 p-2 text-white" onClick={()=>void run(async()=>{setApp(await recipesApi.apply(target,{...applyRequest(),previewToken:preview.token}));setPreview(null);setMessage('Aplicación guardada. Recarga la cotización para revisar el alcance y los totales.');})}>Confirmar esta aplicación</button></div>}
 </>}
 </section></fieldset></div>;
}
