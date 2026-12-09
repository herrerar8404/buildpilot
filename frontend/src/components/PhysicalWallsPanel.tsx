import type { ShareCandidate } from "../utils/planEditing";
import { useEffect, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { Link } from "react-router-dom";
import { api, type Element, type Template } from "../services/estimationService";
import type { FloorPlanRoom, PhysicalWallGeometry, WallOpeningPosition } from "../types/floorPlan";
import type { Material } from "../types/material";
import { SurfaceMaterials } from "./SurfaceMaterials";

type WallResponse = { wall: PhysicalWallGeometry; netArea: number; geometricVolume: number; components: Element[] };
export type WallEditRequest = {
  wall: PhysicalWallGeometry;
  newOpening?: { type: WallOpeningPosition["type"]; x: number };
  share?: ShareCandidate;
};
type Draft = { name: string; sideNumber: string; offset: string; length: string; height: string; thickness: string; structuralRole: PhysicalWallGeometry["structuralRole"]; openings: WallOpeningPosition[] };
const input = "block w-full rounded border border-slate-300 p-2 text-sm";
const button = "rounded border border-slate-300 px-3 py-2 text-sm disabled:opacity-50";
const roles = { UNDETERMINED: "Sin determinar", PARTITION: "Divisorio", LOAD_BEARING_PROPOSED: "De carga propuesto (sin revisión)" };

export function PhysicalWallsPanel({ room, projectId, onChanged, editRequest, wallFormHost }: { room: FloorPlanRoom; projectId: number; onChanged: () => Promise<void>; editRequest?: WallEditRequest | null; wallFormHost?: HTMLDivElement | null }) {
  const [walls, setWalls] = useState<WallResponse[]>([]);
  const [materials, setMaterials] = useState<Material[]>([]);
  const [templates, setTemplates] = useState<Template[]>([]);
  const [projectRooms, setProjectRooms] = useState<FloorPlanRoom[]>([]);
  const [sharing, setSharing] = useState<number | null>(null);
  const [shareValues, setShareValues] = useState({ targetRoomId: "", from: "0", length: "", targetSideNumber: "1", targetOffset: "0" });
  const [draft, setDraft] = useState<Draft | null>(null);
  const [draftFromPlan, setDraftFromPlan] = useState(false);
  const externalDraft = useRef(false);
  const form = useRef<HTMLFormElement>(null);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [busy, setBusy] = useState(true);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  useEffect(() => {
    let active = true;
    setBusy(true); setError("");
    Promise.all([api<WallResponse[]>(`/rooms/${room.id}/walls`), api<Material[]>("/materials"), api<Template[]>("/construction-templates"), api<FloorPlanRoom[]>(`/projects/${projectId}/rooms`)])
      .then(([w, m, t, rooms]) => { if (active) { setWalls(w); setMaterials(m); setTemplates(t); setProjectRooms(rooms); } })
      .catch(e => { if (active) setError(e.message); }).finally(() => { if (active) setBusy(false); });
    return () => { active = false; };
  }, [room.id, room.width, room.length, room.height]);

  function edit(wall?: PhysicalWallGeometry, opening?: WallEditRequest["newOpening"], fromPlan = false) {
    externalDraft.current = fromPlan;
    setDraftFromPlan(fromPlan);
    setSharing(null);
    setEditingId(wall?.id ?? null); setError(""); setMessage("");
    setDraft(wall ? { name: wall.name, sideNumber: String(wall.sideNumber), offset: String(wall.offset), length: String(wall.length), height: String(wall.height), thickness: String(wall.thickness), structuralRole: wall.structuralRole, openings: [...wall.openings.map(o => ({ ...o })), ...(opening ? [{ ...opening, y: 0, width: 0, height: 0 }] : [])] }
      : { name: "Tramo de muro", sideNumber: "1", offset: "0", length: "", height: room.height == null ? "" : String(room.height), thickness: "", structuralRole: "UNDETERMINED", openings: [] });
  }
  useEffect(() => {
    if (!editRequest) {
      if (externalDraft.current) {
        externalDraft.current = false;
        setDraftFromPlan(false);
        setDraft(null);
        setError("");
      }
      return;
    }
    if (editRequest.share) {
      externalDraft.current = false;
      setDraftFromPlan(false);
      setDraft(null);
      setError("");
      setSharing(editRequest.wall.id);
      setShareValues(editRequest.share);
    } else edit(editRequest.wall, editRequest.newOpening, true);
  }, [editRequest]);
  const sideEditor = draftFromPlan && wallFormHost != null;
  // Focus the actual form rather than the long wall/materials section below the drawing.
  useEffect(() => {
    if (!sideEditor || !form.current) return;
    form.current.scrollIntoView({ block: "nearest", inline: "nearest" });
    form.current.focus({ preventScroll: true });
  }, [sideEditor, editRequest]);
  async function mutate(action: () => Promise<unknown>, feedback: string) {
    setBusy(true); setError(""); setMessage("");
    try {
      await action();
      setWalls(await api<WallResponse[]>(`/rooms/${room.id}/walls`));
      await onChanged(); setDraft(null); setSharing(null); setMessage(feedback);
    } catch (e) { setError(e instanceof Error ? e.message : "No se pudo guardar"); }
    finally { setBusy(false); }
  }
  async function save() {
    if (!draft) return;
    const request = { ...draft, sideNumber: Number(draft.sideNumber), offset: Number(draft.offset), length: Number(draft.length), height: Number(draft.height), thickness: Number(draft.thickness) };
    await mutate(() => api(`/rooms/${room.id}/walls${editingId == null ? "" : `/${editingId}`}`, editingId == null ? "POST" : "PUT", request), "Muros, caras y cantidades guardados.");
  }
  function updateOpening(index: number, field: keyof WallOpeningPosition, value: string) {
    setDraft(prev => prev && ({ ...prev, openings: prev.openings.map((o, i) => i === index ? { ...o, [field]: field === "type" ? value : Number(value) } : o) }));
  }
  const draftForm = draft && <form ref={form} tabIndex={sideEditor ? -1 : undefined}
      aria-label={sideEditor ? "Editar muro junto al plano" : undefined}
      className={sideEditor ? "space-y-3 rounded-xl border border-stone-200 bg-white p-3 text-sm lg:max-h-[min(34rem,64vh)] lg:overflow-y-auto lg:overscroll-contain" : "space-y-3 rounded border border-slate-200 p-3"} onSubmit={e => { e.preventDefault(); void save(); }}>
      <fieldset disabled={busy} className="space-y-3">
        <legend className="font-semibold">{editingId == null ? "Nuevo tramo" : "Editar tramo"}</legend>
        <label>Nombre del muro<input className={input} required maxLength={100} value={draft.name} onChange={e => setDraft({ ...draft, name: e.target.value })} /></label>
        <div className={sideEditor ? "grid grid-cols-2 gap-2 [&>label]:min-w-0" : "grid gap-3 sm:grid-cols-3"}>
          <label>Lado del contorno<select className={input} value={draft.sideNumber} onChange={e => setDraft({ ...draft, sideNumber: e.target.value })}>{(room.sides ?? [1,2,3,4].map(number => ({ number, length: number % 2 ? room.width ?? 0 : room.length ?? 0 }))).map(side => <option key={side.number} value={side.number}>Lado {side.number} · {Number(side.length).toFixed(4)} m</option>)}</select></label>
          {([['offset', 'Desplazamiento (m)'], ['length', 'Longitud del muro (m)'], ['height', 'Altura del muro (m)'], ['thickness', 'Espesor (m)']] as const).map(([key, label]) => <label key={key}>{label}<input className={input} type="number" min={key === 'offset' ? '0' : '0.01'} step={key === "offset" || key === "length" ? "0.0001" : "0.01"} required value={draft[key]} onChange={e => setDraft({ ...draft, [key]: e.target.value })} /></label>)}
          <label>Función estructural<select className={input} value={draft.structuralRole} onChange={e => setDraft({ ...draft, structuralRole: e.target.value as Draft['structuralRole'] })}>{Object.entries(roles).map(([key, label]) => <option key={key} value={key}>{label}</option>)}</select></label>
        </div>
        {room.sides?.filter(side => side.number === Number(draft.sideNumber)).map(side => <p key={side.number} className="text-sm">Lado confirmado {side.number}: inicio local ({side.x1}, {side.y1}) → fin ({side.x2}, {side.y2}) m. El desplazamiento se mide desde ese inicio.</p>)}
        <p className="text-sm">Aberturas únicas del muro. X se mide desde el inicio del tramo; Y desde su base, en metros.</p>
        {draft.openings.map((o, index) => <div key={o.id ?? `new-${index}`} className={sideEditor ? "grid grid-cols-2 gap-2 rounded border border-stone-200 p-2 [&>label]:min-w-0" : "grid gap-2 sm:grid-cols-6"}>
          <label>Tipo abertura {index + 1}<select className={input} value={o.type} onChange={e => updateOpening(index, 'type', e.target.value)}><option value="DOOR">Puerta</option><option value="WINDOW">Ventana</option></select></label>
          {([['x', 'X'], ['y', 'Y'], ['width', 'Ancho'], ['height', 'Alto']] as const).map(([key, label]) => <label key={key}>{label} abertura {index + 1}<input className={input} type="number" min={key === 'x' || key === 'y' ? '0' : '0.01'} step={key === "x" ? "0.0001" : "0.01"} required value={o[key]} onChange={e => updateOpening(index, key, e.target.value)} /></label>)}
          <button type="button" className="text-red-700" onClick={() => setDraft({ ...draft, openings: draft.openings.filter((_, i) => i !== index) })}>Quitar abertura {index + 1}</button>
        </div>)}
        <button type="button" className={button} onClick={() => setDraft({ ...draft, openings: [...draft.openings, { type: 'DOOR', x: 0, y: 0, width: 0, height: 0 }] })}>Añadir abertura al muro</button>
        {Number(draft.length) > 0 && Number(draft.height) > 0 && <svg viewBox={`0 0 ${Number(draft.length)} ${Number(draft.height)}`} className="h-40 w-full rounded border" role="img" aria-label="Vista de elevación del tramo">
          <rect width={Number(draft.length)} height={Number(draft.height)} fill="#cbd5e1" />
          {draft.openings.map((o, i) => <rect key={i} x={o.x} y={Number(draft.height) - o.y - o.height} width={o.width} height={o.height} fill="#eff6ff" stroke="#2563eb" strokeWidth="0.02" />)}
        </svg>}
        {sideEditor && error && <p role="alert" className="text-red-700">{error}</p>}
        <div className="flex flex-wrap gap-2"><button className="rounded bg-brand-600 px-3 py-2 text-white">Guardar muro y aberturas</button><button type="button" className={button} onClick={() => setDraft(null)}>Cancelar muro</button></div>
      </fieldset>
    </form>;
  return <section className="space-y-4 rounded-xl bg-white p-4 shadow-sm ring-1 ring-slate-200" aria-label="Muros físicos del espacio">
    <h3 className="text-lg font-semibold">Muros físicos: {room.name}</h3>
    <p className="text-sm text-slate-600">El contorno es independiente de los lados abiertos. Selecciona un lado confirmado y mide el desplazamiento desde su inicio; en polígonos el sentido sigue sus vértices normalizados. Cada tramo parte de la base del espacio. El piso y la cubierta se definirán por separado; aquí no se generan.</p>
    <p className="text-sm text-slate-600">Cuerpo común y caras A/B tienen materiales independientes, siempre con consumo en unidades de material por m² neto. El espesor permite consultar volumen geométrico, pero no convierte automáticamente el consumo a m³. La función de carga es propuesta, no aprobación estructural.</p>
    <div className="flex flex-wrap gap-2">
      <button type="button" disabled={busy} className={button} onClick={() => edit()}>Agregar tramo de muro</button>
      <button type="button" disabled={busy} className={button} onClick={() => void mutate(() => api(`/rooms/${room.id}/walls/reestimate`, "POST"), "Materiales reestimados con precios actuales del catálogo.")}>Reestimar materiales con precios actuales</button>
    </div>
    {walls.length === 0 && !busy && <p>No hay muros físicos definidos; el espacio conserva su contorno con todos los lados abiertos.</p>}
    {draftForm && (sideEditor && wallFormHost ? createPortal(draftForm, wallFormHost) : draftForm)}
    {error && (!sideEditor || !draft) && <p role="alert" className="text-red-700">{error}</p>}
    {message && <p role="status" className="text-emerald-700">{message}</p>}
    {walls.map(({ wall, netArea, geometricVolume, components }) => <section key={wall.id} className="space-y-3 rounded border border-slate-200 p-3">
      <h4 className="font-semibold">{wall.name} · lado {wall.sideNumber} · {roles[wall.structuralRole]}</h4>
      <p className="text-sm">Inicio {wall.offset} m · {wall.length} × {wall.height} m · espesor {wall.thickness} m · área neta {Number(netArea).toFixed(4)} m² · volumen geométrico {Number(geometricVolume).toFixed(6)} m³ · {wall.openings.length} aberturas</p>
      <p className="text-sm">Responsable del cuerpo común: {wall.ownerRoomName}. Cara A: {wall.ownerRoomName}; cara B: {wall.sharedRoomName ?? "opuesta, sin habitación vinculada"}.</p>
      {wall.sharedRoomId && <p role="note" className="rounded bg-blue-50 p-2 text-sm">Muro compartido único #{wall.id}. Cuerpo común completo en {wall.ownerRoomName}; acabados por habitación. Editar geometría o aberturas afecta ambas representaciones.</p>}
      {wall.ownerRoomId === room.id && <div className="flex gap-2">
        {wall.sharedRoomId ? <button type="button" disabled={busy} className={button} onClick={() => {
          if (window.confirm(`¿Desvincular de ${wall.sharedRoomName}? El muro y ambas recetas quedan en ${wall.ownerRoomName}; la otra habitación deja de mostrar y cobrar esa cara. No se crea otro muro.`))
            void mutate(() => api(`/rooms/${room.id}/walls/${wall.id}/sharing`, "DELETE"), "Relación eliminada; muro y recetas conservados en la habitación responsable.");
        }}>Desvincular {wall.name}</button> : <button type="button" disabled={busy} className={button} onClick={() => {
          setDraft(null); setError(""); setSharing(wall.id);
          setShareValues({ targetRoomId: "", from: "0", length: String(wall.length), targetSideNumber: String(room.shapeType === "RECTANGLE" ? (wall.sideNumber <= 2 ? wall.sideNumber + 2 : wall.sideNumber - 2) : 1), targetOffset: "0" });
        }}>Compartir {wall.name}</button>}
      </div>}
      {sharing === wall.id && <form className="space-y-3 rounded border p-3" onSubmit={event => {
        event.preventDefault();
        const request = Object.fromEntries(Object.entries(shareValues).map(([key, value]) => [key, Number(value)]));
        void mutate(() => api(`/rooms/${room.id}/walls/${wall.id}/sharing`, "POST", request), "Muro vinculado; cuerpo único y acabados asignados por habitación.");
      }}>
        <fieldset disabled={busy} className="grid gap-3 sm:grid-cols-2">
          <legend>Vincular tramo compartido</legend>
          <label>Habitación destino<select className={input} required value={shareValues.targetRoomId} onChange={event => {
            const target = projectRooms.find(other => other.id === Number(event.target.value));
            const sides = target?.sides?.map(side => side.number) ?? [1, 2, 3, 4];
            setShareValues({ ...shareValues, targetRoomId: event.target.value,
              targetSideNumber: sides.includes(Number(shareValues.targetSideNumber)) ? shareValues.targetSideNumber : String(sides[0] ?? 1) });
          }}>
            <option value="">Seleccionar habitación</option>
            {projectRooms.filter(other => other.id !== room.id && other.levelId === room.levelId && other.geometryMode === "PHYSICAL_WALLS").map(other => <option key={other.id} value={other.id}>{other.name}</option>)}
          </select></label>
          <label>Lado en destino<select className={input} value={shareValues.targetSideNumber} onChange={event => setShareValues({ ...shareValues, targetSideNumber: event.target.value })}>{(projectRooms.find(other => other.id === Number(shareValues.targetRoomId))?.sides ?? [1,2,3,4].map(number => ({ number }))).map(side => <option key={side.number} value={side.number}>Lado {side.number}</option>)}</select></label>
          {([['from', 'Inicio dentro del muro origen (m)'], ['length', 'Longitud compartida (m)'], ['targetOffset', 'Desplazamiento en lado destino (m)']] as const).map(([key, label]) => <label key={key}>{label}<input className={input} required type="number" step="0.0001" min={key === 'length' ? '0.01' : '0'} value={shareValues[key]} onChange={event => setShareValues({ ...shareValues, [key]: event.target.value })} /></label>)}
        </fieldset>
        <p className="text-sm">Los bordes deben coincidir exactamente en la misma planta. Se divide el muro si solo compartes una parte, conservando recetas y aberturas que no crucen el corte. El cuerpo de origen es el único que se conserva en el tramo común. Si el destino ya tiene muro, sus recetas comunes/opuestas deben estar vacías; su acabado interior pasa a la cara B si no hay conflicto. Aberturas coincidentes conservan los IDs del origen; si solo existen en destino se trasladan.</p>
        <button disabled={busy} className={button}>Confirmar vinculación</button>
        <button type="button" disabled={busy} className={button} onClick={() => setSharing(null)}>Cancelar vinculación</button>
      </form>}
      <div className="flex gap-3"><button type="button" className={button} disabled={busy} onClick={() => edit(wall)}>Editar {wall.name}</button><button type="button" className="text-red-700" disabled={busy || wall.sharedRoomId != null} onClick={() => {
        if (window.confirm(`¿Eliminar «${wall.name}», sus aberturas y los materiales del cuerpo y ambas caras?`)) void mutate(() => api(`/rooms/${room.id}/walls/${wall.id}?deleteMaterials=true`, 'DELETE'), 'Muro eliminado.');
      }}>Eliminar {wall.name}</button></div>
      {components.map(component => <div key={`${component.id}-${component.calculatedArea}`}>
        <p className="text-xs text-slate-600">Se contabiliza en: {component.roomName}</p>
        <SurfaceMaterials element={component} materials={materials} templates={templates} />
      </div>)}
    </section>)}
    <Link className="text-brand-700 underline" to={`/quotations?projectId=${projectId}`}>Abrir cotización del proyecto y PDF</Link>
  </section>;
}
