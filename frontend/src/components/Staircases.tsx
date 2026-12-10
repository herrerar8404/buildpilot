import { useEffect, useState, type PointerEvent } from "react";
import { api } from "../services/estimationService";
import type { ProjectLevel } from "../types/floorPlan";
import type { HorizontalSurface } from "../types/horizontalSurface";
import type { PlanPoint } from "../utils/polygon";

type Direction = "EAST" | "SOUTH" | "WEST" | "NORTH";
type Flight = { x: number; y: number; direction: Direction; risers: number | null; going: number | null; arrivalReplacesTread: boolean };
type Landing = { x: number; y: number; width: number | null; depth: number | null; sharedSurfaceId: number | null };
const works = {
  STRUCTURE:"Estructura",TREADS:"Peldaños por pieza",LANDINGS:"Descansos independientes",TREAD_FINISH:"Acabado de huellas",
  RISER_FINISH:"Acabado de contrahuellas",SOFFIT:"Acabado inferior",HANDRAIL:"Pasamanos inclinado",
};
type Work = keyof typeof works;
type Part = { id: number | null; work: Work; name: string };
type Draft = {
  name:string; fromLevelId:number; toLevelId:number|null; fromElevation:number|null; toElevation:number|null; width:number|null;
  expectedRiser:number|null; clearance:number|null; position:"INTERIOR"|"EXTERIOR"; flights:Flight[]; landings:Landing[];
  holeIds:number[]; solution:"UNDEFINED"|"INCLINED_SLAB"|"PREFABRICATED"; slabThickness:number|null; parts:Part[];
  expectedRevision:number;
};
type Run = { contour:PlanPoint[]; treads:PlanPoint[][]; start:PlanPoint; end:PlanPoint; base:number; top:number;
  goingLength:number; inclinedLength:number; risers:number; treadCount:number };
type Model = { rise:number; riserHeight:number; risers:number; treadCount:number; flights:Run[];
  landings:{ contour:PlanPoint[]; elevation:number; sharedSurfaceId:number|null }[] };
type Review = { geometry:Model; pending:string[] };
type Saved = Review & { id:number; revision:number; input:Draft };
const button="rounded border border-stone-300 px-3 py-2 text-sm disabled:opacity-50";
const field="block w-full min-w-0 rounded border border-stone-300 p-2";
const num=(value:string)=>value===""?null:Number(value);
const round=(n:number)=>Number(n.toFixed(4));
const flight=():Flight=>({x:0,y:0,direction:"EAST",risers:null,going:null,arrivalReplacesTread:true});
const landing=():Landing=>({x:0,y:0,width:null,depth:null,sharedSurfaceId:null});
const points=(value:PlanPoint[],map:(p:PlanPoint)=>PlanPoint)=>value.map(map).map(p=>`${p.x},${p.y}`).join(" ");

export function useStairs(projectId:number|null, levelId:number|null) {
  const root=`/projects/${projectId}/stairs`;
  const [items,setItems]=useState<{project:number;data:Saved[]}>();
  const [draft,setDraft]=useState<Draft>();
  const [editId,setEditId]=useState<number>();
  const [preview,setPreview]=useState<Review>();
  const [pick,setPick]=useState<number|null>(null);
  const [error,setError]=useState("");
  useEffect(()=>{
    setDraft(undefined);setEditId(undefined);setPreview(undefined);setPick(null);setError("");
  },[projectId,levelId]);
  useEffect(()=>{
    if(!projectId)return;
    let current=true;
    void api<Saved[]>(root).then(data=>{if(current)setItems({project:projectId,data});})
      .catch(e=>{if(current)setError(e instanceof Error?e.message:"No se pudieron cargar las escaleras.");});
    return ()=>{current=false;};
  },[projectId,root]);
  function update(next:Draft|undefined){setDraft(next);setPreview(undefined);}
  return {root,draft,update,editId,setEditId,preview,setPreview,pick,setPick,error,setError,
    stairs:(items?.project===projectId?items.data:[]).filter(item=>item.input.fromLevelId===levelId||item.input.toLevelId===levelId),
    reload:async()=>{if(projectId)setItems({project:projectId,data:await api<Saved[]>(root)});}};
}
type State=ReturnType<typeof useStairs>;

export function StairsLayer({state,map,layout,canvasWidth,canvasHeight}:{
  state:State;map:(p:PlanPoint)=>PlanPoint;layout:{landX:number;landY:number;scale:number};canvasWidth:number;canvasHeight:number;
}) {
  function mark(event:PointerEvent<SVGRectElement>){
    const matrix=event.currentTarget.getScreenCTM(), {draft,pick}=state;
    if(event.button!==0||!matrix||!draft||pick==null)return;
    const p=new DOMPoint(event.clientX,event.clientY).matrixTransform(matrix.inverse());
    state.update({...draft,flights:draft.flights.map((r,i)=>i===pick?{...r,
      x:round((p.x-layout.landX)/layout.scale),y:round((p.y-layout.landY)/layout.scale)}:r)});
    state.setPick(null);
  }
  const items=state.stairs.map(s=>({id:s.id,name:s.input.name,geometry:s.geometry,preview:false}));
  if(state.preview)items.push({id:-1,name:"Vista previa de escalera",geometry:state.preview.geometry,preview:true});
  return <g aria-label="Escaleras dibujadas">
    <defs><marker id="stair-arrow" markerWidth="5" markerHeight="5" refX="4" refY="2.5" orient="auto">
      <path d="M0 0L5 2.5L0 5Z" fill="#3730a3"/>
    </marker></defs>
    {items.map(item=><g key={item.id} pointerEvents="none">
      {item.geometry.flights.map((f,i)=><g key={i} data-testid={item.preview?"stair-preview":"stair-flight"}>
        <polygon points={points(f.contour,map)} fill="#c7d2fe" fillOpacity={0.68} stroke="#3730a3" strokeWidth={1.6}/>
        {f.treads.map((line,j)=><polyline key={j} points={points(line,map)} stroke="#4338ca" strokeOpacity={0.65}/>)}
        <polyline points={points([f.start,f.end],map)} stroke="#3730a3" strokeWidth={2} markerEnd="url(#stair-arrow)"/>
        <title>{item.name} · Tramo {i+1} · asciende de {f.base.toFixed(3)} a {f.top.toFixed(3)} m</title>
      </g>)}
      {item.geometry.landings.map((p,i)=><polygon key={i} data-testid="stair-landing" points={points(p.contour,map)}
        fill="#e0e7ff" fillOpacity={0.75} stroke="#3730a3" strokeDasharray="4 3"><title>Descanso a {p.elevation.toFixed(3)} m</title></polygon>)}
    </g>)}
    {state.pick!==null&&<rect width={canvasWidth} height={canvasHeight} fill="transparent" className="cursor-crosshair"
      aria-label="Marcar arranque de escalera" onPointerDown={mark}/>}
  </g>;
}

function Section({geometry}:{geometry:Model}) {
  const total=geometry.flights.reduce((n,f)=>n+f.goingLength,0);
  let offset=28;
  const from=geometry.flights[0].base;
  const scale=368/total;
  const y=(z:number)=>99-(z-from)*70/geometry.rise;
  return <figure className="max-w-xl">
    <svg viewBox="0 0 460 128" className="w-full" role="img" aria-label="Sección longitudinal desplegada">
      {geometry.flights.map((run,index)=>{
        const size=run.goingLength*scale;
        const start=offset;offset+=size;
        const going=size/run.treadCount, lift=(run.top-run.base)/run.risers;
        let d=`M ${start} ${y(run.base)}`;
        for(let step=0;step<run.treadCount;step++)d+=` V ${y(run.base+(step+1)*lift)} H ${start+(step+1)*going}`;
        d+=` V ${y(run.top)}`;
        return <g key={index}>
          <path d={d} fill="none" stroke="#3730a3" strokeWidth={2}/>
          <text x={start+size/2} y={117} textAnchor="middle" fontSize={11}>Tramo {index+1} · {run.goingLength} m</text>
          <text x={start+size+3} y={y(run.top)-3} fontSize={9}>{round(run.top)} m</text>
        </g>;
      })}
      <text x={5} y={108} fontSize={10}>{from} m</text>
    </svg>
    <figcaption className="text-sm">Desnivel {geometry.rise} m · {geometry.risers} contrahuellas de {Number(geometry.riserHeight.toFixed(6))} m · {geometry.treadCount} huellas.</figcaption>
    {geometry.landings.map((pad,i)=><p key={i} className="text-sm">
      Descanso {i+1} · cota {round(pad.elevation)} m · {round(pad.contour[1].x-pad.contour[0].x)} × {round(pad.contour[3].y-pad.contour[0].y)} m
      {pad.sharedSurfaceId!=null?" · losa compartida":""}
    </p>)}
  </figure>;
}

export function StairPanel({state,levelId,levels,surfaces,canEdit,onPick,onChanged}:{
  state:State;levelId:number|null;levels:ProjectLevel[];surfaces:HorizontalSurface[];canEdit:boolean;
  onPick:()=>void;onChanged:()=>Promise<void>;
}) {
  const [busy,setBusy]=useState(false);
  const {draft,update}=state;
  const patch=(change:Partial<Draft>)=>{if(draft)update({...draft,...change});};
  const setFlight=(index:number,change:Partial<Flight>)=>{if(draft)patch({flights:draft.flights.map((f,i)=>i===index?{...f,...change}:f)});};
  const setLanding=(index:number,change:Partial<Landing>)=>{if(draft)patch({landings:draft.landings.map((f,i)=>i===index?{...f,...change}:f)});};
  async function run(action:()=>Promise<void>){
    setBusy(true);state.setError("");
    try{await action();}catch(e){state.setError(e instanceof Error?e.message:"No se pudo completar la operación.");}finally{setBusy(false);}
  }
  function open(){
    if(!levelId)return;
    const from=levels.find(p=>p.id===levelId);
    const to=levels.find(p=>p.elevation!=null&&from?.elevation!=null&&p.elevation>from.elevation);
    state.setError("");state.setPick(null);state.setEditId(undefined);
    update({name:"",fromLevelId:levelId,toLevelId:to?.id??null,fromElevation:from?.elevation??null,toElevation:to?.elevation??null,
      width:null,expectedRiser:null,clearance:null,position:"INTERIOR",flights:[flight()],landings:[],holeIds:[],
      solution:"UNDEFINED",slabThickness:null,parts:[],expectedRevision:0});
  }
  function save(review:boolean){
    if(!draft)return;
    void run(async()=>{
      if(review)state.setPreview(await api<Review>(`${state.root}/preview${state.editId?`?id=${state.editId}`:""}`,"POST",draft));
      else{
        await api(state.editId?`${state.root}/${state.editId}`:state.root,state.editId?"PUT":"POST",draft);
        update(undefined);state.setPick(null);await state.reload();await onChanged();
      }
    });
  }
  return <section aria-label="Escaleras entre niveles" className="space-y-3 rounded-xl bg-white p-4">
    <div className="flex flex-wrap items-center justify-between gap-2"><h3 className="text-lg font-semibold">Escaleras entre niveles</h3>
      {canEdit&&<button type="button" className={button} disabled={busy||!levelId} onClick={open}>Agregar escalera</button>}</div>
    {state.error&&<p role="alert" className="text-red-700">{state.error}</p>}
    {draft&&canEdit&&<form onSubmit={e=>{e.preventDefault();save(false);}}>
      <fieldset disabled={busy} className="space-y-3">
        <legend className="font-medium">{state.editId?"Editar escalera":"Nueva escalera"}</legend>
        <div className="grid gap-3 sm:grid-cols-3">
          <label>Nombre de escalera<input className={field} required maxLength={80} value={draft.name} onChange={e=>patch({name:e.target.value})}/></label>
          <label>Ubicación<select className={field} value={draft.position} onChange={e=>patch({position:e.target.value as Draft["position"]})}>
            <option value="INTERIOR">Interior</option><option value="EXTERIOR">Exterior</option></select></label>
          <label>Planta responsable<select className={field} value={draft.fromLevelId} disabled={state.editId!=null} onChange={e=>{
            const id=Number(e.target.value);patch({fromLevelId:id,fromElevation:levels.find(p=>p.id===id)?.elevation??null});
          }}>{levels.map(p=><option key={p.id} value={p.id}>{p.name}</option>)}</select></label>
          <label>Planta de llegada<select className={field} value={draft.toLevelId??""} onChange={e=>{
            const id=num(e.target.value);patch({toLevelId:id,toElevation:levels.find(p=>p.id===id)?.elevation??null});
          }}><option value="">Llegada a cota libre</option>{levels.filter(p=>p.id!==draft.fromLevelId).map(p=><option key={p.id} value={p.id}>{p.name}</option>)}</select></label>
          {([["fromElevation","Elevación de arranque (m)",true],["toElevation","Elevación de llegada (m)",true],
            ["width","Ancho de escalera (m)",true],["expectedRiser","Contrahuella prevista (m)",false],["clearance","Altura libre a comprobar (m)",false]] as const)
            .map(([key,label,required])=><label key={key}>{label}<input className={field} type="number" step={key==="expectedRiser"?"0.000001":"0.0001"}
              required={required} value={draft[key]??""} onChange={e=>patch({[key]:num(e.target.value)})}/></label>)}
        </div>
        <div className="grid gap-2 md:grid-cols-2">
          {draft.flights.map((f,index)=><fieldset key={index} className="grid gap-2 rounded border p-3 sm:grid-cols-2">
            <legend className="font-medium">Tramo {index+1}</legend>
            <label>X arranque {index+1} (m)<input className={field} type="number" step="0.0001" required value={f.x}
              onChange={e=>setFlight(index,{x:Number(e.target.value)})}/></label>
            <label>Y arranque {index+1} (m)<input className={field} type="number" step="0.0001" required value={f.y}
              onChange={e=>setFlight(index,{y:Number(e.target.value)})}/></label>
            <label>Sentido de ascenso {index+1}<select className={field} value={f.direction} onChange={e=>setFlight(index,{direction:e.target.value as Direction})}>
              <option value="EAST">+X</option><option value="SOUTH">+Y</option><option value="WEST">−X</option><option value="NORTH">−Y</option>
            </select></label>
            <label>Contrahuellas tramo {index+1}<input className={field} type="number" min="2" max="80" step="1" required value={f.risers??""}
              onChange={e=>setFlight(index,{risers:num(e.target.value)})}/></label>
            <label>Huella tramo {index+1} (m)<input className={field} type="number" min="0.0001" step="0.0001" required value={f.going??""}
              onChange={e=>setFlight(index,{going:num(e.target.value)})}/></label>
            <label><input type="checkbox" checked={f.arrivalReplacesTread} onChange={e=>setFlight(index,{arrivalReplacesTread:e.target.checked})}/>
              {" "}La llegada sustituye la última huella</label>
            <button type="button" className={button} onClick={()=>{state.setPick(index);onPick();}}>Marcar arranque {index+1}</button>
          </fieldset>)}
          {draft.landings.map((p,index)=><fieldset key={index} className="grid gap-2 rounded border p-3 sm:grid-cols-2">
            <legend className="font-medium">Descanso {index+1}</legend>
            {([["x","X"],["y","Y"],["width","Ancho"],["depth","Fondo"]] as const).map(([key,label])=><label key={key}>
              {label} descanso {index+1} (m)<input className={field} type="number" step="0.0001" required value={p[key]??""}
                onChange={e=>setLanding(index,{[key]:num(e.target.value)})}/></label>)}
            <label>Losa compartida del descanso {index+1}<select className={field} value={p.sharedSurfaceId??""}
              onChange={e=>setLanding(index,{sharedSurfaceId:num(e.target.value)})}>
              <option value="">Descanso independiente</option>{surfaces.map(s=><option key={s.id} value={s.id}>{s.name}</option>)}
            </select></label>
          </fieldset>)}
        </div>
        {state.pick!==null&&<p role="status">Pulsa en el centro del arranque del tramo {state.pick+1}.</p>}
        <div className="flex flex-wrap gap-2">
          <button type="button" className={button} disabled={draft.flights.length>=6}
            onClick={()=>patch({flights:[...draft.flights,flight()],landings:[...draft.landings,landing()]})}>Agregar tramo con descanso</button>
          {draft.flights.length>1&&<button type="button" className={button} onClick={()=>{
            state.setPick(null);patch({flights:draft.flights.slice(0,-1),landings:draft.landings.slice(0,-1)});
          }}>Quitar último tramo</button>}
        </div>
        {surfaces.some(x=>x.holes.length>0)&&<fieldset className="space-y-1">
          <legend>Huecos de losa existentes</legend>
          {surfaces.flatMap(s=>s.holes.filter(h=>h.id!=null).map(h=><label className="block" key={h.id}>
            <input type="checkbox" checked={draft.holeIds.includes(h.id!)} onChange={e=>patch({
              holeIds:e.target.checked?[...draft.holeIds,h.id!]:draft.holeIds.filter(id=>id!==h.id),
            })}/> {s.name} · {h.name}
          </label>))}
        </fieldset>}
        <div className="grid gap-3 sm:grid-cols-2">
          <label>Solución constructiva<select className={field} value={draft.solution} onChange={e=>patch({solution:e.target.value as Draft["solution"]})}>
            <option value="UNDEFINED">Pendiente</option><option value="INCLINED_SLAB">Losa inclinada con peldaños</option>
            <option value="PREFABRICATED">Prefabricada</option></select></label>
          {draft.solution==="INCLINED_SLAB"&&<label>Espesor de losa inclinada (m)<input className={field} type="number" min="0.0001" step="0.0001"
            value={draft.slabThickness??""} onChange={e=>patch({slabThickness:num(e.target.value)})}/></label>}
        </div>
        <fieldset className="space-y-1"><legend>Partidas de presupuesto</legend>
          {(Object.keys(works) as Work[]).map(work=><label key={work} className="block">
            <input type="checkbox" checked={draft.parts.some(p=>p.work===work)} onChange={e=>patch({
              parts:e.target.checked?[...draft.parts,{work,id:null,name:works[work]}]:draft.parts.filter(p=>p.work!==work),
            })}/> {works[work]}
          </label>)}
        </fieldset>
        {state.preview&&<><Section geometry={state.preview.geometry}/>{state.preview.pending.map(p=><p className="text-sm" key={p}>{p}</p>)}</>}
        <div className="flex flex-wrap gap-2">
          <button type="button" className={button} onClick={e=>{if(e.currentTarget.form?.reportValidity())save(true);}}>Previsualizar escalera</button>
          <button className="rounded bg-brand-600 px-3 py-2 text-white">Guardar escalera</button>
          <button type="button" className={button} onClick={()=>{state.setPick(null);update(undefined);}}>Cancelar escalera</button>
        </div>
      </fieldset>
    </form>}
    {state.stairs.map(item=><article key={item.id} className="space-y-2 border-t border-stone-200 pt-3">
      <h4 className="font-semibold">{item.input.name}</h4>
      <Section geometry={item.geometry}/>
      {item.input.parts.length>0&&<p className="text-sm">Partidas · {item.input.parts.map(p=>`${p.name} #${p.id}`).join(" · ")}</p>}
      {item.pending.map(p=><p key={p} className="text-sm text-amber-900">{p}</p>)}
      {canEdit&&<div className="flex gap-2">
        <button type="button" className={button} disabled={busy} onClick={()=>{
          state.setEditId(item.id);state.setError("");state.setPick(null);update({...item.input,expectedRevision:item.revision});
        }}>Editar {item.input.name}</button>
        <button type="button" className={button} disabled={busy} onClick={()=>{
          if(window.confirm(`¿Eliminar «${item.input.name}» y sus partidas de trabajo?`))void run(async()=>{
            await api(`${state.root}/${item.id}?expectedRevision=${item.revision}`,"DELETE");
            if(state.editId===item.id)update(undefined);
            await state.reload();await onChanged();
          });
        }}>Eliminar {item.input.name}</button>
      </div>}
    </article>)}
  </section>;
}
