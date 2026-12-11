import { useState } from "react";
import { api } from "../services/estimationService";

type SurfaceKind = "FLOOR" | "ROOF" | "INTERFLOOR";
type Face = "TOP" | "BOTTOM" | "BODY";
type Report = {
  structuralRevisionNumber: number;
  structuralSnapshotHash: string;
  stale: boolean;
  declaredLevels: number;
  levels: { id: number; levelIndex: number; elevation: number | null; roomCount: number; wallIds: number[] }[];
  surfaces: { id: number; kind: SurfaceKind; elevation: number; faces: { levelId: number; face: Face }[] }[];
  loads: { revisionNumber: number; snapshotHash: string; loadCount: number; caseCount: number; combinationCount: number } | null;
  executionState: "NOT_RUN";
  pending: string[];
};

const kinds: Record<SurfaceKind, string> = { FLOOR: "Piso", ROOF: "Cubierta", INTERFLOOR: "Entrepiso" };
const faces: Record<Face, string> = { TOP: "cara superior", BOTTOM: "cara inferior", BODY: "cuerpo" };

export function StructuralPreparation({ projectId, revisionId }: { projectId: number; revisionId: number }) {
  const [report, setReport] = useState<Report | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  async function inspect() {
    setBusy(true);
    setError("");
    setReport(null);
    try {
      setReport(await api<Report>(`/projects/${projectId}/structural-revisions/${revisionId}/analysis-preparation`));
    } catch (e) {
      setError(e instanceof Error ? e.message : "No se pudo consultar la preparación del análisis.");
    } finally {
      setBusy(false);
    }
  }

  return <section aria-label="Preparación del análisis global" className="space-y-3 rounded-lg border p-4">
    <h4 className="font-semibold">Preparación del análisis global</h4>
    <button type="button" className="rounded border px-3 py-2 text-sm disabled:opacity-50" disabled={busy}
      onClick={() => void inspect()}>{report ? "Actualizar revisión de datos" : "Revisar datos para el análisis"}</button>
    {busy && <p role="status">Consultando la captura estructural…</p>}
    {error && <p role="alert">{error}</p>}
    {report && <>
      <p role="status">Captura estructural v{report.structuralRevisionNumber} · {report.stale ? "Desactualizada" : "Vigente"} · Análisis no ejecutado</p>
      <p>Plantas capturadas: {report.levels.length} de {report.declaredLevels} declaradas.</p>
      {report.levels.length > 0 && <ul className="list-disc space-y-1 pl-5" aria-label="Plantas capturadas">
        {report.levels.map(level => <li key={level.id}>
          Planta {level.levelIndex + 1} (#{level.id}) · {level.elevation === null ? "Cota pendiente" : `Cota ${level.elevation} m`} · Habitaciones: {level.roomCount} · Muros físicos: {level.wallIds.length}
        </li>)}
      </ul>}
      <p>Superficies físicas registradas: {report.surfaces.length}.</p>
      {report.surfaces.length > 0 && <ul className="list-disc space-y-1 pl-5" aria-label="Superficies físicas">
        {report.surfaces.map(surface => <li key={surface.id}>
          {kinds[surface.kind]} #{surface.id} · Cota superior {surface.elevation} m · {surface.faces.length === 0
            ? "Sin caras vinculadas"
            : surface.faces.map(link => `Planta #${link.levelId} (${faces[link.face]})`).join(" · ")}
        </li>)}
      </ul>}
      {report.loads ? <>
        <p>Cargas v{report.loads.revisionNumber} · Cargas: {report.loads.loadCount} · Casos: {report.loads.caseCount} · Combinaciones: {report.loads.combinationCount}</p>
        <p className="break-all text-xs">Huella de cargas {report.loads.snapshotHash}</p>
      </> : <p>Sin inventario de cargas para esta captura.</p>}
      <ul className="list-disc space-y-1 pl-5" aria-label="Pendientes para el análisis">
        {report.pending.map(item => <li key={item}>{item}</li>)}
      </ul>
      <p className="break-all text-xs">Huella estructural {report.structuralSnapshotHash}</p>
    </>}
  </section>;
}
