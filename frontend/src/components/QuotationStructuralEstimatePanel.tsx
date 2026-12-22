import { useState } from "react";
import { Link } from "react-router-dom";
import { api, type Quotation, type QuotationStructuralEstimate } from "../services/estimationService";

type Candidate = { estimate: QuotationStructuralEstimate["estimate"]; expectedEstimateId: number | null; basis: string; excludedLines?: number[]; excludedBeamAllocations?: number[]; commercialTotal: number };
const money = new Intl.NumberFormat("es-MX", { style: "currency", currency: "MXN" });
const BEAM_LINE = 1;
type Snapshot = QuotationStructuralEstimate["estimate"]["snapshot"];
type Allocation = NonNullable<Snapshot["beamAllocations"]>[number];
const cents = (amount: number) => Math.round(amount * 100);
function allocations(snapshot: Snapshot) {
  const rows = snapshot.beamAllocations ?? [];
  const subtotal = snapshot.lines[BEAM_LINE]?.subtotal;
  return snapshot.rule === "geometry-unit-rates-v1" && snapshot.lines.length === 2 && rows.length >= 2
    && subtotal != null && rows.every(r => r.amount != null && r.amount >= 0)
    && rows.reduce((total, r) => total + cents(r.amount!), 0) === cents(subtotal) ? rows : [];
}
function location(row: Allocation) {
  return row.roomId == null ? "Proyecto (sin espacio asignado)"
    : `${row.roomName ?? "Espacio #" + row.roomId} · ${row.levelName ?? "Nivel #" + row.levelId}`;
}
const button = "rounded border border-slate-300 px-3 py-2 text-sm disabled:opacity-50";
const statusText = {
  INCLUDED: "Incluido en el total preliminar de planeación.",
  COMMERCIAL_ONLY: "Todas las partidas se marcaron como ya contempladas. No se suma ninguna.",
  NO_RATES: "Pendiente de tarifas estructurales.",
  STALE_PLAN: "Plano desactualizado. Presupuesto histórico.",
  REVIEW_SCOPE: "Pendiente de confirmar el alcance antes de sumar el presupuesto.",
};

export function QuotationStructuralEstimatePanel({ projectId, estimateId, value, editable, blocked, onSaved }: {
  projectId: number; estimateId: number | null; value: QuotationStructuralEstimate | null;
  editable: boolean; blocked: boolean; onSaved: (quote: Quotation) => void;
}) {
  const [candidate, setCandidate] = useState<Candidate | null>(null);
  const [excluded, setExcluded] = useState<number[]>([]);
  const [coveredBeams, setCoveredBeams] = useState<number[]>([]);
  const [confirmed, setConfirmed] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const path = `/projects/${projectId}/quotation/structural-estimate`;
  const toReview = estimateId ?? (value && value.status !== "STALE_PLAN" ? value.estimate.id : null);

  async function review(id: number) {
    setError("");
    setCandidate(null);
    setConfirmed(false);
    setBusy(true);
    try {
      const result = await api<Candidate>(`${path}/${id}/candidate`);
      setCandidate(result);
      setExcluded(result.excludedLines ?? []);
      setCoveredBeams(result.excludedBeamAllocations ?? []);
    } catch (e) {
      setError(e instanceof Error ? e.message : "No se pudo revisar el presupuesto estructural.");
    } finally {
      setBusy(false);
    }
  }

  async function save(proposal: Candidate | null) {
    setBusy(true);
    setError("");
    try {
      onSaved(await api<Quotation>(path, "PUT", {
        estimateId: proposal?.estimate.id ?? null,
        expectedEstimateId: proposal ? proposal.expectedEstimateId : value?.estimate.id ?? null,
        confirmSeparateScope: proposal !== null && confirmed,
        basis: proposal?.basis ?? null,
        excludedLines: proposal ? excluded : null,
        excludedBeamAllocations: proposal ? coveredBeams : null,
      }));
      setCandidate(null);
      setConfirmed(false);
    } catch (e) {
      setError(e instanceof Error ? e.message : "No se pudo actualizar el presupuesto vinculado.");
    } finally {
      setBusy(false);
    }
  }

  if (!value && toReview === null) return null;
  const estimate = value?.estimate;
  const rows = candidate ? allocations(candidate.estimate.snapshot) : [];
  const remaining = candidate?.estimate.snapshot.lines.flatMap((line, index) => {
    if (excluded.includes(index) || (index === BEAM_LINE && rows.length > 0 && coveredBeams.length === rows.length)) return [];
    const covered = index === BEAM_LINE ? rows.reduce((sum, r, i) => sum + (coveredBeams.includes(i) ? cents(r.amount!) : 0), 0) : 0;
    return [{ ...line, subtotal: line.subtotal === null ? null : (cents(line.subtotal) - covered) / 100 }];
  }) ?? [];
  const priced = remaining.flatMap(line => line.subtotal === null ? [] : [line.subtotal]);
  const preview = candidate && (!remaining.length || priced.length)
    ? (cents(candidate.commercialTotal) + priced.reduce((total, part) => total + cents(part), 0)) / 100
    : null;
  return <section aria-label="Estructura en la cotización" className="space-y-3 rounded-xl border border-slate-200 bg-white p-4">
    <h3 className="font-semibold">Presupuesto estructural preliminar</h3>
    {estimate && value && <>
      <p>Presupuesto #{estimate.id} · Alternativa #{estimate.selectionId} · Captura v{estimate.revisionNumber}</p>
      <p className="text-sm">{estimate.snapshot.notice}</p>
      <ul aria-label="Partidas del presupuesto vinculado" className="list-disc pl-5 text-sm">{estimate.snapshot.lines.map((line, index) => <li key={line.label}>
        {line.label} · {line.quantity} {line.unit} · {line.subtotal === null ? "Tarifa pendiente" : money.format(line.subtotal)}
        {value.excludedLines?.includes(index) && " · Ya contemplada; no se suma."}
        {index === BEAM_LINE && !!value.excludedBeamAllocations?.length && <ul className="list-disc pl-5">
          {allocations(estimate.snapshot).map((row, i) => <li key={i}>{location(row)} · {money.format(row.amount!)}
            {value.excludedBeamAllocations?.includes(i) ? " · Ya contemplada; no se suma." : " · Se considera para planeación."}</li>)}
        </ul>}
      </li>)}</ul>
      <p className="text-sm">{statusText[value.status]}</p>
      {value.planningTotal !== null && <p className="font-semibold">Total preliminar de planeación: {money.format(value.planningTotal)} MXN</p>}
      <p className="text-sm">El total de planeación reúne la cotización comercial y las partidas estructurales con tarifa. Los cobros se rigen por la cotización comercial.</p>
      <Link className="text-sm underline" to={`/structure/${projectId}`}>Consultar anteproyecto</Link>
    </>}
    {editable && <div className="flex flex-wrap gap-2">
      {toReview !== null && <button className={button} type="button" disabled={blocked || busy}
        onClick={() => void review(toReview)}>Revisar presupuesto estructural #{toReview}</button>}
      {value && <button className={button} type="button" disabled={blocked || busy}
        onClick={() => void save(null)}>Desvincular presupuesto</button>}
    </div>}
    {candidate && <div className="space-y-2 rounded border bg-slate-50 p-3">
      <p>Presupuesto #{candidate.estimate.id} · {candidate.estimate.snapshot.subtotal === null
        ? "Importe pendiente" : money.format(candidate.estimate.snapshot.subtotal)}</p>
      <fieldset className="space-y-2 text-sm">
        <legend className="font-semibold">Marca lo que ya está contemplado en la cotización</legend>
        {candidate.estimate.snapshot.lines.map((line, index) => <div key={line.label}><label className="flex items-start gap-2">
          <input type="checkbox" checked={excluded.includes(index)} disabled={busy || blocked}
            onChange={e => {
              setExcluded(e.target.checked ? [...excluded, index] : excluded.filter(i => i !== index));
              if (index === BEAM_LINE) setCoveredBeams([]);
              setConfirmed(false);
            }} />
          {line.label} · {line.quantity} {line.unit} · {line.subtotal === null ? "Tarifa pendiente" : money.format(line.subtotal)}
        </label>
          {index === BEAM_LINE && rows.length > 0 && !excluded.includes(index) && <div className="space-y-1 pl-6">
            <p>O marca únicamente los espacios de trabe ya contemplados:</p>
            {rows.map((row, i) => <label key={i} className="flex items-start gap-2">
              <input type="checkbox" checked={coveredBeams.includes(i)} disabled={busy || blocked}
                onChange={e => {
                  setCoveredBeams(e.target.checked ? [...coveredBeams, i] : coveredBeams.filter(n => n !== i));
                  setConfirmed(false);
                }} />
              {location(row)} · {money.format(row.amount!)}
            </label>)}
          </div>}
        </div>)}
      </fieldset>
      <section aria-label="Vista previa de planeación" aria-live="polite" className="rounded border bg-white p-2 text-sm">
        <p className="font-semibold">Vista previa (sin guardar)</p>
        <p>Cotización comercial: {money.format(candidate.commercialTotal)} MXN</p>
        <p>{preview === null ? "Total de planeación pendiente de tarifas." : `Total de planeación: ${money.format(preview)} MXN`}</p>
        {remaining.some(line => line.subtotal === null) && <p>Sin tarifa: {remaining.filter(line => line.subtotal === null).map(line => line.label).join("; ")}.</p>}
        <p>La vista previa no cambia el importe comercial ni el presupuesto vinculado.</p>
      </section>
      {value && value.estimate.id !== candidate.estimate.id && <p>Se reemplazará el vínculo al presupuesto #{value.estimate.id}.</p>}
      <label className="flex items-start gap-2"><input type="checkbox" checked={confirmed}
        onChange={e => setConfirmed(e.target.checked)} />
        Confirmo que revisé el alcance y que las partidas y espacios sin marcar no están ya en la cotización.
      </label>
      <button className={button} type="button" disabled={!confirmed || blocked || busy}
        onClick={() => void save(candidate)}>Vincular al total de planeación</button>
    </div>}
    {error && <p role="alert">{error}</p>}
  </section>;
}
