import { useProjectRole } from "../access/useProjectRole";
import { authFetch } from "../services/sessionService";
import { ProjectWorkspaceNav } from "../components/ProjectWorkspaceNav";
import {useEffect,useState} from 'react';
import {Link,useSearchParams} from 'react-router-dom';
import {api,API_BASE,type Quotation} from '../services/estimationService';
const field = "workspace-input";
const money = new Intl.NumberFormat("es-MX", { style: "currency", currency: "MXN" });
const searchText = (text: string) => text.normalize("NFD").replace(/\p{Diacritic}/gu, "").trim().toLocaleLowerCase("es-MX");
interface Element {id:number;roomId:number;name:string;elementType:string;quantity:number|null;calculatedArea:number|null;unitMeasure:string;description:string|null;templateId:number|null;generationKey:string|null;physicalWallId:number|null;horizontalSurfaceId:number|null}
interface Line {id:number;materialId:number;materialName:string;requiredQuantity:number;performancePerM2:number|null;wastePercentage:number;notes:string;quantityMode:'AUTO'|'MANUAL';quantityProvenance:string;unitPriceOverride:number|null;calculatedCost:number}
interface Impact {token:string;kind:string;id:number;rooms:string[];elementIds:number[];effects:string[]}
interface Changes {token:string;changes:{lineId:number;name:string;quantityMode:string;oldQuantity:number;newQuantity:number;oldCost:number;newCost:number;provenance:string}[];warnings:string[]}
const blank=()=>({name:'',elementType:'OTHER',quantity:1 as number|null,calculatedArea:null as number|null,unitMeasure:'UNIT',description:'',templateId:null as number|null});
export function OperationsPage(){
 const [params,setParams]=useSearchParams();
 const requestedProject=params.get('projectId')??'';
 const requestedElement = Number(params.get('elementId'));
 const [search, setSearch] = useState("");
 const [newElement, setNewElement] = useState(false);
 const [projectName,setProjectName]=useState('');
 const [project,setProject]=useState(requestedProject),[quote,setQuote]=useState<Quotation|null>(null),[rooms,setRooms]=useState<{id:number;name:string}[]>([]),[room,setRoom]=useState(0),[target,setTarget]=useState<Element|null>(null),[element,setElement]=useState(blank);
 const [lines,setLines]=useState<Line[]>([]),[lineId,setLineId]=useState(0),[material,setMaterial]=useState(0),[catalog,setCatalog]=useState<{id:number;name:string}[]>([]);
 const [line,setLine]=useState({requiredQuantity:1,performancePerM2:null as number|null,wastePercentage:0,notes:'',quantityMode:'MANUAL',quantityProvenance:'',unitPriceOverride:null as number|null,useCatalogPrice:true});
 const [busy,setBusy]=useState(false),[error,setError]=useState(''),[message,setMessage]=useState(''),[impact,setImpact]=useState<Impact|null>(null),[changes,setChanges]=useState<Changes|null>(null),[replace,setReplace]=useState(false),[catalogPrice,setCatalogPrice]=useState(false),[selected,setSelected]=useState<number[]>([]);
 const role = useProjectRole(projectName ? Number(project) : null);
 const canEdit = role === "OWNER" || role === "EDITOR";
 const run=async(fn:()=>Promise<void>)=>{setBusy(true);setError('');setMessage('');try{await fn();}catch(e){setError(e instanceof Error?e.message:String(e));}finally{setBusy(false);}};
 const readBudget=async(id:string)=>{
  const [current,r,c,response]=await Promise.all([
    api<{projectName:string}>(`/projects/${id}`),
    api<{id:number;name:string}[]>(`/projects/${id}/rooms`),
    api<{id:number;name:string}[]>('/materials'),
    authFetch(`${API_BASE}/api/v1/projects/${id}/quotation`),
  ]);
  if(!response.ok && response.status!==404) throw new Error("No se pudo cargar el presupuesto.");
  const q:Quotation|null=response.ok?await response.json():null;
  return {current,r,c,q};
 };
 const load=async()=>{
  const {current,r,c,q}=await readBudget(project);
  setProjectName(current.projectName);setQuote(q);setRooms(r);setCatalog(c);
 };
 useEffect(() => {
   let active = true;
   setProject(requestedProject);
   setProjectName("");
   setError("");
   setMessage("");
   setQuote(null);
   setTarget(null);
   setRooms([]);
   setRoom(0);
   setLines([]);
   setImpact(null);
   setChanges(null);
   setNewElement(false);
   setSearch("");
   if (!/^\d+$/.test(requestedProject) || Number(requestedProject) < 1) {
     setBusy(false);
     return;
   }

   setBusy(true);
   void (async () => {
     try {
       const { current, r, c, q } = await readBudget(requestedProject);
       if (!active) return;
       setProjectName(current.projectName);
       setQuote(q);
       setRooms(r);
       setCatalog(c);
       if ((q?.coverageInventory ?? q?.rooms ?? []).some(group => group.elements.some(e => e.id === requestedElement))) {
         const data = await readElement(requestedElement);
         if (active) selectElement(data.element, data.materials);
       }
     } catch (error) {
       if (active) setError(error instanceof Error ? error.message : String(error));
     } finally {
       if (active) setBusy(false);
     }
   })();
   return () => { active = false; };
 }, [requestedProject, requestedElement]);
 const editLine=(l:Line)=>{setLineId(l.id);setMaterial(l.materialId);setLine({requiredQuantity:l.requiredQuantity,performancePerM2:l.performancePerM2,wastePercentage:l.wastePercentage,notes:l.notes??'',quantityMode:l.quantityMode,quantityProvenance:l.quantityProvenance,unitPriceOverride:l.unitPriceOverride,useCatalogPrice:l.unitPriceOverride==null});};
 const refreshLines=async(id:number)=>{const next=await api<Line[]>(`/construction-elements/${id}/materials`);setLines(next);setSelected([]);setChanges(null);setImpact(null);return next;};
 async function readElement(id: number) {
   const [element, materials] = await Promise.all([
     api<Element>(`/construction-elements/${id}`),
     api<Line[]>(`/construction-elements/${id}/materials`),
   ]);
   return { element, materials };
 }

 function selectElement(e: Element, materials: Line[]) {
   setTarget(e);
   setRoom(e.roomId);
   setElement({ name: e.name, elementType: e.elementType, quantity: e.quantity, calculatedArea: e.calculatedArea,
     unitMeasure: e.unitMeasure, description: e.description ?? "", templateId: e.templateId });
   setLineId(0);
   setMaterial(0);
   setNewElement(false);
   setLines(materials);
   setSelected([]);
   setImpact(null);
   setChanges(null);
 }

 const choose = async (id: number) => {
   const data = await readElement(id);
   selectElement(data.element, data.materials);
 };
 const previewDelete=async(kind:string,id:number)=>{setImpact(await api<Impact>(`/projects/${project}/operations/delete-preview`,'POST',{kind,id}));};
 const managed=!!(target?.generationKey||target?.physicalWallId||target?.horizontalSurfaceId);
 const repricing=()=>({lineIds:selected,replaceManualQuantities:replace,useCatalogPrices:catalogPrice});
 const inventory = quote?.coverageInventory ?? quote?.rooms ?? [];
 const searchKey = searchText(search);
 const visibleGroups = inventory.map(group => ({
   ...group,
   elements: group.elements.filter(e => e.id === target?.id ||
     searchText(`${group.levelName ?? ""} ${group.name} ${e.name}`).includes(searchKey)),
 })).filter(group => group.elements.length);
 const pendingCount = quote?.coverage?.items.filter(item => item.pending.length > 0).length ?? 0;

 return <section className="workspace-panel space-y-4">
 {projectName && <ProjectWorkspaceNav projectId={project} name={projectName} current="Presupuesto" />}
 <h2 className="text-3xl font-bold">Presupuesto</h2>
 {busy && <p role="status">Actualizando presupuesto…</p>}
 {error && <p role="alert" className="rounded bg-red-50 p-3 text-red-800">{error}</p>}
 {message && <p role="status" className="rounded bg-emerald-50 p-3 text-emerald-900">{message}</p>}
 {!quote && projectName && <p>La obra aún no tiene cotización. <Link className="text-brand-700 underline" to={`/quotations?projectId=${project}`}>Crear cotización</Link></p>}
 <form className="flex flex-wrap items-end gap-2" onSubmit={event => {
   event.preventDefault();
   if (requestedProject === project) void run(load);
   else setParams({ projectId: project });
 }}>
   {!projectName && <label>Proyecto ID<input required disabled={busy} className={field} type="number" min="1"
     value={project} onChange={e => setProject(e.target.value)} /></label>}
   <button disabled={busy} className="workspace-secondary">Cargar presupuesto</button>
   {!projectName && <Link className="workspace-secondary" to="/dashboard">Elegir en Proyectos</Link>}
 </form>
 {quote && <>
 <section aria-label="Resumen del presupuesto" className="rounded-lg bg-stone-50 p-3">
   <dl className="grid grid-cols-2 gap-3 text-sm sm:grid-cols-4">
     {([
       ["Materiales", quote.materialCost], ["Mano de obra", quote.laborCost],
       ["Equipo", quote.equipmentCost ?? 0], ["Total estimado", quote.totalCost],
     ] as const).map(([label, amount]) => <div className="min-w-0" key={label}>
       <dt className="text-slate-600">{label}</dt>
       <dd className="break-words font-semibold tabular-nums">{money.format(amount)}</dd>
     </div>)}
   </dl>
   <Link className="mt-2 inline-block font-medium text-brand-700 underline" to={`/quotations?projectId=${project}`}>
     {pendingCount ? `Revisar ${pendingCount} ${pendingCount === 1 ? "partida pendiente" : "partidas pendientes"}` : "Revisar cotización y cobertura"}
   </Link>
 </section>
 <fieldset disabled={busy} className="min-w-0 space-y-4">
 <legend className="sr-only">Partidas del presupuesto</legend>
 <div className="grid items-end gap-3 md:grid-cols-2">
   <label className="min-w-0 text-sm font-medium">Buscar partida
     <input className={field} type="search" value={search} onChange={e => setSearch(e.target.value)}
       placeholder="Nivel, espacio o nombre" />
   </label>
   <label className="min-w-0 text-sm font-medium">Elemento del presupuesto
     <select className={field} value={target?.id ?? ""} onChange={e => {
       if (e.target.value) void run(() => choose(Number(e.target.value)));
       else { setTarget(null); setImpact(null); setChanges(null); }
     }}>
       <option value="">Selecciona una partida</option>
       {visibleGroups.map(group => <optgroup key={group.id} label={`${group.levelName ?? "Nivel pendiente"} / ${group.name}`}>
         {group.elements.map(e => <option key={e.id} value={e.id}>{e.name}</option>)}
       </optgroup>)}
     </select>
   </label>
 </div>
 {!visibleGroups.length && <p role="status">{inventory.some(group => group.elements.length) ? "Sin coincidencias." : "Todavía no hay partidas."}</p>}
 {canEdit && <button type="button" className="workspace-secondary" onClick={() => {
   setTarget(null); setElement(blank()); setLines([]); setImpact(null); setChanges(null); setNewElement(true);
 }}>Nuevo elemento manual</button>}
 {target && <section aria-label="Partida seleccionada" className="rounded-lg border border-stone-200 p-3">
   <h3 className="font-semibold">{target.name}</h3>
   <p className="text-sm text-slate-700">{target.quantity ?? "Cantidad pendiente"} {target.unitMeasure}</p>
   {!canEdit && <ul className="mt-2 list-disc pl-5 text-sm">
     {lines.map(line => <li key={line.id}>{line.materialName} · {line.requiredQuantity} · {money.format(line.calculatedCost)}</li>)}
   </ul>}
 </section>}
 {canEdit && (target || newElement) && <>
 {managed?<p>Este componente pertenece a geometría física compartida o generada. <Link className="text-blue-700 underline" to={`/floor-plan/${project}`}>Editar dimensiones, función y vínculos en el plano</Link>. Sus materiales y aplicación pueden ajustarse aquí. La asignación común se mantiene una sola vez.</p>:<form className="space-y-2 rounded border bg-white p-3" onSubmit={e=>{e.preventDefault();void run(async()=>{const saved=await api<Element>(target?`/construction-elements/${target.id}`:`/rooms/${room}/construction-elements`,target?'PUT':'POST',element);await load();await choose(saved.id);setMessage('Elemento guardado; se revisará la cobertura y los resultados estructurales dependientes.');});}}>
 <label>Habitación<select required className={field} value={room||''} disabled={!!target} onChange={e=>setRoom(Number(e.target.value))}><option value="">Selecciona</option>{rooms.map(r=><option key={r.id} value={r.id}>{r.name}</option>)}</select></label>
 <div className="grid gap-2 md:grid-cols-3"><label>Nombre de elemento<input required className={field} value={element.name} onChange={e=>setElement({...element,name:e.target.value})}/></label><label>Tipo<select className={field} value={element.elementType} onChange={e=>setElement({...element,elementType:e.target.value})}>{['OTHER','COLUMN','DOOR','WINDOW','STAIRS'].map(t=><option key={t}>{t}</option>)}</select></label>
 <label>Cantidad del elemento<input required className={field} type="number" min="0.0001" step="0.0001" value={element.quantity??''} onChange={e=>setElement({...element,quantity:Number(e.target.value)})}/></label>
 <label>Unidad del elemento<select className={field} value={element.unitMeasure} onChange={e=>setElement({...element,unitMeasure:e.target.value})}>{['UNIT','PIECE','M2','M3','KG','BAG','TON','LITER'].map(u=><option key={u}>{u}</option>)}</select></label>
 <label>Área medida (si corresponde)<input className={field} type="number" min="0.0001" step="0.0001" value={element.calculatedArea??''} onChange={e=>setElement({...element,calculatedArea:e.target.value?Number(e.target.value):null})}/></label></div>
 <label>Descripción / procedencia<textarea className={field} value={element.description} onChange={e=>setElement({...element,description:e.target.value})}/></label><button className="workspace-primary">Guardar elemento</button>
 </form>}
 {target&&<>
 <div className="flex flex-wrap gap-3"><Link className="text-blue-700 underline" to="/recipes">Editar aplicación, mano de obra y equipo en Recetas</Link><button onClick={()=>void run(()=>previewDelete('RECIPE',target.id))}>Revisar retiro de receta</button><button onClick={()=>void run(()=>previewDelete(target.physicalWallId?'WALL':target.horizontalSurfaceId?'SURFACE':'ELEMENT',target.physicalWallId??target.horizontalSurfaceId??target.id))}>Revisar eliminación del elemento físico completo</button></div>
 <h3 className="font-semibold">Materiales del elemento</h3>
 {lines.map(l=><div key={l.id} className="flex flex-wrap gap-3 border-b p-2"><label><input type="checkbox" checked={selected.includes(l.id)} onChange={e=>{setSelected(e.target.checked?[...selected,l.id]:selected.filter(id=>id!==l.id));setChanges(null);}}/> {l.materialName}: {l.requiredQuantity} · {l.quantityMode} · ${l.calculatedCost.toFixed(2)} · {l.quantityProvenance}</label><button className="workspace-secondary" onClick={()=>{editLine(l);}}>Editar material</button><button className="workspace-secondary" onClick={()=>void run(()=>previewDelete('MATERIAL',l.id))}>Revisar retiro de material</button></div>)}
 <form className="space-y-2 rounded border bg-white p-3" onSubmit={e=>{e.preventDefault();void run(async()=>{await api(lineId?`/element-materials/${lineId}`:`/construction-elements/${target.id}/materials/${material}`,lineId?'PUT':'POST',line);await refreshLines(target.id);await load();setMessage('Partida guardada con origen y ajuste explícitos.');});}}>
 <label>Material de catálogo<select required disabled={!!lineId} className={field} value={material||''} onChange={e=>setMaterial(Number(e.target.value))}><option value="">Selecciona</option>{catalog.map(c=><option key={c.id} value={c.id}>{c.name}</option>)}</select></label>
 <div className="grid gap-2 md:grid-cols-3"><label>Origen de cantidad<select className={field} value={line.quantityMode} onChange={e=>setLine({...line,quantityMode:e.target.value})}><option value="MANUAL">Manual, conservar al recalcular</option><option value="AUTO">Área por consumo por m²</option></select></label>
 <label>Cantidad base del material<input required className={field} type="number" step="0.0001" min="0.0001" value={line.requiredQuantity} onChange={e=>setLine({...line,requiredQuantity:Number(e.target.value)})}/></label>
 <label>Consumo por m² (solo si existe regla)<input className={field} type="number" step="0.0001" min="0.0001" value={line.performancePerM2??''} onChange={e=>setLine({...line,performancePerM2:e.target.value?Number(e.target.value):null})}/></label>
 <label>Merma %<input className={field} type="number" step="0.01" min="0" value={line.wastePercentage} onChange={e=>setLine({...line,wastePercentage:Number(e.target.value)})}/></label></div>
 <label>Procedencia de cantidad<input required={line.quantityMode==='MANUAL'} maxLength={500} className={field} value={line.quantityProvenance??''} onChange={e=>setLine({...line,quantityProvenance:e.target.value})}/></label>
 <label><input type="checkbox" checked={line.useCatalogPrice} onChange={e=>setLine({...line,useCatalogPrice:e.target.checked})}/> Usar precio del catálogo al guardar</label>
 {!line.useCatalogPrice&&<label>Precio unitario ajustado<input required className={field} type="number" min="0" step="0.01" value={line.unitPriceOverride??''} onChange={e=>setLine({...line,unitPriceOverride:e.target.value?Number(e.target.value):null})}/></label>}
 <button className="workspace-primary">Guardar material</button><button type="button" className="workspace-secondary ml-2" onClick={()=>{setLineId(0);setMaterial(0);}}>Nueva asignación</button>
 </form>
 <div className="space-y-2 rounded border border-stone-200 p-3"><h3 className="font-semibold">Regenerar partidas seleccionadas</h3><label className="block"><input type="checkbox" checked={replace} onChange={e=>{setReplace(e.target.checked);setChanges(null);}}/> Reemplazar cantidades manuales seleccionadas por su regla automática</label><label className="block"><input type="checkbox" checked={catalogPrice} onChange={e=>{setCatalogPrice(e.target.checked);setChanges(null);}}/> Reemplazar tarifas ajustadas seleccionadas por precio de catálogo</label><p>Las demás capturas y recetas ajustadas se conservan. Una regla incompatible debe resolverse antes de regenerar.</p><button className="workspace-secondary" disabled={!selected.length} onClick={()=>void run(async()=>setChanges(await api<Changes>(`/projects/${project}/operations/reprice-preview`,'POST',repricing())))}>Previsualizar regeneración</button>
 {changes&&<>{changes.warnings.map((w,i)=><p key={i}>{w}</p>)}{changes.changes.map(c=><p key={c.lineId}>{c.name}: {c.oldQuantity} → {c.newQuantity} ({c.quantityMode}); ${c.oldCost.toFixed(2)} → ${c.newCost.toFixed(2)}</p>)}<button onClick={()=>void run(async()=>{await api(`/projects/${project}/operations/reprice`,'POST',{...repricing(),token:changes.token});const refreshed=await refreshLines(target.id);if(selected.includes(lineId)){const current=refreshed.find(l=>l.id===lineId);if(current)editLine(current);}await load();setMessage('Partidas seleccionadas regeneradas.');})}>Confirmar regeneración seleccionada</button></>}
 </div></>}
 {impact&&<div className="space-y-2 rounded border border-red-300 p-3"><h3>Confirmar efectos de eliminación</h3><p>Habitaciones afectadas: {impact.rooms.join(', ')}. Componentes: {impact.elementIds.length}.</p>{impact.effects.map((e,i)=><p key={i}>{e}</p>)}<button onClick={()=>void run(async()=>{await api(`/projects/${project}/operations/delete`,'POST',{kind:impact.kind,id:impact.id,token:impact.token});setImpact(null);setTarget(null);setLines([]);await load();setMessage('Eliminación confirmada y presupuesto recalculado.');})}>Confirmar eliminación revisada</button><button onClick={()=>setImpact(null)}>Cancelar</button></div>}
 </>}
 </fieldset></>}
 </section>;
}
