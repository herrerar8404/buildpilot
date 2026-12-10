import { useEffect, useState, type FormEvent } from "react";
import { api } from "../services/estimationService";
import type { FloorPlanRoom } from "../types/floorPlan";

type Kind = "CORNICE" | "MOULDING";
type Face = "FACE_A" | "FACE_B" | "EDGE";
type Segment = { wallId: number | null; surfaceId: number | null; edgeNumber: number | null; face: Face; offset: number; length: number };
type Support = Omit<Segment, "offset"> & { levelId: number; name: string; startX: number; startY: number; endX: number; endY: number };
type Run = { segment: Segment; startX: number; startY: number; endX: number; endY: number };
type Trim = { id: number; roomId: number; levelId: number; name: string; kind: Kind; profile: string | null; revision: number;
  mountingHeight: number | null; sectionHeight: number | null; projection: number | null; sectionArea: number | null;
  unitLength: number | null; length: number; runs: Run[]; pending: string[] };
type Inventory = { supports: Support[]; trims: Trim[] };
type Row = { key: string; offset: string; length: string };
type Draft = { id?: number; revision: number; name: string; kind: Kind; roomId: string; profile: string;
  mountingHeight: string; sectionHeight: string; projection: string; sectionArea: string; unitLength: string; rows: Row[] };
const key = (support: Pick<Segment, "wallId" | "surfaceId" | "edgeNumber" | "face">) =>
  [support.wallId, support.surfaceId, support.edgeNumber, support.face].join("/");
const blankRow = (): Row => ({ key: "", offset: "0", length: "" });
const blank = (): Draft => ({ revision: 0, name: "", kind: "CORNICE", roomId: "", profile: "", mountingHeight: "",
  sectionHeight: "", projection: "", sectionArea: "", unitLength: "", rows: [blankRow()] });
const field = "block w-full rounded border border-stone-300 p-1.5";
const text = (value: number | null) => value == null ? "" : String(value);
const number = (value: string) => value === "" ? null : Number(value);
const measured = (value: string) => value === "" ? "Pendiente" : `${value} m`;
const colours: Record<Kind, string> = { CORNICE: "#78350f", MOULDING: "#6d28d9" };
const label = (kind: Kind) => kind === "CORNICE" ? "Cornisa" : "Moldura";

export function useDecorativeTrims(project: number | null, level: number | null, refreshKey: number) {
  const [inventory, setInventory] = useState<Inventory>();
  const [draft, setDraft] = useState<Draft>();
  const [preview, setPreview] = useState(false);
  const [picking, setPicking] = useState<number>();
  const [error, setError] = useState("");
  const root = `/projects/${project}/decorative-trims`;

  useEffect(() => { setDraft(undefined); setPicking(undefined); setError(""); }, [project, level]);
  useEffect(() => {
    if (!project) { setInventory(undefined); return; }
    let active = true;
    void api<Inventory>(root)
      .then(result => { if (active) { setInventory(result); setError(""); } })
      .catch(e => { if (active) { setInventory(undefined); setError(e instanceof Error ? e.message : "No se pudieron cargar cornisas y molduras."); } });
    return () => { active = false; };
  }, [project, root, refreshKey]);

  const supports = inventory?.supports.filter(item => item.levelId === level) ?? [];
  const trims = inventory?.trims.filter(item => item.levelId === level) ?? [];
  const supported = new Map(supports.map(item => [key(item), item]));
  const rows = draft?.rows ?? [];
  const previews = rows.flatMap(row => {
    const support = supported.get(row.key);
    const start = Number(row.offset), metric = Number(row.length);
    if (!support || start < 0 || metric <= 0 || start + metric > support.length + 1e-8) return [];
    const point = (offset: number) => ({
      x: support.startX + (support.endX - support.startX) * offset / support.length,
      y: support.startY + (support.endY - support.startY) * offset / support.length,
    });
    return [{ a: point(start), b: point(start + metric) }];
  });

  return { root, inventory, setInventory, error, setError, draft, setDraft, picking, setPicking, preview, setPreview,
    supports, supported, trims, previews };
}

type State = ReturnType<typeof useDecorativeTrims>;

export function DecorativeTrimLayer({ state, map }: { state: State; map: (p: { x: number; y: number }) => { x: number; y: number } }) {
  const support = state.picking === undefined ? undefined : state.supported.get(state.draft?.rows[state.picking]?.key ?? "");
  const line = (a: { x: number; y: number }, b: { x: number; y: number }) => {
    const start = map(a), end = map(b);
    return { x1: start.x, y1: start.y, x2: end.x, y2: end.y };
  };
  return <g aria-label="Cornisas y molduras">
    {state.trims.flatMap(trim => trim.runs.map((run, i) => <line key={`${trim.id}-${i}`} data-testid="decorative-trim-run"
      {...line({ x: run.startX, y: run.startY }, { x: run.endX, y: run.endY })}
      stroke={colours[trim.kind]} strokeWidth={4} strokeDasharray={trim.kind === "CORNICE" ? "8 4" : "2 4"} pointerEvents="none">
      <title>{label(trim.kind)} · {trim.name} · {run.segment.length} m</title>
    </line>))}
    {state.preview && state.previews.map(({ a, b }, i) =>
      <line key={i} {...line(a, b)} stroke="#0f766e" strokeWidth={5} strokeDasharray="5 4" pointerEvents="none" />)}
    {support && <line {...line({ x: support.startX, y: support.startY }, { x: support.endX, y: support.endY })}
      stroke="#0f766e" strokeWidth={12} strokeOpacity={0.45} className="cursor-crosshair"
      onClick={event => {
        const shape = event.currentTarget;
        const matrix = shape.getScreenCTM();
        if (!matrix) return;
        const p = new DOMPoint(event.clientX, event.clientY).matrixTransform(matrix.inverse());
        const a = map({ x: support.startX, y: support.startY }), b = map({ x: support.endX, y: support.endY });
        const dx = b.x - a.x, dy = b.y - a.y;
        const ratio = Math.max(0, Math.min(1, ((p.x - a.x) * dx + (p.y - a.y) * dy) / (dx * dx + dy * dy)));
        const chosen = state.picking;
        state.setDraft(current => current && ({ ...current, rows: current.rows.map((row, index) =>
          index === chosen ? { ...row, offset: (ratio * support.length).toFixed(4) } : row) }));
        state.setPicking(undefined);
        state.setPreview(true);
      }}>
      <title>Marca el inicio del tramo sobre este soporte</title>
    </line>}
  </g>;
}

export function DecorativeTrimPanel({ state, rooms, canEdit, onChanged, onPick }: {
  state: State; rooms: FloorPlanRoom[]; canEdit: boolean; onChanged: () => Promise<void>; onPick: () => void;
}) {
  const { draft, setDraft } = state;
  const [busy, setBusy] = useState(false);
  const patch = (values: Partial<Draft>) => setDraft(current => current && ({ ...current, ...values }));
  const setRow = (index: number, values: Partial<Row>) => setDraft(current => current && ({
    ...current, rows: current.rows.map((row, i) => i === index ? { ...row, ...values } : row),
  }));

  function edit(trim: Trim) {
    state.setPicking(undefined);
    state.setPreview(true);
    const { mountingHeight, sectionHeight, projection, sectionArea, unitLength, runs, ...values } = trim;
    setDraft({ ...values, roomId: String(trim.roomId), profile: trim.profile ?? "",
      mountingHeight: text(mountingHeight), sectionHeight: text(sectionHeight), projection: text(projection),
      sectionArea: text(sectionArea), unitLength: text(unitLength),
      rows: runs.map(({ segment }) => ({ key: key(segment), offset: text(segment.offset), length: text(segment.length) })) });
  }

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!draft) return;
    const segments = draft.rows.map(row => {
      const support = state.supported.get(row.key);
      return support && { wallId: support.wallId, surfaceId: support.surfaceId, edgeNumber: support.edgeNumber, face: support.face,
        offset: Number(row.offset), length: Number(row.length) };
    });
    if (segments.some(segment => !segment) || state.previews.length !== segments.length) {
      state.setError("Completa los tramos y revisa que cada uno quepa en su soporte."); return;
    }
    setBusy(true); state.setError("");
    try {
      await api(draft.id ? `${state.root}/${draft.id}` : state.root, draft.id ? "PUT" : "POST", {
        name: draft.name, kind: draft.kind, roomId: Number(draft.roomId), profile: draft.profile.trim() || null,
        mountingHeight: number(draft.mountingHeight), sectionHeight: number(draft.sectionHeight), projection: number(draft.projection),
        sectionArea: number(draft.sectionArea), unitLength: number(draft.unitLength), segments, expectedRevision: draft.revision,
      });
      setDraft(undefined); state.setPicking(undefined); await onChanged();
    } catch (e) { state.setError(e instanceof Error ? e.message : "No se pudo guardar la moldura."); }
    finally { setBusy(false); }
  }

  async function remove(trim: Trim) {
    if (!window.confirm(`¿Eliminar «${trim.name}» de la planta?`)) return;
    setBusy(true); state.setError("");
    try {
      await api(`${state.root}/${trim.id}?expectedRevision=${trim.revision}`, "DELETE");
      setDraft(undefined); state.setPicking(undefined); await onChanged();
    } catch (e) { state.setError(e instanceof Error ? e.message : "No se pudo eliminar la moldura."); }
    finally { setBusy(false); }
  }

  return <section aria-label="Cornisas y molduras" className="space-y-3 rounded-xl bg-white p-4">
    <div className="flex flex-wrap items-center justify-between gap-2">
      <h3 className="text-lg font-semibold">Cornisas y molduras</h3>
      {canEdit && !!state.supports.length && <button type="button" className="rounded bg-brand-600 px-3 py-2 text-white"
        disabled={busy} onClick={() => { setDraft(blank()); state.setPreview(true); state.setPicking(undefined); }}>Agregar cornisa o moldura</button>}
    </div>
    <p className="text-sm"><span className="font-medium text-amber-900">— — Cornisa</span> · <span className="font-medium text-violet-700">··· Moldura</span></p>
    {state.error && <p role="alert" className="text-sm text-red-700">{state.error}</p>}
    {canEdit && state.inventory && !state.supports.length && <p className="text-sm">Agrega un muro físico o una cubierta para capturar el recorrido.</p>}
    {canEdit && draft && <form onSubmit={event => void save(event)}>
      <fieldset disabled={busy} className="space-y-3">
        <legend className="font-semibold">{draft.id ? "Editar elemento decorativo" : "Nuevo elemento decorativo"}</legend>
        <div className="grid gap-2 sm:grid-cols-3">
          <label>Tipo<select className={field} value={draft.kind} onChange={e => patch({ kind: e.target.value as Kind })}>
            <option value="CORNICE">Cornisa exterior</option><option value="MOULDING">Moldura decorativa</option>
          </select></label>
          <label>Nombre<input className={field} required maxLength={120} value={draft.name} onChange={e => patch({ name: e.target.value })} /></label>
          <label>Habitación responsable<select className={field} required disabled={Boolean(draft.id)} value={draft.roomId} onChange={e => patch({ roomId: e.target.value })}>
            <option value="">Selecciona</option>{rooms.map(room => <option key={room.id} value={room.id}>{room.name}</option>)}
          </select></label>
          <label>Perfil o sección<input className={field} maxLength={100} value={draft.profile} onChange={e => patch({ profile: e.target.value })} /></label>
          {([
            ["mountingHeight", "Altura desde el nivel (m)"], ["sectionHeight", "Altura de sección (m)"],
            ["projection", "Saliente (m)"], ["sectionArea", "Área de sección medida (m²)"], ["unitLength", "Longitud útil por pieza (m)"],
          ] as const).map(([property, name]) => <label key={property}>{name}
            <input className={field} type="number" min={property === "mountingHeight" ? 0 : property === "sectionArea" ? 0.000001 : 0.0001}
              step={property === "sectionArea" ? "0.000001" : "0.0001"} value={draft[property]} onChange={e => patch({ [property]: e.target.value })} />
          </label>)}
        </div>
        <p className="text-sm">Detalle de sección · altura de montaje {measured(draft.mountingHeight)} · sección {measured(draft.sectionHeight)} · saliente {measured(draft.projection)}</p>
        {draft.rows.map((row, index) => <div key={index} className="flex flex-wrap items-end gap-2 border-t border-stone-200 pt-2">
          <label>Soporte del tramo {index + 1}<select className={field} required value={row.key} onChange={e => {
            setRow(index, { key: e.target.value }); state.setPicking(undefined);
          }}>
            <option value="">Selecciona</option>
            {state.supports.map(support => <option key={key(support)} value={key(support)}>{support.name} · {support.face === "EDGE"
              ? `borde ${support.edgeNumber}` : support.face === "FACE_A" ? "cara A" : "cara B"} · {support.length} m</option>)}
          </select></label>
          <label>Inicio {index + 1} (m)<input className={field} type="number" step="0.0001" min="0" required value={row.offset} onChange={e => setRow(index, { offset: e.target.value })} /></label>
          <label>Longitud {index + 1} (m)<input className={field} type="number" step="0.0001" min="0.0001" required value={row.length} onChange={e => setRow(index, { length: e.target.value })} /></label>
          <button type="button" className="rounded border px-2 py-1" disabled={!row.key}
            onClick={() => { state.setPicking(index); onPick(); }}>Marcar inicio en plano</button>
          {draft.rows.length > 1 && <button type="button" className="rounded border px-2 py-1" onClick={() => {
            patch({ rows: draft.rows.filter((_, i) => i !== index) }); state.setPicking(undefined);
          }}>Quitar tramo {index + 1}</button>}
        </div>)}
        {state.picking !== undefined && <p role="status">Pulsa el punto de inicio sobre el soporte resaltado.</p>}
        <div className="flex flex-wrap gap-2">
          <button type="button" className="rounded border px-3 py-2" disabled={draft.rows.length >= 50}
            onClick={() => patch({ rows: [...draft.rows, blankRow()] })}>Agregar tramo</button>
          <button className="rounded bg-brand-600 px-3 py-2 text-white">Guardar moldura</button>
          <button type="button" className="rounded border px-3 py-2" onClick={() => { setDraft(undefined); state.setPicking(undefined); }}>Cancelar</button>
        </div>
      </fieldset>
    </form>}
    {state.trims.map(trim => <article key={trim.id} className="space-y-1 border-t border-stone-200 py-2">
      <h4 className="font-semibold">{label(trim.kind)} · {trim.name}</h4>
      <p className="text-sm">{trim.length} m lineales · {trim.runs.length} tramos · partida #{trim.id}</p>
      <p className="text-sm">Perfil {trim.profile || "pendiente"} · montaje {measured(text(trim.mountingHeight))} ·
        sección {measured(text(trim.sectionHeight))} · saliente {measured(text(trim.projection))}</p>
      {trim.pending.length > 0 && <ul className="list-disc pl-5 text-sm">{trim.pending.map(item => <li key={item}>{item}</li>)}</ul>}
      {canEdit && <div className="flex gap-2"><button type="button" className="rounded border px-2 py-1" disabled={busy} onClick={() => edit(trim)}>Editar {trim.name}</button>
        <button type="button" className="rounded border px-2 py-1" disabled={busy} onClick={() => void remove(trim)}>Eliminar {trim.name}</button></div>}
    </article>)}
  </section>;
}
