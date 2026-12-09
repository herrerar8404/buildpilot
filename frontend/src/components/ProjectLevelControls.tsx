import { useEffect, useState } from "react";
import { api } from "../services/estimationService";
import type { LevelRequest, ProjectLevel } from "../types/floorPlan";

type Props = {
  projectId: number;
  levels: ProjectLevel[];
  selectedLevelId: number | null;
  onSelect: (id: number) => void;
  onChanged: (selectedId?: number) => Promise<void>;
  disabled: boolean;
  readOnly?: boolean;
};

export function ProjectLevelControls({ projectId, levels, selectedLevelId, onSelect, onChanged, disabled, readOnly }: Props) {
  const selected = levels.find(level => level.id === selectedLevelId);
  const [mode, setMode] = useState<"edit" | "create" | null>(null);
  const [name, setName] = useState("");
  const [elevation, setElevation] = useState("");
  const [height, setHeight] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  useEffect(() => { setMode(null); setError(""); }, [projectId, selectedLevelId]);
  function open(next: "edit" | "create") {
    setMode(next);
    setName(next === "edit" ? selected?.name ?? "" : (levels.some(level => level.levelIndex === 0) ? "Planta alta" : "Planta baja"));
    setElevation(next === "edit" && selected?.elevation != null ? String(selected.elevation) : "");
    setHeight(next === "edit" && selected?.height != null ? String(selected.height) : "");
    setError("");
  }
  async function save() {
    setBusy(true); setError("");
    try {
      const request: LevelRequest = { name: name.trim(), elevation: elevation === "" ? null : Number(elevation), height: height === "" ? null : Number(height) };
      const result = await api<ProjectLevel>(`/projects/${projectId}/levels${mode === "edit" ? `/${selectedLevelId}` : ""}`, mode === "edit" ? "PUT" : "POST", request);
      await onChanged(result.id);
      setMode(null);
    } catch (e) { setError(e instanceof Error ? e.message : "No se pudo guardar la planta"); }
    finally { setBusy(false); }
  }
  async function remove() {
    if (!selected) return;
    const content = selected.roomCount > 0
      ? `Se eliminarán ${selected.roomCount} habitaciones y sus superficies y materiales. Las otras plantas se conservarán.`
      : "Esta planta no contiene habitaciones.";
    if (!window.confirm(`¿Eliminar la planta «${selected.name}»? ${content}`)) return;
    setBusy(true); setError("");
    try {
      await api(`/projects/${projectId}/levels/${selected.id}?deleteRooms=${selected.roomCount > 0}`, "DELETE");
      await onChanged(); setMode(null);
    } catch (e) { setError(e instanceof Error ? e.message : "No se pudo eliminar la planta"); }
    finally { setBusy(false); }
  }
  return <section className="space-y-3 rounded-xl bg-white p-4 shadow-sm ring-1 ring-slate-200" aria-label="Plantas del proyecto">
    <div className="flex flex-wrap items-end gap-3">
      <label className="min-w-48">Planta activa
        <select className="block w-full rounded border border-slate-300 p-2" value={selectedLevelId ?? ""} disabled={busy || disabled} onChange={e => onSelect(Number(e.target.value))}>
          {levels.map(level => <option key={level.id} value={level.id}>{level.name} · {level.roomCount} habitaciones</option>)}
        </select>
      </label>
      {!readOnly && <><button type="button" className="rounded border p-2" disabled={busy || disabled || !selected} onClick={() => open("edit")}>Editar planta</button>
      <button type="button" className="rounded border p-2" disabled={busy || disabled || levels.length >= 2} onClick={() => open("create")}>Agregar planta</button>
      <button type="button" className="rounded border border-red-200 p-2 text-red-700" disabled={busy || disabled || levels.length <= 1} onClick={() => void remove()}>Eliminar planta</button></>}
    </div>
    {selected && <p className="text-sm text-slate-600">
      Elevación: {selected.elevation == null ? "sin definir" : `${selected.elevation} m`}{selected.referenceElevation ? " (cero de referencia, no levantamiento real)" : ""}.
      {" "}Altura de planta: {selected.height == null ? "sin definir" : `${selected.height} m`}. Todas las plantas usan el mismo origen X/Y; las alturas de las habitaciones se capturan por separado.
    </p>}
    {!readOnly && mode && <form className="space-y-3" onSubmit={e => { e.preventDefault(); void save(); }}>
      <fieldset disabled={busy || disabled} className="grid gap-3 sm:grid-cols-3">
        <legend>{mode === "create" ? "Nueva planta" : "Datos de la planta"}</legend>
        <label>Nombre de planta<input required maxLength={100} className="block w-full rounded border p-2" value={name} onChange={e => setName(e.target.value)} /></label>
        <label>Elevación de planta (m)<input type="number" step="0.01" className="block w-full rounded border p-2" value={elevation} onChange={e => setElevation(e.target.value)} /></label>
        <label>Altura de planta (m)<input type="number" min="0.01" step="0.01" className="block w-full rounded border p-2" value={height} onChange={e => setHeight(e.target.value)} /></label>
      </fieldset>
      <p className="text-xs text-slate-500">Las medidas desconocidas pueden quedar vacías. No se infiere la elevación de la planta superior.</p>
      <div className="flex gap-2"><button disabled={busy || disabled} className="rounded bg-brand-600 p-2 text-white">Guardar planta</button><button type="button" disabled={busy} className="rounded border p-2" onClick={() => setMode(null)}>Cancelar planta</button></div>
    </form>}
    {error && <p role="alert" className="text-red-700">{error}</p>}
  </section>;
}
