import { useState } from "react";
import { useSearchParams } from "react-router-dom";
import { api, API_BASE, type Quotation } from "../services/estimationService";

export function QuotationsPage() {
  const [params] = useSearchParams();
  const [projectId, setProjectId] = useState(params.get("projectId") ?? "");
  const [loadedProjectId, setLoadedProjectId] = useState<number | null>(null);
  const [quotation, setQuotation] = useState<Quotation | null>(null);
  const [labor, setLabor] = useState("0");
  const [indirect, setIndirect] = useState("0");
  const [profit, setProfit] = useState("0");
  const [notes, setNotes] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const input = "w-full rounded border border-slate-300 p-2";
  async function load() {
    setBusy(true);
    setError("");
    setQuotation(null);
    setLoadedProjectId(null);
    try {
      const id = Number(projectId);
      if (!Number.isInteger(id) || id <= 0)
        throw new Error("ID de proyecto inválido");
      // Verify project separately so a missing project is never mistaken for a new quotation.
      await api(`/projects/${id}`);
      const response = await fetch(
        `${API_BASE}/api/v1/projects/${id}/quotation`,
      );
      if (response.status === 404) {
        setLabor("0");
        setIndirect("0");
        setProfit("0");
        setNotes("");
        setLoadedProjectId(id);
      } else {
        if (!response.ok) throw new Error("No se pudo cargar la cotización");
        const q = (await response.json()) as Quotation;
        setQuotation(q);
        setLabor(String(q.laborCost));
        setIndirect(String(q.indirectCost));
        setProfit(String(q.profitMargin));
        setNotes(q.notes ?? "");
        setLoadedProjectId(id);
      }
    } catch (e) {
      setError(e instanceof Error ? e.message : "Error al cargar");
    } finally {
      setBusy(false);
    }
  }
  async function save() {
    if (!loadedProjectId) return;
    setBusy(true);
    setError("");
    try {
      setQuotation(
        await api<Quotation>(
          quotation
            ? `/quotations/${quotation.id}`
            : `/projects/${loadedProjectId}/quotation`,
          quotation ? "PUT" : "POST",
          {
            laborCost: Number(labor),
            indirectCost: Number(indirect),
            profitMargin: Number(profit),
            notes,
          },
        ),
      );
    } catch (e) {
      setError(e instanceof Error ? e.message : "Error al guardar");
    } finally {
      setBusy(false);
    }
  }
  return (
    <section className="space-y-4 rounded-xl bg-white p-6 shadow-sm ring-1 ring-slate-200">
      <h2 className="text-xl font-semibold">Cotización y PDF</h2>
      <form
        className="flex items-end gap-3"
        onSubmit={(e) => {
          e.preventDefault();
          void load();
        }}
      >
        <label>
          ID del proyecto
          <input
            className={input}
            required
            type="number"
            min="1"
            value={projectId}
            disabled={busy}
            onChange={(e) => {
              setProjectId(e.target.value);
              setLoadedProjectId(null);
              setQuotation(null);
            }}
          />
        </label>
        <button disabled={busy} className="rounded bg-brand-600 p-2 text-white">
          Cargar / actualizar
        </button>
      </form>
      {loadedProjectId && (
        <form
          className="space-y-3"
          onSubmit={(e) => {
            e.preventDefault();
            void save();
          }}
        >
          <p>
            Proyecto {loadedProjectId}
            {quotation
              ? `: ${quotation.projectName}`
              : ": sin cotización; completa y guarda para crearla."}
          </p>
          <div className="grid gap-3 sm:grid-cols-3">
            {[
              ["Mano de obra", labor, setLabor],
              ["Indirectos", indirect, setIndirect],
              ["Utilidad %", profit, setProfit],
            ].map(([label, value, setter]) => (
              <label key={String(label)}>
                {String(label)}
                <input
                  className={input}
                  type="number"
                  min="0"
                  step="0.01"
                  required
                  disabled={busy}
                  value={String(value)}
                  onChange={(e) =>
                    (setter as (v: string) => void)(e.target.value)
                  }
                />
              </label>
            ))}
          </div>
          <label className="block">
            Notas
            <textarea
              className={input}
              value={notes}
              disabled={busy}
              onChange={(e) => setNotes(e.target.value)}
            />
          </label>
          <button
            disabled={busy}
            className="rounded bg-brand-600 p-2 text-white"
          >
            {busy ? "Guardando…" : "Guardar y recalcular"}
          </button>
        </form>
      )}
      {quotation && (
        <>
          <dl className="grid gap-2 sm:grid-cols-3">
            <div>
              <dt>Materiales</dt>
              <dd>${quotation.materialCost}</dd>
            </div>
            <div>
              <dt>Subtotal</dt>
              <dd>${quotation.subtotal}</dd>
            </div>
            <div>
              <dt>Total con utilidad</dt>
              <dd className="font-bold">${quotation.totalCost}</dd>
            </div>
          </dl>
          <a
            className="text-brand-700 underline"
            href={`${API_BASE}/api/v1/projects/${loadedProjectId}/quotation/pdf`}
            download
          >
            Descargar PDF actualizado
          </a>
        </>
      )}
      {error && (
        <p role="alert" className="text-red-700">
          {error}
        </p>
      )}
    </section>
  );
}
