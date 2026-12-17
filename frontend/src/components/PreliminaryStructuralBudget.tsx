import { useEffect, useState, type FormEvent } from "react";
import { Link } from "react-router-dom";
import { API_BASE, api } from "../services/estimationService";
import { authFetch } from "../services/sessionService";

type Rate = { amount: number; source: string };
type DraftRate = { amount: string; source: string };
type Line = { label: string; unit: string; quantity: number; rate: Rate | null; subtotal: number | null };
type Estimate = {
  id: number;
  stale: boolean;
  snapshot: {
    notice: string;
    currency: string;
    subtotal: number | null;
    lines: Line[];
    pending: string[];
    beamAllocations?: { levelId: number | null; roomId: number | null; metres: number; wallIds: number[]; amount?: number | null; roomName?: string | null; levelName?: string | null }[];
  };
};

const button = "rounded border border-slate-300 px-3 py-2 text-sm disabled:opacity-50";
const field = "block w-full rounded border border-slate-300 p-2 text-sm";
const empty: DraftRate = { amount: "", source: "" };
const money = new Intl.NumberFormat("es-MX", { style: "currency", currency: "MXN" });
const rateInput = (draft: DraftRate) => draft.amount === "" ? null : { amount: Number(draft.amount), source: draft.source };

function RateFields({ label, value, onChange }: { label: string; value: DraftRate; onChange: (value: DraftRate) => void }) {
  return <div className="grid gap-2 sm:grid-cols-2">
    <label>{label}<input className={field} type="number" min="0" max="9999999999.99" step="0.01"
      value={value.amount} onChange={event => onChange({ ...value, amount: event.target.value })} /></label>
    <label>Fuente de {label.toLowerCase()}<input className={field} value={value.source} maxLength={200}
      required={value.amount !== ""} onChange={event => onChange({ ...value, source: event.target.value })} /></label>
  </div>;
}

export function PreliminaryStructuralBudget({ projectId, path, selectionId, stale }: { projectId: number; path: string; selectionId: number; stale: boolean }) {
  const [estimates, setEstimates] = useState<Estimate[]>([]);
  const [selectedId, setSelectedId] = useState<number>();
  const [columnRate, setColumnRate] = useState(empty);
  const [beamRate, setBeamRate] = useState(empty);
  const [busy, setBusy] = useState(true);
  const [error, setError] = useState("");
  const selected = estimates.find(item => item.id === selectedId);
  const endpoint = `${path}/${selectionId}/estimates`;

  useEffect(() => {
    let active = true;
    api<Estimate[]>(endpoint).then(items => {
      if (!active) return;
      setEstimates(items);
      setSelectedId(items[0]?.id);
    }).catch(e => {
      if (active) setError(e.message);
    }).finally(() => {
      if (active) setBusy(false);
    });
    return () => { active = false; };
  }, [endpoint]);

  async function save(event: FormEvent) {
    event.preventDefault();
    setBusy(true);
    setError("");
    try {
      const item = await api<Estimate>(endpoint, "POST", { columnRate: rateInput(columnRate), beamRate: rateInput(beamRate) });
      setEstimates(current => [item, ...current.filter(entry => entry.id !== item.id)].sort((a, b) => b.id - a.id));
      setSelectedId(item.id);
    } catch (e) {
      setError(e instanceof Error ? e.message : "No se pudo guardar el presupuesto.");
    } finally {
      setBusy(false);
    }
  }

  async function download(id: number) {
    setBusy(true);
    setError("");
    try {
      const response = await authFetch(`${API_BASE}/api/v1${endpoint}/${id}/pdf`);
      if (!response.ok) throw new Error("No se pudo descargar el PDF.");
      const url = URL.createObjectURL(await response.blob());
      const link = document.createElement("a");
      link.href = url;
      link.download = `presupuesto-preliminar-${id}.pdf`;
      document.body.appendChild(link);
      link.click();
      link.remove();
      window.setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch (e) {
      setError(e instanceof Error ? e.message : "No se pudo descargar el PDF.");
    } finally {
      setBusy(false);
    }
  }

  return <section aria-label="Presupuesto estructural preliminar" className="mt-3 space-y-3 border-l-2 border-slate-200 pl-3">
    <p className="text-sm">Captura una tarifa en MXN por eje de columna para toda su altura y otra por metro de eje de trabe. Puedes dejar una tarifa en blanco para revisar las cantidades y los pendientes.</p>
    {error && <p role="alert">{error}</p>}
    {(stale || selected?.stale) && <p className="font-medium">Captura desactualizada · consulta histórica</p>}
    {!stale && !selected?.stale && <form onSubmit={event => void save(event)}>
      <fieldset disabled={busy} className="space-y-2">
        <RateFields label="Tarifa por eje de columna" value={columnRate} onChange={setColumnRate} />
        <RateFields label="Tarifa por metro de trabe" value={beamRate} onChange={setBeamRate} />
        <button className={button}>Guardar presupuesto preliminar</button>
      </fieldset>
    </form>}
    {estimates.length > 1 && <label>Presupuestos guardados<select className={field} value={selectedId}
      onChange={event => setSelectedId(Number(event.target.value))}>
      {estimates.map(item => <option key={item.id} value={item.id}>Presupuesto #{item.id}</option>)}
    </select></label>}
    {selected && <div className="space-y-2 rounded-lg bg-slate-50 p-3">
      <h5 className="font-semibold">Presupuesto preliminar #{selected.id}</h5>
      <p className="font-medium text-amber-950">{selected.snapshot.notice}</p>
      <div className="overflow-x-auto">
        <table className="w-full text-left text-sm">
          <thead><tr><th className="p-2">Partida</th><th className="p-2">Cantidad</th><th className="p-2">Tarifa y fuente</th><th className="p-2">Importe</th></tr></thead>
          <tbody>{selected.snapshot.lines.map(line => <tr key={line.label} className="border-t">
            <th scope="row" className="p-2 font-medium">{line.label}</th>
            <td className="p-2">{line.quantity} {line.unit}</td>
            <td className="p-2">{line.rate ? `${money.format(line.rate.amount)} · ${line.rate.source}` : "Pendiente"}</td>
            <td className="p-2">{line.subtotal === null ? "Pendiente" : money.format(line.subtotal)}</td>
          </tr>)}</tbody>
        </table>
      </div>
      <p className="font-medium">Subtotal de partidas con tarifa (MXN): {selected.snapshot.subtotal === null ? "Pendiente" : money.format(selected.snapshot.subtotal)}</p>
      {!!selected.snapshot.beamAllocations?.length && <section aria-label="Longitud de trabes por espacio responsable" className="text-sm">
        <h6 className="font-semibold">Longitud de trabes por espacio responsable</h6>
        <ul className="list-disc pl-5">{selected.snapshot.beamAllocations.map(row => <li key={row.roomId ?? "project"}>
          {row.roomId === null ? "Proyecto (sin espacio asignado)" : `${row.roomName ?? `Espacio #${row.roomId}`} · ${row.levelName ?? `Nivel #${row.levelId}`}`}: {row.metres} m{row.amount != null && ` · ${money.format(row.amount)} MXN`}
        </li>)}</ul>
        <p>El desglose no se suma nuevamente. Los ejes de columna se presentan a nivel de proyecto.</p>
      </section>}
      <ul className="list-disc pl-5 text-sm">{selected.snapshot.pending.map(item => <li key={item}>{item}</li>)}</ul>
      {!stale && !selected.stale && <Link className={button}
        to={`/quotations?projectId=${projectId}&structuralEstimateId=${selected.id}`}>Revisar en cotización comercial</Link>}
      <button className={button} type="button" disabled={busy} onClick={() => void download(selected.id)}>Descargar presupuesto preliminar PDF</button>
    </div>}
  </section>;
}
