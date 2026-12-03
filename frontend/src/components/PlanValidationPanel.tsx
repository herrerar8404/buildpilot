import { useEffect, useState } from "react";
import { ContourEditor } from "./ContourEditor";
import { api } from "../services/estimationService";
import { invalidPolygon, rectanglePoints, type PlanPoint } from "../utils/polygon";
import type { FloorPlanRoom, PlanValidation } from "../types/floorPlan";

type Props = { projectId: number; report?: PlanValidation; boundary: PlanPoint[]; landWidth: number | null; landLength: number | null;
  rooms: FloorPlanRoom[]; disabled: boolean; onChanged: () => Promise<void>; onSelectRoom: (id: number) => void };
const button = "rounded border border-slate-300 px-3 py-2 text-sm disabled:opacity-50";
export function PlanValidationPanel({ projectId, report, boundary, landWidth, landLength, rooms, disabled, onChanged, onSelectRoom }: Props) {
  const [current, setCurrent] = useState(report);
  const [draft, setDraft] = useState<PlanPoint[] | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  useEffect(() => { setCurrent(report); setDraft(null); setError(""); }, [report, projectId]);
  async function refresh() {
    setBusy(true); setError("");
    try { setCurrent(await api<PlanValidation>(`/projects/${projectId}/floor-plan/validation`)); await onChanged(); }
    catch (e) { setError(e instanceof Error ? e.message : "No se pudo validar el plano."); }
    finally { setBusy(false); }
  }
  async function save(points: PlanPoint[]) {
    setError("");
    if (points.length && invalidPolygon(points)) { setError("Revisa los vértices del límite edificable antes de guardar."); return; }
    setBusy(true);
    try {
      setCurrent(await api<PlanValidation>(`/projects/${projectId}/floor-plan/buildable-boundary`, "PUT", { contour: points }));
      await onChanged(); setDraft(null);
    } catch (e) { setError(e instanceof Error ? e.message : "No se pudo guardar el límite."); }
    finally { setBusy(false); }
  }
  const status = current?.status === "VALID" ? "Sin errores geométricos en las comprobaciones disponibles" : current?.status === "INVALID" ? "Hay errores geométricos por corregir" : "Comprobación incompleta: faltan datos";
  return <section aria-label="Validación geométrica del plano" className="space-y-3 rounded-xl bg-white p-4 shadow-sm ring-1 ring-slate-200">
    <h3 className="text-lg font-semibold">Validación geométrica del plano</h3>
    <p role="status">{status}</p>
    <p className="text-sm text-slate-600">Se comprueban los datos guardados de todas las plantas. Compartir bordes es válido; los interiores de una misma planta no pueden solaparse. Los cambios se validan también al guardar y los rechazos conservan el último estado guardado.</p>
    <p className="text-sm font-medium">Esta comprobación no certifica capacidad estructural, habitabilidad ni cumplimiento reglamentario. Los retiros solo se aplican mediante un límite edificable explícito.</p>
    <button className={button} disabled={busy || disabled} onClick={() => void refresh()}>Validar geometría guardada</button>
    {current && <p className="text-xs text-slate-600">Unidades: {current.units}. Tolerancia de coincidencia: {current.distanceTolerance} m. No se descartan áreas de solapamiento. Comprobado: {new Date(current.checkedAt).toLocaleString()}.</p>}
    {(["ERROR", "WARNING", "PENDING"] as const).map(severity => {
      const issues = current?.issues.filter(issue => issue.severity === severity) ?? [];
      if (!issues.length) return null;
      return <div key={severity} className={severity === "ERROR" ? "rounded border border-red-300 bg-red-50 p-2" : "rounded border border-amber-200 p-2"}>
        <h4 className="font-semibold">{severity === "ERROR" ? "Errores" : severity === "WARNING" ? "Advertencias" : "Pendientes"} ({issues.length})</h4>
        <ul className="space-y-2">{issues.map((issue, index) => <li key={`${issue.code}-${index}`}>
          <p>{issue.message}</p>
          {issue.roomIds.map(id => <button key={id} type="button" className="mr-2 text-sm underline" onClick={() => onSelectRoom(id)}>Revisar {rooms.find(room => room.id === id)?.name ?? `espacio #${id}`}</button>)}
        </li>)}</ul>
      </div>;
    })}
    <p className="text-sm">{boundary.length ? "Existe un límite edificable explícito, marcado en ámbar en el plano." : "Sin límite edificable adicional. Se utiliza únicamente el terreno conocido; no se suponen retiros."}</p>
    <div className="flex flex-wrap gap-2">
      <button className={button} disabled={busy || disabled} onClick={() => { setError(""); setDraft(boundary.length ? boundary.map(point => ({ ...point })) : landWidth && landLength ? rectanglePoints({ x: 0, y: 0, width: landWidth, length: landLength }) : []); }}>Editar límite edificable</button>
      {!!boundary.length && <button className={button} disabled={busy || disabled} onClick={() => { if (window.confirm("¿Quitar el límite edificable explícito? Se conservarán espacios, materiales y el límite del terreno conocido.")) void save([]); }}>Quitar límite edificable</button>}
    </div>
    {draft && <fieldset disabled={busy || disabled} className="space-y-3">
      <p className="text-sm">Captura un límite medido en coordenadas globales. La propuesta inicial copia el terreno conocido y solo se aplica al guardar; ajusta sus vértices según tus datos.</p>
      <ContourEditor label="del límite edificable" points={draft} onChange={setDraft} />
      <button className={button} onClick={() => { if (!draft.length) setError("Captura al menos tres vértices; para quitar el límite usa el botón correspondiente."); else void save(draft); }}>Guardar límite edificable</button>
      <button className={button} onClick={() => setDraft(null)}>Cancelar límite</button>
    </fieldset>}
    {error && <p role="alert" className="text-red-700">{error}</p>}
  </section>;
}
