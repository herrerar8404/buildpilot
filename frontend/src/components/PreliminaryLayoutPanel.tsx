import { useEffect, useState } from "react";
import { PreliminaryStructuralBudget } from "./PreliminaryStructuralBudget";
import { api } from "../services/estimationService";
import type { StructuralRevision } from "../types/structure";

type Point = { x: number; y: number };
type Beam = { axis: { start: Point; end: Point }; sourceWalls: { levelId: number; wallId: number }[] };
type Alternative = { direction: "X" | "Y"; columnAxes: Point[]; beamAxes: Beam[] };
type Space = { id: number; levelId: number; roomType: string; locatable: boolean };
type Preview = {
  structuralRevisionId: number;
  revisionNumber: number;
  snapshotHash: string;
  stale: boolean;
  rule: string;
  notice: string;
  keptClearRoomIds: number[];
  spaces: Space[];
  alternatives: Alternative[];
  findings: string[];
  pending: string[];
};

type Saved = {
  id: number;
  structuralRevisionId: number;
  revisionNumber: number;
  structuralSnapshotHash: string;
  selectionHash: string;
  createdAt: string;
  stale: boolean;
  snapshot: {
    rule: string;
    notice: string;
    keptClearRoomIds: number[];
    alternative: Alternative;
    findings: string[];
    pending: string[];
  };
};

function mergeSaved(current: Saved[], received: Saved[]) {
  return [...new Map([...current, ...received].map(entry => [entry.id, entry])).values()]
    .sort((a, b) => b.id - a.id);
}

const roomTypes: Record<string, string> = {
  BEDROOM: "Habitación", KITCHEN: "Cocina", LIVING_ROOM: "Sala", BATHROOM: "Baño",
  DINING_ROOM: "Comedor", GARAGE: "Cochera", OFFICE: "Oficina", PATIO: "Patio", OTHER: "Espacio",
};
const button = "rounded border border-slate-300 px-3 py-2 text-sm disabled:opacity-50";
const MAX_CLEAR_SPACES = 30;

function Sketch({ alternative, allPoints }: { alternative: Alternative; allPoints: Point[] }) {
  const xs = allPoints.map(point => point.x);
  const ys = allPoints.map(point => point.y);
  const minX = Math.min(...xs);
  const minY = Math.min(...ys);
  const width = Math.max(...xs) - minX;
  const height = Math.max(...ys) - minY;
  const scale = Math.min(280 / Math.max(width, 0.01), 140 / Math.max(height, 0.01));
  const x = (value: number) => (value - minX) * scale + 20;
  const y = (value: number) => (minY + height - value) * scale + 20;
  return <svg viewBox="0 0 320 180" className="w-full rounded border bg-slate-50"
    role="img" aria-label={`Esquema de ejes en dirección ${alternative.direction}`}>
    {alternative.beamAxes.map(({ axis }, i) => <line key={i} x1={x(axis.start.x)} y1={y(axis.start.y)}
      x2={x(axis.end.x)} y2={y(axis.end.y)} stroke="#0f766e" strokeWidth="3" />)}
    {alternative.columnAxes.map(point => <circle key={`${point.x},${point.y}`}
      cx={x(point.x)} cy={y(point.y)} r="4" fill="#0f172a" />)}
  </svg>;
}

export function PreliminaryLayoutPanel({ projectId, revision }: { projectId: number; revision: StructuralRevision }) {
  const [preview, setPreview] = useState<Preview | null>(null);
  const [keptClear, setKeptClear] = useState<number[]>([]);
  const [busy, setBusy] = useState(false);
  const [budgetId, setBudgetId] = useState<number | null>(null);
  const [saved, setSaved] = useState<Saved[]>([]);
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState("");
  const [historyError, setHistoryError] = useState("");
  const [error, setError] = useState("");
  const path = `/projects/${projectId}/structural-revisions/${revision.id}/preliminary-layout`;
  const selectionsPath = `${path}/selections`;
  useEffect(() => {
    let active = true;
    api<Saved[]>(selectionsPath).then(entries => {
      if (active) setSaved(current => mergeSaved(current, entries));
    }).catch(() => {
      if (active) setHistoryError("No se pudo consultar el historial. Recarga la página para volver a intentarlo.");
    });
    return () => { active = false; };
  }, [selectionsPath]);
  const current = preview?.keptClearRoomIds.length === keptClear.length
    && keptClear.every(id => preview.keptClearRoomIds.includes(id));
  const allPoints = preview?.alternatives.flatMap(option => option.columnAxes) ?? [];

  async function generate() {
    setBusy(true);
    setError("");
    try {
      const params = new URLSearchParams();
      keptClear.forEach(id => params.append("keepClear", String(id)));
      setPreview(await api<Preview>(`${path}?${params}`));
    } catch (e) {
      setError(e instanceof Error ? e.message : "No se pudo generar el anteproyecto.");
    } finally {
      setBusy(false);
    }
  }

  async function save(direction: Alternative["direction"]) {
    if (!preview || !current || preview.stale || revision.stale) return;
    setSaving(true);
    setMessage("");
    setError("");
    try {
      const entry = await api<Saved>(selectionsPath, "POST", {
        direction, rule: preview.rule, keptClearRoomIds: preview.keptClearRoomIds,
      });
      setSaved(entries => mergeSaved(entries, [entry]));
      setMessage(`Alternativa #${entry.id} guardada para presupuesto.`);
    } catch (e) {
      setError(e instanceof Error ? e.message : "No se pudo guardar la alternativa.");
    } finally {
      setSaving(false);
    }
  }

  function download(result: Preview | Saved) {
    const url = URL.createObjectURL(new Blob([JSON.stringify(result, null, 2)], { type: "application/json" }));
    const link = document.createElement("a");
    link.href = url;
    link.download = "snapshot" in result ? `alternativa-${projectId}-${result.id}.json` : `anteproyecto-${projectId}-estructura-${result.revisionNumber}.json`;
    link.click();
    URL.revokeObjectURL(url);
  }

  return <section aria-label="Anteproyecto estructural" className="space-y-3 rounded-xl bg-white p-4 shadow-sm">
    <h3 className="text-lg font-semibold">Alternativas de anteproyecto</h3>
    <p className="text-sm">Compara ejes de columnas y trabes sobre tramos de muro sin aberturas y alineados entre las plantas. Se usa el plano de la captura v{revision.revisionNumber}.</p>
    {preview && preview.spaces.length > 0 && <fieldset disabled={busy || saving} className="space-y-1 rounded border p-3">
      <legend className="px-1 font-medium">Espacios que deben quedar libres</legend>
      <p className="text-sm">Los ejes se excluyen también cuando tocan el perímetro de un espacio seleccionado.</p>
      {preview.spaces.map(space => <label key={space.id} className="flex items-center gap-2">
        <input type="checkbox" checked={keptClear.includes(space.id)}
          disabled={!space.locatable || keptClear.length >= MAX_CLEAR_SPACES && !keptClear.includes(space.id)}
          onChange={e => setKeptClear(currentIds => e.target.checked
            ? [...currentIds, space.id] : currentIds.filter(id => id !== space.id))} />
        {roomTypes[space.roomType] ?? "Espacio"} #{space.id} · planta #{space.levelId}{space.locatable ? "" : " · falta ubicar"}
      </label>)}
      {keptClear.length >= MAX_CLEAR_SPACES && <p className="text-sm">Seleccionaste el máximo de 30 espacios.</p>}
    </fieldset>}
    <button className={button} type="button" disabled={busy || saving} onClick={() => void generate()}>
      {preview ? "Recalcular alternativas" : "Generar alternativas preliminares"}
    </button>
    {busy && <p role="status">Consultando el plano de la captura…</p>}
    {message && <p role="status">{message}</p>}
    {error && <p role="alert">{error}</p>}
    {preview && !current && <p>Recalcula las alternativas para aplicar la selección de espacios.</p>}
    {preview && current && <div className="space-y-3">
      <p className="rounded bg-amber-50 p-3 text-sm font-medium text-amber-950">{preview.notice}</p>
      {preview.findings.map(finding => <p key={finding} className="text-sm">{finding}</p>)}
      {preview.alternatives.length > 0 && <>
        <p className="text-sm">Cada esquema muestra ejes en planta. Los puntos representan columnas y las líneas representan trabes tentativas.</p>
        <div className="grid gap-3 md:grid-cols-2">
          {preview.alternatives.map(option => <article key={option.direction} className="space-y-2 rounded-lg border p-3">
            <h4 className="font-semibold">Dirección {option.direction}</h4>
            <p className="text-sm">Ejes de {option.columnAxes.length} columnas y {option.beamAxes.length} tramos de trabe por planta.</p>
            <Sketch alternative={option} allPoints={allPoints} />
            <details className="text-sm"><summary className="cursor-pointer">Coordenadas y muros de origen</summary>
              <ul className="list-disc pl-5">
                {option.beamAxes.map(({ axis, sourceWalls }, i) => <li key={i}>
                  ({axis.start.x}, {axis.start.y}) → ({axis.end.x}, {axis.end.y}) m · {sourceWalls.map(wall =>
                    `Muro #${wall.wallId} (planta #${wall.levelId})`).join(" · ")}
                </li>)}
              </ul>
            </details>
            <button type="button" className={button} disabled={busy || saving || preview.stale || revision.stale}
              onClick={() => void save(option.direction)}>Guardar dirección {option.direction} para presupuesto</button>
          </article>)}
        </div>
      </>}
      <ul className="list-disc pl-5 text-sm">{preview.pending.map(item => <li key={item}>{item}</li>)}</ul>
      <button className={button} type="button" onClick={() => download(preview)}>Descargar anteproyecto JSON</button>
    </div>}
    {historyError && <p role="alert">{historyError}</p>}
    {saved.length > 0 && <section aria-label="Alternativas guardadas" className="space-y-2 rounded border p-3">
      <h4 className="font-semibold">Alternativas guardadas para presupuesto</h4>
      {(!preview || !current) && <p className="text-sm">{saved[0].snapshot.notice}</p>}
      <ul className="space-y-2">
        {saved.map(entry => <li key={entry.id} className="space-y-1 border-b pb-2 last:border-0">
          <p>Alternativa #{entry.id} · Dirección {entry.snapshot.alternative.direction} · Captura v{entry.revisionNumber}
            {(entry.stale || revision.stale) && " · Desactualizada"}</p>
          <p className="text-sm">{entry.snapshot.keptClearRoomIds.length
            ? `Espacios libres: ${entry.snapshot.keptClearRoomIds.map(id => `#${id}`).join(", ")}` : "Sin espacios reservados"}</p>
          <button type="button" className={button} onClick={() => download(entry)}>Descargar alternativa #{entry.id} JSON</button>
          <button type="button" className={button} aria-expanded={budgetId === entry.id}
            onClick={() => setBudgetId(budgetId === entry.id ? null : entry.id)}>
            Presupuesto preliminar de la alternativa #{entry.id}
          </button>
          {budgetId === entry.id && <PreliminaryStructuralBudget projectId={projectId} path={selectionsPath} selectionId={entry.id}
            stale={entry.stale || revision.stale} />}

        </li>)}
      </ul>
    </section>}
  </section>;
}
