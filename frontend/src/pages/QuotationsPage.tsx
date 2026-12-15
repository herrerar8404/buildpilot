import { useProjectRole } from "../access/useProjectRole";
import { authFetch } from "../services/sessionService";
import { ProjectWorkspaceNav } from "../components/ProjectWorkspaceNav";
import { CommercialFinancePanel } from "../components/CommercialFinancePanel";
import { QuotationHistoryPanel } from "../components/QuotationHistoryPanel";
import { QuotationStructuralEstimatePanel } from "../components/QuotationStructuralEstimatePanel";
import { QuotationReviewPanel } from "../components/QuotationReviewPanel";
import { useEffect, useRef, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { api, API_BASE, type Quotation, type QuoteCoverageScope } from "../services/estimationService";

import { QuotationCoveragePanel } from "../components/QuotationCoveragePanel";

export function QuotationsPage() {
  const [params] = useSearchParams();
  const [projectId, setProjectId] = useState(params.get("projectId") ?? "");
  const [projectName, setProjectName] = useState("");
  const [loadedProjectId, setLoadedProjectId] = useState<number | null>(null);
  const role = useProjectRole(loadedProjectId);
  const canEdit = role === "OWNER" || role === "EDITOR";
  const [quotation, setQuotation] = useState<Quotation | null>(null);
  const [labor, setLabor] = useState("0");
  const [indirect, setIndirect] = useState("0");
  const [profit, setProfit] = useState("0");
  const [scope, setScope] = useState<QuoteCoverageScope | null>(null);
  const [notes, setNotes] = useState("");
  const [busy, setBusy] = useState<"load" | "save" | "download" | null>(null);
  const [error, setError] = useState("");
  const [saveError, setSaveError] = useState("");
  const [dirty, setDirty] = useState(false);
  const [financeOpen,setFinanceOpen]=useState(false);
  const [historyOpen,setHistoryOpen] = useState(false);
  const money = (value: number) => new Intl.NumberFormat("es-MX", { style: "currency", currency: "MXN" }).format(value);
  const loadVersion = useRef(0);
  useEffect(() => {
    const selected = params.get("projectId") ?? "";
    setProjectId(selected);
    if (selected) void load(selected);
    else {
      setQuotation(null);
      setLoadedProjectId(null);
      setBusy(null);
    }
    return () => { loadVersion.current++; };
  }, [params]);
  const input = "workspace-input";
  async function load(selectedProject = projectId) {
    const version = ++loadVersion.current;
    setBusy("load");
    setError("");
    setSaveError("");
    setDirty(false);
    setScope(null);
    setQuotation(null);
    setLoadedProjectId(null);
    setHistoryOpen(false);
    setFinanceOpen(false);
    try {
      const id = Number(selectedProject);
      if (!Number.isInteger(id) || id <= 0)
        throw new Error("ID de proyecto inválido");
      // Verify project separately so a missing project is never mistaken for a new quotation.
      const project = await api<{ projectName?: string }>(`/projects/${id}`);
      const response = await authFetch(
        `${API_BASE}/api/v1/projects/${id}/quotation`,
      );
      if (version !== loadVersion.current) return;
      setProjectName(project.projectName ?? `Proyecto ${id}`);
      if (response.status === 404) {
        setLabor("0");
        setIndirect("0");
        setProfit("0");
        setNotes("");
        setLoadedProjectId(id);
      } else {
        if (!response.ok) throw new Error("No se pudo cargar la cotización");
        const q = (await response.json()) as Quotation;
        if (version !== loadVersion.current) return;
        setQuotation(q);
        setLabor(String(q.legacyLaborCost ?? q.laborCost));
        setScope(q.coverageScope ?? null);
        setIndirect(String(q.indirectCost));
        setProfit(String(q.profitMargin));
        setNotes(q.notes ?? "");
        setLoadedProjectId(id);
      }
    } catch (e) {
      if (version === loadVersion.current)
        setError(e instanceof Error ? e.message : "Error al cargar");
    } finally {
      if (version === loadVersion.current) setBusy(null);
    }
  }
  async function save() {
    if (!loadedProjectId) return;
    setBusy("save");
    setError("");
    setSaveError("");
    try {
      if (![labor, indirect, profit].every(value => value.trim() !== "" && Number.isFinite(Number(value)) && Number(value) >= 0))
        throw new Error("Los importes y la utilidad deben ser números positivos o cero");
      const saved = await api<Quotation>(
          quotation
            ? `/quotations/${quotation.id}`
            : `/projects/${loadedProjectId}/quotation`,
          quotation ? "PUT" : "POST",
          {
            laborCost: Number(labor),
            indirectCost: Number(indirect),
            profitMargin: Number(profit),
            notes,
            ...(scope ? { coverageScope: { ...scope, entries: scope.entries.filter(e =>
              (quotation?.coverageInventory ?? quotation?.rooms ?? []).some(room =>
                room.elements.some(el => el.id === e.elementId))) } } : {}),
          },
        );
      setQuotation(saved);
      setScope(saved.coverageScope ?? null);
      setDirty(false);
    } catch (e) {
      setSaveError(e instanceof Error ? e.message : "Error al guardar");
    } finally {
      setBusy(null);
    }
  }
  async function downloadPdf() {
    if (!loadedProjectId || dirty) return;
    setBusy("download");
    setError("");
    try {
      const response = await authFetch(`${API_BASE}/api/v1/projects/${loadedProjectId}/quotation/pdf`);
      if (!response.ok) throw new Error("No se pudo descargar el PDF. Actualiza la cotización e intenta de nuevo.");
      const url = URL.createObjectURL(await response.blob());
      const anchor = document.createElement("a");
      anchor.href = url;
      anchor.download = `cotizacion-proyecto-${loadedProjectId}.pdf`;
      document.body.appendChild(anchor);
      anchor.click();
      anchor.remove();
      window.setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch (e) {
      setError(e instanceof Error ? e.message : "Error al descargar");
    } finally { setBusy(null); }
  }
  const pending = quotation?.coverage?.items.filter(item => item.pending.length) ?? [];

  function openPending(elementId: number) {
    const details = document.getElementById(`quote-scope-${elementId}`);
    if (details instanceof HTMLDetailsElement) {
      details.open = true;
      details.querySelector("summary")?.focus();
    } else {
      const coverage = document.getElementById("quote-coverage");
      (coverage?.querySelector("button") ?? coverage)?.focus();
    }
  }

  return (
    <section className="workspace-panel space-y-4">
      {loadedProjectId && <ProjectWorkspaceNav projectId={loadedProjectId} name={quotation?.projectName ?? projectName} current="Cotizaciones" />}
      <div>
        <div className="flex flex-wrap items-center gap-3">
          <h2 className="text-3xl font-bold text-[#172b3a]">Cotización de obra</h2>
          {quotation?.coverage && <span className={`rounded-full px-2.5 py-1 text-sm font-medium ${quotation.coverage.complete
              ? "bg-emerald-50 text-emerald-900" : "bg-amber-100 text-amber-900"}`}>
            {quotation.coverage.complete ? "Completa en su alcance" : "Preliminar"}
          </span>}
        </div>
        {quotation?.coverageScope?.description && <p className="text-slate-600">{quotation.coverageScope.description}</p>}
      </div>
      {busy === "load" && <p role="status">Cargando cotización…</p>}
      {error && <p role="alert" className="rounded-md bg-red-50 p-3 text-red-800">{error}</p>}
      {quotation && <div className="grid gap-4 lg:grid-cols-[minmax(0,1fr)_20rem]">
        <section aria-label="Resumen de cotización" className="min-w-0 space-y-3 rounded-xl border border-stone-200 p-4">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <dl className="max-w-full">
              <dt className="text-sm text-slate-600">{quotation.commercialPricing ? "Total a pagar al contratista" : "Total estimado"}</dt>
              <dd className="break-words text-3xl font-bold tabular-nums sm:text-4xl"><span>{money(quotation.totalCost)}</span> <span className="text-sm">MXN</span></dd>
            </dl>
            {!dirty && <button type="button" disabled={Boolean(busy)}
              className="workspace-primary"
              onClick={() => void downloadPdf()}>{busy === "download" ? "Descargando PDF…" : "Descargar PDF actualizado"}</button>}
          </div>
          <dl className="divide-y divide-stone-200 border-t border-stone-200 text-sm tabular-nums">
            {([
              ["Materiales", quotation.materialCost], ["Mano de obra", quotation.laborCost],
              ["Equipo", quotation.equipmentCost ?? 0], ["Indirectos", quotation.indirectCost],
              ["Subtotal", quotation.subtotal], ["Utilidad", quotation.profitAmount],
            ] as const).map(([label, amount]) => <div className="flex justify-between gap-3 py-2" key={label}>
              <dt>{label}</dt><dd className="text-right font-medium">{money(amount)}</dd>
            </div>)}
          </dl>
          {dirty && <p role="status" className="rounded-md bg-amber-50 p-3 text-sm text-amber-950">
            Tienes cambios sin guardar. Guarda y recalcula para actualizar los totales y descargar el PDF.
          </p>}
        </section>
        <aside aria-label="Pendientes por resolver" className="min-w-0 rounded-xl border border-stone-200 p-4">
          <h3 className="text-lg font-semibold">Pendientes por resolver</h3>
          {pending.length ? <ul className="mt-3 max-h-72 divide-y divide-stone-200 overflow-y-auto">
            {pending.map(item => <li className="space-y-1 py-2 text-sm" key={item.elementId}>
              <p className="font-semibold">{item.work}</p>
              <p className="text-slate-600">{item.location}</p>
              <p className="text-slate-700">{item.pending[0]}{item.pending.length > 1 && ` (+${item.pending.length - 1})`}</p>
              {canEdit && <button type="button" disabled={Boolean(busy)} className="font-medium text-brand-700 underline"
                aria-label={`Ir a la partida ${item.work} en ${item.location}`}
                onClick={() => openPending(item.elementId)}>Ir a la partida</button>}
            </li>)}
          </ul> : <p className="mt-2 text-sm text-slate-600">Sin pendientes por partida.</p>}
          {Boolean(quotation.coverage?.pending.length) && <ul aria-label="Pendientes generales" className="mt-2 list-disc pl-5 text-sm text-slate-700">
            {quotation.coverage?.pending.map(item => <li key={item}>{item}</li>)}
          </ul>}
        </aside>
      </div>}
      {quotation && loadedProjectId && <QuotationStructuralEstimatePanel key={`structural-estimate-${loadedProjectId}`}
        projectId={loadedProjectId} estimateId={params.get("projectId") === String(loadedProjectId)
          ? Number(params.get("structuralEstimateId")) || null : null}
        value={quotation.structuralEstimate ?? null} editable={canEdit}
        blocked={dirty || Boolean(busy)} onSaved={setQuotation} />}
      {!quotation && loadedProjectId && params.get("structuralEstimateId") && <p className="text-sm">
        Guarda una cotización comercial para poder vincular el presupuesto estructural.
      </p>}
      {loadedProjectId && <QuotationReviewPanel key={loadedProjectId} projectId={loadedProjectId} dirty={dirty}
        onOpenPart={quotation && canEdit ? openPending : undefined} />}
      <form
        className="flex flex-wrap items-end gap-3"
        onSubmit={(e) => {
          e.preventDefault();
          void load();
        }}
      >
        {!loadedProjectId && <label>
          ID del proyecto
          <input
            className={input}
            required
            type="number"
            min="1"
            value={projectId}
            disabled={Boolean(busy)}
            onChange={(e) => {
              setProjectId(e.target.value);
              setLoadedProjectId(null);
              setQuotation(null);
            }}
          />
        </label>}
        {!loadedProjectId && <Link className="workspace-secondary" to="/dashboard">Elegir en Proyectos</Link>}
        <button disabled={Boolean(busy) || dirty} className="workspace-secondary">
          Cargar / actualizar
        </button>
      </form>
      {loadedProjectId && canEdit && (
        <form
          className="space-y-3"
          onSubmit={(e) => {
            e.preventDefault();
            void save();
          }}
        >
          {!quotation && <p>La obra aún no tiene cotización. Guarda para crearla.</p>}
          <div className="grid gap-3 sm:grid-cols-3">
            {[
              ["Mano de obra", labor, setLabor],
              ["Indirectos", indirect, setIndirect],
              ["Utilidad %", profit, setProfit],
            ].filter(([label]) => (!scope || label !== "Mano de obra") && (!quotation?.commercialPricing || label === "Mano de obra")).map(([label, value, setter]) => (
              <label key={String(label)}>
                {String(label)}
                <input
                  className={input}
                  type="number"
                  min="0"
                  step="0.01"
                  required
                  disabled={Boolean(busy)}
                  value={String(value)}
                  onChange={(e) =>
                    { (setter as (v: string) => void)(e.target.value); setDirty(true); }
                  }
                />
              </label>
            ))}
          </div>
          {Boolean(quotation?.commercialPricing) && <p>Indirectos, utilidad, descuento e impuestos se editan en Finanzas.</p>}
          {scope && <p className="text-sm">En esta cotización, mano de obra y equipo se calculan por partida. El importe global anterior ({money(quotation?.legacyLaborCost ?? Number(labor))}) queda conservado y no se suma.</p>}
          {quotation && <div id="quote-coverage" tabIndex={-1}>
            <QuotationCoveragePanel quotation={quotation} projectId={loadedProjectId} scope={scope} busy={Boolean(busy)} dirty={dirty} onChange={s => { setScope(s); setDirty(true); }} />
          </div>}
          <label className="block">
            Notas
            <textarea
              className={input}
              value={notes}
              disabled={Boolean(busy)}
              onChange={(e) => { setNotes(e.target.value); setDirty(true); }}
            />
          </label>
          {saveError && <p role="alert" className="rounded-md bg-red-50 p-3 text-red-800">{saveError}</p>}
          <button
            disabled={Boolean(busy)}
            className="workspace-primary"
          >
            {busy === "save" ? "Guardando…" : "Guardar y recalcular"}
          </button>
        </form>
      )}
      {quotation && (
        <>
          <button className="workspace-secondary" aria-expanded={historyOpen} onClick={()=>setHistoryOpen(!historyOpen)}>{historyOpen?"Ocultar historial comercial":"Ver historial comercial"}</button>
          {loadedProjectId && historyOpen && <QuotationHistoryPanel projectId={loadedProjectId} dirty={dirty || Boolean(busy)} canEdit={canEdit} canIssue={role === "OWNER"} basisPending={Boolean(quotation.basisWarnings?.length)} onReload={() => load(String(loadedProjectId))} />}
          {role === "OWNER" && <button className="workspace-secondary" aria-expanded={financeOpen} onClick={()=>setFinanceOpen(!financeOpen)}>{financeOpen?"Ocultar finanzas":"Ver finanzas y cobros"}</button>}
          {loadedProjectId && role === "OWNER" && financeOpen ? <div><CommercialFinancePanel key={loadedProjectId} projectId={loadedProjectId} blocked={dirty || Boolean(busy)}
            onSaved={async()=>setQuotation(await api<Quotation>(`/projects/${loadedProjectId}/quotation`))} /></div> : null}
          {quotation.commercialPricing ? <p>Las listas del cliente y del contratista están separadas en Finanzas.</p> : <>
          <h3 className="text-lg font-semibold">Desglose de materiales</h3>
          <p className="text-sm text-slate-600">Importes en MXN. Los costos corresponden a la estimación guardada. Si cambias precios del catálogo, reestima las habitaciones. Los elementos sin materiales no suman costos.</p>
          {quotation.rooms.length === 0 && <p>No hay habitaciones registradas.</p>}
          {quotation.rooms.map(room => (
            <section key={room.id} className="space-y-3 rounded border border-slate-200 p-4">
              <h4 className="font-semibold">{room.levelName} / {room.name} · Materiales {money(room.materialCost)}</h4>
              {room.elements.length === 0 && <p>Sin elementos de construcción.</p>}
              {room.elements.map(element => (
                <div key={element.id}>
                  <h5 className="font-medium">{element.name} · {element.quantity ?? "—"} {element.unitMeasure} · {money(element.materialCost)}</h5>
                  {element.materials.length === 0 ? <p className="text-sm text-slate-600">Sin materiales asignados.</p> : (
                    <div className="overflow-x-auto" tabIndex={0} role="region" aria-label={`Materiales de ${element.name}`}><table className="w-full text-left text-sm">
                      <caption className="sr-only">Materiales de {element.name}</caption>
                      <thead><tr>{["Material", "Unidad", "Cantidad base", "Merma %", "Cantidad final", "Costo"].map(label => <th scope="col" className="p-2" key={label}>{label}</th>)}</tr></thead>
                      <tbody>{element.materials.map(line => <tr key={line.id} className="border-t border-slate-200">
                        <td className="p-2">{line.name}</td><td className="p-2">{line.unitMeasure}</td>
                        <td className="p-2">{line.requiredQuantity}</td><td className="p-2">{line.wastePercentage ?? 0}</td>
                        <td className="p-2">{line.finalQuantity}</td><td className="p-2">{line.calculatedCost == null ? "Pendiente" : money(line.calculatedCost)}</td>
                      </tr>)}</tbody>
                    </table></div>
                  )}
                </div>
              ))}
            </section>
          ))}
          </>}
        </>
      )}
    </section>
  );
}
