import { Link } from "react-router-dom";
import { RecipeReport } from "./RecipeReport";
import type { Quotation, QuoteCoverageScope, QuoteCoverageEntry, QuoteResource } from "../services/estimationService";

const label = {
  UNDEFINED: "Pendiente de definir", PENDING: "Pendiente de presupuestar", QUOTED: "Presupuestado",
  EXCLUDED: "Excluido", NOT_APPLICABLE: "No aplica",
};
const field = "workspace-input";
const defaultResource: QuoteResource = { required: null, quantity: null, unit: null, unitPrice: null };
const pick = (b: boolean | null | undefined) => b == null ? "" : String(b);
const choice = (s: string) => s === "" ? null : s === "true";
const numeric = (s: string) => s === "" ? null : Number(s);

function Applicability({ name, selected, onChange }: {
  name: string; selected: boolean | null | undefined; onChange: (value: boolean | null) => void;
}) {
  return <label>{name}<select className={field} value={pick(selected)} onChange={e => onChange(choice(e.target.value))}>
    <option value="">Pendiente de definir</option><option value="true">Requerido</option><option value="false">No requerido</option>
  </select></label>;
}

function ResourceFields({ name, value, update }: { name: string; value: QuoteResource | null | undefined; update: (r: QuoteResource) => void }) {
  const r = value ?? defaultResource;
  return <div className="space-y-1">
    <Applicability name={name} selected={r.required} onChange={required => update({ ...r, required })} />
    {r.required && <div className="grid gap-1 lg:grid-cols-3">
      <label>Cantidad ({name})<input className={field} type="number" step="0.0001" min="0" value={r.quantity ?? ""} onChange={e => update({ ...r, quantity: numeric(e.target.value) })} /></label>
      <label>Unidad ({name})<input className={field} maxLength={35} value={r.unit ?? ""} onChange={e => update({ ...r, unit: e.target.value })} /></label>
      <label>Tarifa ({name})<input className={field} type="number" step="0.01" min="0" value={r.unitPrice ?? ""} onChange={e => update({ ...r, unitPrice: numeric(e.target.value) })} /></label>
    </div>}
  </div>;
}

export function QuotationCoveragePanel({ quotation, projectId, scope, onChange, busy, dirty }: {
  quotation: Quotation; projectId: number; scope: QuoteCoverageScope | null; onChange: (s: QuoteCoverageScope) => void; busy: boolean; dirty: boolean;
}) {
  const persisted = quotation.coverage;
  const inventory = quotation.coverageInventory ?? quotation.rooms;
  const report = new Map(persisted?.items.map(i => [i.elementId, i]));
  const entryMap = new Map(scope?.entries.map(i => [i.elementId, i]));
  function changeEntry(id: number, entry?: QuoteCoverageEntry) {
    if (!scope) return;
    const next = scope.entries.filter(e => e.elementId !== id);
    onChange({ ...scope, entries: entry ? [...next, entry] : next });
  }

  return <fieldset className="space-y-3 rounded border border-slate-200 p-3" disabled={busy}>
    <legend className="px-1 font-semibold">Alcance y cobertura</legend>
    <p aria-live="polite" className="font-medium">{persisted?.complete ? "Completa dentro del alcance guardado" : "Cotización preliminar"}</p>
    <p className="text-sm">La cobertura no implica revisión estructural ni que se cotice toda la obra.</p>
    {persisted?.pending.length ? <ul className="list-disc pl-5 text-sm">{persisted.pending.map(i => <li key={i}>{i}</li>)}</ul> : null}
    {!scope ? <button type="button" className="workspace-secondary" onClick={() => onChange({description:"",entries:[]})}>Definir alcance y trabajos</button> : <>
      <label className="block">Alcance de la cotización<textarea className={field} maxLength={2000} value={scope.description ?? ""} placeholder="Ej.: solo muros; acabados excluidos" onChange={e => onChange({...scope, description: e.target.value})} /></label>
      <p className="text-sm">Clasifica cada elemento y declara qué recursos necesita. Las partidas excluidas o no aplicables no se cobran.</p>
      {inventory.flatMap(room => room.elements.map(element => {
        const entry = entryMap.get(element.id);
        const saved = report.get(element.id);
        const patch = (p: Partial<QuoteCoverageEntry>) => { if (entry) changeEntry(element.id,{...entry,...p}); };
        return <details id={`quote-scope-${element.id}`} key={element.id} className="space-y-2 rounded border p-2">
          <summary className="cursor-pointer">{room.levelName} / {room.name} / {element.name} · {saved ? label[saved.status] : label.UNDEFINED} (guardado)</summary>
          {saved?.pending.length ? <ul className="list-disc pl-5 text-sm">{saved.pending.map((problem,i) => <li key={i}>{problem}</li>)}</ul> : null}
          <div className="space-y-2 pt-2">
            <label>Clasificación de {element.name}<select className={field} value={entry?.disposition ?? ""} onChange={e => {
              const disposition = e.target.value as QuoteCoverageEntry["disposition"] | "";
              changeEntry(element.id, disposition ? { ...entry, elementId:element.id, disposition, basisQuantity:element.quantity } : undefined);
            }}><option value="">Pendiente de definir</option><option value="INCLUDED">Incluido</option><option value="EXCLUDED">Excluido</option><option value="NOT_APPLICABLE">No aplica</option></select></label>
            {entry?.disposition === "INCLUDED" && <>
              <p className="text-sm">Cantidad actual: {element.quantity ?? "pendiente"} {element.unitMeasure ?? ""}. {element.materials.length} materiales asignados.</p>
              {entry.basisQuantity !== element.quantity && <button type="button" className="rounded border px-2 py-1" onClick={() => patch({basisQuantity:element.quantity})}>Confirmar la cantidad actual</button>}
              {element.recipe && <><p>Receta: {element.recipe.snapshot.definition.name} · versión #{element.recipe.snapshot.versionId}. Sus recursos ya están contabilizados.</p><RecipeReport report={element.recipe.snapshot.report}/></>}
              {!element.recipe && <Applicability name="Materiales" selected={entry.materialsRequired} onChange={materialsRequired => patch({materialsRequired})} />}
              {entry.materialsRequired && !element.recipe && !element.materials.length && (dirty ? (
                <p className="text-sm text-slate-700">Guarda el alcance para abrir esta partida en Presupuesto.</p>
              ) : (
                <Link className="inline-block font-medium text-brand-700 underline"
                  to={`/operations?projectId=${projectId}&elementId=${element.id}`}>Asignar materiales en Presupuesto</Link>
              ))}
              <div className="grid gap-2 sm:grid-cols-2">
                <ResourceFields name={element.recipe ? "Mano de obra adicional a la receta" : "Mano de obra"} value={entry.labor} update={labor => patch({labor})} />
                <ResourceFields name={element.recipe ? "Equipo adicional a la receta" : "Equipo"} value={entry.equipment} update={equipment => patch({equipment})} />
              </div>
            </>}
            {entry && entry.disposition !== "INCLUDED" && <label>Motivo<input className={field} maxLength={500} value={entry.reason ?? ""} onChange={e => patch({reason:e.target.value})} /></label>}
          </div>
        </details>;
      }))}
    </>}
  </fieldset>;
}
