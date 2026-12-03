import { ContourEditor } from "./ContourEditor";
import { invalidPolygon, polygonBounds, rectanglePoints, type PlanPoint } from "../utils/polygon";
import { useEffect, useState } from "react";
import { api, type Template } from "../services/estimationService";
import type { FloorPlanRoom, ProjectLevel } from "../types/floorPlan";
import type { HorizontalSurface, SurfaceBox, SurfaceKind, SurfaceFace, SurfaceHole, SurfaceAttachment } from "../types/horizontalSurface";
import type { Material } from "../types/material";
import { SurfaceMaterials } from "./SurfaceMaterials";

type Draft = SurfaceBox & { contour: PlanPoint[]; polygonal: boolean; name: string; kind: SurfaceKind; elevation: number | null; thickness: number | null; holes: SurfaceHole[]; attachments: SurfaceAttachment[] };
type Props = { projectId: number; rooms: FloorPlanRoom[]; levels: ProjectLevel[]; surfaces: HorizontalSurface[]; selectedRoom: FloorPlanRoom | null; onChanged: () => Promise<void> };
const input = "block w-full rounded border border-slate-300 p-2 text-sm";
const button = "rounded border border-slate-300 px-3 py-2 text-sm disabled:opacity-50";
const kinds = { FLOOR: "Piso", ROOF: "Cubierta", INTERFLOOR: "Entrepiso" };
const fields = [["x", "X"], ["y", "Y"], ["width", "Ancho"], ["length", "Largo"]] as const;
function box(room?: FloorPlanRoom): SurfaceBox {
  return { x: room?.positionX ?? 0, y: room?.positionY ?? 0, width: room?.width ?? 0, length: room?.length ?? 0 };
}
function roomContour(room?: FloorPlanRoom): PlanPoint[] { return room?.shapeType === "IRREGULAR" ? (room.contour ?? []).map(point => ({ x: point.x + (room.positionX ?? 0), y: point.y + (room.positionY ?? 0) })) : []; }
function measuredBox(value: SurfaceBox): SurfaceBox { return { x: value.x, y: value.y, width: value.width, length: value.length }; }

export function HorizontalSurfacesPanel({ projectId, rooms, levels, surfaces, selectedRoom, onChanged }: Props) {
  const [materials, setMaterials] = useState<Material[]>([]);
  const [templates, setTemplates] = useState<Template[]>([]);
  const [draft, setDraft] = useState<Draft | null>(null);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [busy, setBusy] = useState(true);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const physicalRooms = rooms.filter(room => room.geometryMode === "PHYSICAL_WALLS");
  const preferred = selectedRoom?.geometryMode === "PHYSICAL_WALLS" ? selectedRoom : physicalRooms[0];
  useEffect(() => {
    let active = true; setDraft(null); setBusy(true); setError("");
    Promise.all([api<Material[]>("/materials"), api<Template[]>("/construction-templates")])
      .then(([m, t]) => { if (active) { setMaterials(m); setTemplates(t); } })
      .catch(e => { if (active) setError(e.message); }).finally(() => { if (active) setBusy(false); });
    return () => { active = false; };
  }, [projectId]);
  function edit(surface?: HorizontalSurface) {
    setError(""); setMessage(""); setEditingId(surface?.id ?? null);
    setDraft(surface ? { ...surface, contour: surface.contour ?? [], polygonal: !!surface.contour?.length, holes: surface.holes.map(h => ({ ...h })), attachments: surface.attachments.map(a => ({ ...a, contour: a.contour ?? [], polygonal: !!a.contour?.length })) } : {
      name: "Piso", kind: "FLOOR", ...box(preferred), contour: roomContour(preferred), polygonal: !!roomContour(preferred).length, elevation: levels.find(level => level.id === preferred?.levelId)?.elevation ?? null,
      thickness: null, holes: [], attachments: preferred ? [{ ...box(preferred), roomId: preferred.id, face: "TOP", contour: roomContour(preferred), polygonal: !!roomContour(preferred).length }] : [],
    });
  }
  async function mutate(action: () => Promise<unknown>, feedback: string) {
    setBusy(true); setError(""); setMessage("");
    try { await action(); await onChanged(); setDraft(null); setMessage(feedback); }
    catch (e) { setError(e instanceof Error ? e.message : "No se pudo guardar la superficie"); }
    finally { setBusy(false); }
  }
  function save() {
    if (!draft) return;
    if ((draft.polygonal && invalidPolygon(draft.contour)) || draft.attachments.some(a => a.polygonal && invalidPolygon(a.contour ?? []))) { setError("Revisa los contornos de superficie y acabados antes de guardar."); return; }
    const existing = surfaces.find(surface => surface.id === editingId);
    const removed = existing?.attachments.some(a => !draft.attachments.some(current => current.id === a.id));
    if (removed && !window.confirm("Se quitarán las relaciones eliminadas y sus acabados. El cuerpo se conserva si quedan habitaciones y su responsable se reasigna cuando corresponda. ¿Continuar?")) return;
    const request = { name: draft.name, kind: draft.kind, contour: draft.polygonal ? draft.contour : [], ...measuredBox(draft), elevation: draft.elevation, thickness: draft.thickness,
      holes: draft.holes.map(h => ({ id: h.id, name: h.name, ...measuredBox(h) })),
      attachments: draft.attachments.map(a => ({ id: a.id, roomId: a.roomId, face: a.face, ...measuredBox(a), contour: a.polygonal ? a.contour : [] })),
    };
    void mutate(() => api(`/projects/${projectId}/surfaces${editingId == null ? "" : `/${editingId}?deleteMaterials=${!!removed}`}`, editingId == null ? "POST" : "PUT", request), "Superficie, huecos y cantidades guardados.");
  }
  function patchAttachment(index: number, change: Partial<SurfaceAttachment>) {
    setDraft(previous => previous && ({ ...previous, attachments: previous.attachments.map((a, i) => i === index ? { ...a, ...change } : a) }));
  }
  return <section aria-label="Pisos, cubiertas y entrepisos" className="space-y-4 rounded-xl bg-white p-4 shadow-sm ring-1 ring-slate-200">
    <h3 className="text-lg font-semibold">Pisos, cubiertas y entrepisos</h3>
    <p className="text-sm text-slate-600">Crea cada cuerpo físico una sola vez y vincula sus áreas de piso/plafón. No se generan al crear habitaciones. La cota superior es absoluta respecto al cero del proyecto; la inferior es cota superior menos espesor. Piso: elevación de planta. Plafón: elevación de planta más altura de habitación. Completa las cotas desconocidas antes de vincular.</p>
    <p className="text-sm text-slate-600">Los huecos se descuentan del cuerpo y de cada acabado que intersectan. Las recetas conservan consumo por m² neto; el volumen es informativo. Esto no dimensiona ni revisa la estructura.</p>
    <button type="button" className={button} disabled={busy || !physicalRooms.length} onClick={() => edit()}>Agregar superficie física</button>
    {!physicalRooms.length && <p>Primero define una habitación física. Las estimaciones anteriores no se convierten automáticamente.</p>}
    {draft && <form className="space-y-3 rounded border p-3" onSubmit={event => { event.preventDefault(); save(); }}>
      <fieldset disabled={busy} className="space-y-3">
        <legend className="font-semibold">{editingId == null ? "Nueva superficie" : "Editar superficie"}</legend>
        <label>Nombre de superficie<input className={input} required maxLength={100} value={draft.name} onChange={e => setDraft({ ...draft, name: e.target.value })} /></label>
        <label>Tipo de superficie<select className={input} value={draft.kind} onChange={e => setDraft({ ...draft, kind: e.target.value as SurfaceKind })}>{Object.entries(kinds).map(([key, label]) => <option key={key} value={key}>{label}</option>)}</select></label>
        <div className="grid gap-3 sm:grid-cols-3">
          {fields.map(([key, label]) => <label key={key}>{label} de superficie (m)<input className={input} required type="number" min={key === "x" || key === "y" ? "0" : "0.01"} step="0.01" readOnly={draft.polygonal} value={draft[key]} onChange={e => setDraft({ ...draft, [key]: Number(e.target.value) })} /></label>)}
          <label>Cota superior de superficie (m)<input className={input} required type="number" step="0.01" value={draft.elevation ?? ""} onChange={e => setDraft({ ...draft, elevation: e.target.value === "" ? null : Number(e.target.value) })} /></label>
          <label>Espesor de superficie (m)<input className={input} required type="number" min="0.01" step="0.01" value={draft.thickness ?? ""} onChange={e => setDraft({ ...draft, thickness: e.target.value === "" ? null : Number(e.target.value) })} /></label>
        </div>
        <label className="flex items-center gap-2"><input type="checkbox" checked={draft.polygonal} onChange={e => setDraft({ ...draft, polygonal: e.target.checked, contour: e.target.checked ? rectanglePoints(draft) : [] })} />Contorno poligonal de superficie</label>
        {draft.polygonal && <ContourEditor label="de superficie" points={draft.contour} onChange={points => setDraft({ ...draft, contour: points, ...polygonBounds(points) })} />}
        <h4 className="font-semibold">Relaciones y límites de acabados</h4>
        <p className="text-sm">Coordenadas globales del área de cada acabado. La primera habitación será responsable inicial del cuerpo completo. En una misma cara las áreas no pueden solaparse; pueden ocupar solo parte de la losa.</p>
        {draft.attachments.map((a, index) => <div key={a.id ?? `new-${index}`} className="grid gap-2 rounded border p-2 sm:grid-cols-3">
          <label>Habitación relación {index + 1}<select className={input} required disabled={a.id != null} value={a.roomId} onChange={e => { const room = physicalRooms.find(room => room.id === Number(e.target.value)); if (room) patchAttachment(index, { roomId: room.id, ...box(room), contour: roomContour(room), polygonal: !!roomContour(room).length }); }}>
            {physicalRooms.map(room => <option key={room.id} value={room.id}>{room.levelName} / {room.name}</option>)}
          </select></label>
          <label>Cara relación {index + 1}<select className={input} disabled={a.id != null} value={a.face} onChange={e => patchAttachment(index, { face: e.target.value as SurfaceFace })}><option value="TOP">Piso superior</option><option value="BOTTOM">Plafón inferior</option></select></label>
          {fields.map(([key, label]) => <label key={key}>{label} relación {index + 1} (m)<input className={input} required type="number" min={key === "x" || key === "y" ? "0" : "0.01"} step="0.01" readOnly={a.polygonal} value={a[key]} onChange={e => patchAttachment(index, { [key]: Number(e.target.value) })} /></label>)}
          <label className="flex items-center gap-2"><input type="checkbox" checked={a.polygonal ?? false} onChange={e => patchAttachment(index, { polygonal: e.target.checked, contour: e.target.checked ? rectanglePoints(a) : [] })} />Contorno poligonal relación {index + 1}</label>
          {a.polygonal && <div className="sm:col-span-3"><ContourEditor label={`de relación ${index + 1}`} points={a.contour ?? []} onChange={points => patchAttachment(index, { contour: points, ...polygonBounds(points) })} /></div>}
          <button type="button" className="text-red-700" onClick={() => setDraft({ ...draft, attachments: draft.attachments.filter((_, i) => i !== index) })}>Quitar relación {index + 1}</button>
        </div>)}
        <button type="button" className={button} onClick={() => preferred && setDraft({ ...draft, attachments: [...draft.attachments, { ...box(preferred), roomId: preferred.id, contour: roomContour(preferred), polygonal: !!roomContour(preferred).length, face: draft.kind === "ROOF" ? "BOTTOM" : "TOP" }] })}>Añadir relación con habitación</button>
        <h4 className="font-semibold">Huecos de la superficie</h4>
        {draft.holes.map((h, index) => <div key={h.id ?? `new-${index}`} className="grid gap-2 rounded border p-2 sm:grid-cols-3">
          <label>Nombre hueco {index + 1}<input className={input} required maxLength={100} value={h.name} onChange={e => setDraft({ ...draft, holes: draft.holes.map((hole, i) => i === index ? { ...hole, name: e.target.value } : hole) })} /></label>
          {fields.map(([key, label]) => <label key={key}>{label} hueco {index + 1} (m)<input className={input} required type="number" min={key === "x" || key === "y" ? "0" : "0.01"} step="0.01" value={h[key]} onChange={e => setDraft({ ...draft, holes: draft.holes.map((hole, i) => i === index ? { ...hole, [key]: Number(e.target.value) } : hole) })} /></label>)}
          <button type="button" className="text-red-700" onClick={() => setDraft({ ...draft, holes: draft.holes.filter((_, i) => i !== index) })}>Quitar hueco {index + 1}</button>
        </div>)}
        <button type="button" className={button} onClick={() => setDraft({ ...draft, holes: [...draft.holes, { name: "Vacío", x: draft.x, y: draft.y, width: 0, length: 0 }] })}>Añadir hueco</button>
        <div className="flex gap-2"><button className={button}>Guardar superficie y relaciones</button><button type="button" className={button} onClick={() => setDraft(null)}>Cancelar superficie</button></div>
      </fieldset>
    </form>}
    {error && <p role="alert" className="text-red-700">{error}</p>}
    {message && <p role="status" className="text-emerald-700">{message}</p>}
    {!surfaces.length && <p>No hay superficies físicas definidas.</p>}
    {surfaces.map(surface => <section key={surface.id} aria-label={`Superficie ${surface.name}`} className="space-y-3 rounded border p-3">
      <h4 className="font-semibold">{surface.name} · {kinds[surface.kind]} #{surface.id}</h4>
      <p>Cuerpo común en {surface.ownerRoomName} · área neta {Number(surface.netArea).toFixed(4)} m² · volumen {Number(surface.geometricVolume).toFixed(6)} m³ · {surface.holes.length} huecos</p>
      <p className="text-sm">Cota superior {surface.elevation} m · inferior {Number(surface.elevation - surface.thickness).toFixed(2)} m</p>
      <div className="flex flex-wrap gap-2">
        <button type="button" className={button} disabled={busy} onClick={() => edit(surface)}>Editar superficie {surface.name}</button>
        <button type="button" className={button} disabled={busy} onClick={() => void mutate(() => api(`/projects/${projectId}/surfaces/${surface.id}/reestimate`, "POST"), "Superficie reestimada con precios actuales.")}>Reestimar superficie {surface.name}</button>
        <button type="button" className="text-red-700" disabled={busy} onClick={() => { if (window.confirm(`¿Eliminar ${surface.name}, su cuerpo, todos sus acabados y sus materiales en las habitaciones relacionadas?`)) void mutate(() => api(`/projects/${projectId}/surfaces/${surface.id}?deleteMaterials=true`, "DELETE"), "Superficie eliminada."); }}>Eliminar superficie {surface.name}</button>
      </div>
      {surface.attachments.map(a => <div key={a.id} className="flex flex-wrap items-center gap-3 text-sm">
        <p>{a.roomName} · {a.face === "TOP" ? "piso superior" : "plafón inferior"} · área neta {Number(a.netArea).toFixed(4)} m²</p>
        <button type="button" className="text-red-700" disabled={busy} onClick={() => { if (window.confirm("¿Quitar esta relación y su acabado? El cuerpo se conservará y reasignará si quedan relaciones; al quitar la última se elimina toda la superficie y sus materiales.")) void mutate(() => api(`/projects/${projectId}/surfaces/${surface.id}/attachments/${a.id}?deleteMaterials=true`, "DELETE"), "Relación eliminada; costos comunes conciliados."); }}>Desvincular {a.roomName} {a.face}</button>
      </div>)}
      {surface.components.map(component => <div role="group" aria-label={`Materiales ${component.surfaceComponent} de ${component.roomName} #${component.id}`} key={`${component.id}-${component.calculatedArea}`}><p className="text-xs text-slate-600">Se contabiliza en {component.roomName} · {component.surfaceComponent === "BODY" ? "cuerpo común" : "acabado de cara"}</p><SurfaceMaterials element={component} materials={materials} templates={templates} /></div>)}
    </section>)}
  </section>;
}
