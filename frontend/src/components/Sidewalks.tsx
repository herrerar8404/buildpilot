import { useEffect, useState, type PointerEvent } from "react";
import { api } from "../services/estimationService";
import type { PlanPoint } from "../utils/polygon";

type Measure = "PROJECTED_AREA" | "DEVELOPED_AREA" | "VOLUME" | "LENGTH";
type Part = { id: number | null; name: string; measure: Measure; thickness: number | null; edge: number | null;
  offset: number | null; length: number | null; sectionArea: number | null };
type Form = { name: string; levelId: number; shape: "CONTOUR" | "PATH"; scope: "PROPERTY" | "EXTERIOR"; location: string;
  points: PlanPoint[]; width: number | null; elevation: number | null;
  slope: { percent: number; direction: number | null } | null; parts: Part[] };
type Preview = { outline: PlanPoint[]; projectedArea: number; developedArea: number | null; pending: string[] };
type Saved = Form & Preview & { id: number; revision: number };
type Draft = Form & { id?: number; revision: number; confirmCurbEdges?: boolean };
const input = "block w-full min-w-0 rounded border border-stone-300 p-2";
const button = "rounded border border-stone-300 px-3 py-2 text-sm disabled:opacity-50";
const blank = (levelId: number): Draft => ({ name: "", levelId, revision: 0, shape: "CONTOUR", scope: "PROPERTY",
  location: "", points: Array.from({length: 4}, () => ({x:0,y:0})),
  width: null, elevation: null, slope: null, parts: [] });
const num = (value: string) => value === "" ? null : Number(value);
const round = (n: number) => Number(n.toFixed(4));
const outlineText = (points: PlanPoint[], project: (p: PlanPoint) => PlanPoint) =>
  points.map(project).map(({ x, y }) => `${x},${y}`).join(" ");
const detail = (value: number | null, unit: string) => value == null ? "pendiente" : `${value} ${unit}`;

export function useSidewalks(projectId: number | null, level: number | null) {
  const root = `/projects/${projectId}/sidewalks`;
  const [stored, setStored] = useState<{ project: number; items: Saved[] }>();
  const [draft, setDraft] = useState<Draft>();
  const [preview, setPreview] = useState<Preview>();
  const [pick, setPick] = useState<number | null>(null);
  const [error, setError] = useState("");
  useEffect(() => {
    setDraft(undefined); setPreview(undefined); setPick(null); setError("");
  }, [projectId,level]);
  useEffect(() => {
    if (!projectId) return;
    let current = true;
    void api<Saved[]>(root).then(items => { if (current) setStored({ project: projectId, items }); })
      .catch(e => { if (current) setError(e instanceof Error ? e.message : "No se pudieron cargar las banquetas."); });
    return () => { current = false; };
  }, [projectId,root]);
  function update(next: Draft | undefined) { setDraft(next); setPreview(undefined); }
  return { root, draft, update, preview, setPreview, pick, setPick, error, setError,
    sidewalks: stored?.project === projectId ? stored.items.filter(item => item.levelId === level) : [],
    refresh: async () => { if (projectId) setStored({ project: projectId, items: await api<Saved[]>(root) }); },
  };
}
type State = ReturnType<typeof useSidewalks>;

function curbPoints(part: Part, outline: PlanPoint[]) {
  if (part.edge == null || part.offset == null || part.length == null || !outline[part.edge-1]) return [];
  const a = outline[part.edge-1], b = outline[part.edge % outline.length];
  const dx = b.x - a.x, dy = b.y - a.y, distance = Math.hypot(dx,dy);
  if (!distance) return [];
  return [part.offset,part.offset+part.length].map(s => ({x:a.x+s*dx/distance,y:a.y+s*dy/distance}));
}

export function SidewalkLayer({ state, layout, project, canvasWidth, canvasHeight }: {
  state: State; layout: { landX: number; landY: number; scale: number }; project: (p: PlanPoint) => PlanPoint;
  canvasWidth: number; canvasHeight: number;
}) {
  function pickPoint(event: PointerEvent<SVGRectElement>) {
    const { draft,pick } = state;
    const matrix = event.currentTarget.getScreenCTM();
    if (event.button !== 0 || !draft || pick == null || !matrix) return;
    const p = new DOMPoint(event.clientX,event.clientY).matrixTransform(matrix.inverse());
    const point = { x:round((p.x-layout.landX)/layout.scale), y:round((p.y-layout.landY)/layout.scale) };
    state.update({ ...draft, points: draft.points.map((v,i)=>i===pick?point:v) });
    state.setPick(null);
  }
  return <g aria-label="Banquetas dibujadas">
    {state.sidewalks.map(item => <g key={item.id} pointerEvents="none">
      <polygon data-testid="sidewalk-outline" points={outlineText(item.outline,project)}
        fill="#0f766e" fillOpacity={0.24} stroke="#115e59" strokeWidth={2}>
        <title>{item.name} · {item.projectedArea} m² proyectados</title>
      </polygon>
      {item.parts.filter(part => part.measure==="LENGTH").map(part => <polyline key={part.id}
        points={outlineText(curbPoints(part,item.outline),project)} fill="none" stroke="#9a3412" strokeWidth={4}>
        <title>Guarnición · {part.name}</title>
      </polyline>)}
    </g>)}
    {state.pick !== null && <rect width={canvasWidth} height={canvasHeight} fill="transparent" className="cursor-crosshair"
      aria-label="Marcar vértice de banqueta" onPointerDown={pickPoint} />}
    {state.draft && <g pointerEvents="none">
      {state.preview ? <>
        <polygon points={outlineText(state.preview.outline,project)} fill="#0369a1" fillOpacity={0.22} stroke="#0369a1" strokeDasharray="6 4" />
        {state.preview.outline.map((a,i) => {
          const b = state.preview!.outline[(i+1)%state.preview!.outline.length];
          const p = project({x:(a.x+b.x)/2,y:(a.y+b.y)/2});
          return <text key={i} {...p} dy={-4} fontSize={10} textAnchor="middle" fill="#0c4a6e">{i+1}</text>;
        })}
      </> : <polyline points={outlineText(state.draft.points,project)} fill="none" stroke="#0369a1" strokeDasharray="6 4" />}
      {state.draft.points.map((p,i)=><circle key={i} cx={project(p).x} cy={project(p).y} r={3} fill="#0369a1" />)}
    </g>}
  </g>;
}

export function SidewalkPanel({ state, level, canEdit, onPick, onChanged }: {
  state: State; level: number | null; canEdit: boolean; onPick: () => void; onChanged: () => Promise<void>;
}) {
  const [busy,setBusy] = useState(false);
  const { draft,update } = state;
  const patch = (change: Partial<Draft>) => { if (draft) update({...draft,...change}); };
  function part(index: number, change: Partial<Part>) {
    if (draft) patch({parts:draft.parts.map((p,i)=>i===index?{...p,...change}:p)});
  }
  async function run(work: () => Promise<void>) {
    setBusy(true); state.setError("");
    try { await work(); }
    catch(e) { state.setError(e instanceof Error ? e.message : "No se pudo completar la operación."); }
    finally { setBusy(false); }
  }
  function save(review: boolean) {
    if (!draft) return;
    void run(async () => {
      const { name, levelId, shape, scope, location, points, width, elevation, slope, parts, revision, confirmCurbEdges } = draft;
      const payload = { name, levelId, shape, scope, location, points, width, elevation, slope, parts,
        expectedRevision:revision, confirmCurbEdges };
      if (review) {
        state.setPreview(await api<Preview>(`${state.root}/preview${draft.id ? `?id=${draft.id}` : ""}`,"POST",payload));
      } else {
        await api(draft.id ? `${state.root}/${draft.id}` : state.root,draft.id?"PUT":"POST",payload);
        update(undefined); state.setPick(null); await state.refresh(); await onChanged();
      }
    });
  }
  return <section aria-label="Banquetas y guarniciones" className="space-y-3 rounded-xl bg-white p-4">
    <div className="flex flex-wrap items-center justify-between gap-2">
      <h3 className="text-lg font-semibold">Banquetas y guarniciones</h3>
      {canEdit && level && <button type="button" className={button} disabled={busy}
        onClick={() => { state.setError(""); state.setPick(null); update(blank(level)); }}>Agregar banqueta</button>}
    </div>
    {state.error && <p role="alert" className="text-sm text-red-700">{state.error}</p>}
    {canEdit && draft && <form className="space-y-3" onSubmit={e=>{e.preventDefault();save(false);}}>
      <fieldset className="space-y-3" disabled={busy}>
        <legend className="font-semibold">{draft.id?"Editar banqueta":"Nueva banqueta"}</legend>
        <div className="grid gap-3 sm:grid-cols-3">
          <label>Nombre de banqueta<input className={input} required maxLength={65} value={draft.name} onChange={e=>patch({name:e.target.value})} /></label>
          <label>Geometría<select className={input} value={draft.shape} onChange={e=>{
            state.setPick(null);patch({shape:e.target.value as Form["shape"]});
          }}><option value="CONTOUR">Contorno explícito</option><option value="PATH">Recorrido con ancho</option></select></label>
          <label>Alcance<select className={input} value={draft.scope} onChange={e=>patch({scope:e.target.value as Form["scope"]})}>
            <option value="PROPERTY">Dentro del predio</option><option value="EXTERIOR">Obra exterior</option>
          </select></label>
          {draft.scope==="EXTERIOR" && <label>Ubicación y alcance exterior<input className={input} required maxLength={300}
            value={draft.location??""} onChange={e=>patch({location:e.target.value})}/></label>}
          {draft.shape==="PATH" && <label>Ancho (m)<input className={input} required type="number" min="0.0001" step="0.0001"
            value={draft.width??""} onChange={e=>patch({width:num(e.target.value)})}/></label>}
          <label>Elevación de referencia (m)<input className={input} type="number" step="0.0001"
            value={draft.elevation??""} onChange={e=>patch({elevation:num(e.target.value)})}/></label>
          <label>Pendiente (%)<input className={input} type="number" min="0" step="0.0001" value={draft.slope?.percent??""}
            onChange={e=>patch({slope:e.target.value===""?null:{percent:Number(e.target.value),direction:draft.slope?.direction??null}})}/></label>
          {draft.slope && draft.slope.percent>0 && <label>Rumbo descendente (° desde +X hacia +Y)
            <input className={input} type="number" min="0" max="359.99" step="0.01" required value={draft.slope.direction??""}
              onChange={e=>patch({slope:{percent:draft.slope!.percent,direction:num(e.target.value)}})}/>
          </label>}
        </div>
        <div className="space-y-2">
          {draft.points.map((point,i)=><div key={i} className="flex flex-wrap items-end gap-2">
            {(["x","y"] as const).map(axis=><label key={axis} className="w-28">{axis.toUpperCase()} punto {i+1} (m)
              <input className={input} type="number" step="0.0001" required value={point[axis]}
                onChange={e=>patch({points:draft.points.map((p,j)=>i===j?{...p,[axis]:Number(e.target.value)}:p)})}/>
            </label>)}
            <button type="button" className={button} onClick={()=>{state.setPick(i);onPick();}}>Marcar punto {i+1} en plano</button>
            <button type="button" className={button} disabled={draft.points.length<=(draft.shape==="CONTOUR"?3:2)}
              onClick={()=>{state.setPick(null);patch({points:draft.points.filter((_,j)=>j!==i)});}}>Quitar punto {i+1}</button>
          </div>)}
          <button type="button" className={button} disabled={draft.points.length>=100}
            onClick={()=>patch({points:[...draft.points,{x:0,y:0}]})}>Agregar punto</button>
          {state.pick!==null && <p role="status">Pulsa el punto {state.pick+1} en el plano.</p>}
        </div>
        {draft.parts.map((p,i)=><fieldset key={p.id??`new-${i}`} className="grid gap-2 rounded border p-3 sm:grid-cols-3">
          <legend className="font-medium">Partida {i+1}</legend>
          <label>Nombre de partida {i+1}<input className={input} required maxLength={70} value={p.name} onChange={e=>part(i,{name:e.target.value})}/></label>
          <label>Medición {i+1}<select className={input} value={p.measure} onChange={e=>part(i,{
            measure:e.target.value as Measure,edge:null,offset:null,length:null,sectionArea:null,thickness:null,
          })}>
            <option value="PROJECTED_AREA">Área proyectada (m²)</option><option value="DEVELOPED_AREA">Área desarrollada (m²)</option>
            <option value="VOLUME">Volumen por espesor (m³)</option><option value="LENGTH">Guarnición en borde (m)</option>
          </select></label>
          {(p.measure==="LENGTH" ? [
            ["edge","Borde",1], ["offset","Inicio (m)",0.0001], ["length","Longitud (m)",0.0001], ["sectionArea","Área de sección (m²)",0.000001],
          ] as const : [["thickness","Espesor (m)",0.0001]] as const).map(([field,label,step])=><label key={field}>{label} partida {i+1}
            <input className={input} type="number" min={field==="offset"?0:step} step={step}
              required={field==="edge"||field==="offset"||field==="length"} value={p[field]??""}
              onChange={e=>part(i,{[field]:num(e.target.value)})}/>
          </label>)}
          <button type="button" className={button} onClick={()=>patch({parts:draft.parts.filter((_,j)=>j!==i)})}>Quitar partida {i+1}</button>
        </fieldset>)}
        <button type="button" className={button} disabled={draft.parts.length>=50} onClick={()=>patch({parts:[...draft.parts,{
          id:null,name:"",measure:"PROJECTED_AREA",thickness:null,edge:null,offset:null,length:null,sectionArea:null,
        }]})}>Agregar capa o guarnición</button>
        {draft.id && draft.parts.some(p=>p.measure==="LENGTH") && <label className="block">
          <input type="checkbox" checked={draft.confirmCurbEdges??false} onChange={e=>patch({confirmCurbEdges:e.target.checked})} />
          {" "}Confirmo la ubicación de las guarniciones en los bordes numerados si cambia el contorno.
        </label>}
        {state.preview && <p role="status">Vista previa · {state.preview.projectedArea} m² en planta · {detail(state.preview.developedArea,"m² desarrollados")}.</p>}
        {state.preview?.pending.map(text=><p key={text} className="text-sm">{text}</p>)}
        <div className="flex flex-wrap gap-2">
          <button type="button" className={button} onClick={e=>{if(e.currentTarget.form?.reportValidity())save(true);}}>Previsualizar banqueta</button>
          <button className="rounded bg-brand-600 px-3 py-2 text-white">Guardar banqueta</button>
          <button type="button" className={button} onClick={()=>{update(undefined);state.setPick(null);}}>Cancelar banqueta</button>
        </div>
      </fieldset>
    </form>}
    {state.sidewalks.map(item=><article key={item.id} className="space-y-2 border-t border-stone-200 pt-3">
      <h4 className="font-medium">{item.name}</h4>
      <p className="text-sm">{item.projectedArea} m² en planta · {detail(item.developedArea,"m² desarrollados")}</p>
      <p className="text-sm">Sección · elevación {detail(item.elevation,"m")} · pendiente {detail(item.slope?.percent??null,"%")}
        {item.slope?.direction!=null && ` · rumbo descendente ${item.slope.direction}°`}</p>
      {item.scope==="EXTERIOR" && <p className="text-sm">Obra exterior · {item.location}</p>}
      {item.parts.length>0 && <ul className="list-disc pl-5 text-sm">{item.parts.map(p=><li key={p.id}>{p.name} · {p.measure==="LENGTH"
        ? `borde ${p.edge}, ${p.length} m` : `espesor ${detail(p.thickness,"m")}`} · partida #{p.id}</li>)}</ul>}
      {item.pending.map(p=><p className="text-sm text-amber-900" key={p}>{p}</p>)}
      {canEdit && <div className="flex gap-2">
        <button type="button" className={button} disabled={busy} onClick={()=>{state.setError("");state.setPick(null);update(item);}}>Editar {item.name}</button>
        <button type="button" className={button} disabled={busy} onClick={()=>{
          if(window.confirm(`¿Eliminar «${item.name}» y sus partidas de la cotización de trabajo?`)) void run(async()=>{
            await api(`${state.root}/${item.id}?expectedRevision=${item.revision}`,"DELETE");
            if(draft?.id===item.id)update(undefined);
            await state.refresh();await onChanged();
          });
        }}>Eliminar {item.name}</button>
      </div>}
    </article>)}
  </section>;
}
