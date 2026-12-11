import { useEffect, useState } from "react";
import { api } from "../services/estimationService";
import { StructuralPreparation } from "./StructuralPreparation";
import type { StructuralRevision } from "../types/structure";
type Target = { target: string; id: number; measure: number | null; unit: string };
type Case = { id: string; name: string; kind: string; sourceId: string };
type Load = { id: string; caseId: string; target: string; targetId: number | null; direction: string; value: string; unit: string; sourceId: string; provenance: string; assumptionReason: string | null };
type Combination = { id: string; name: string; sourceId: string; terms: { caseId: string; factor: string }[] };
type Draft = { ownerIdentity: string; cases: Case[]; loads: Load[]; combinations: Combination[] };
type Package = { id: number; revisionNumber: number; stale: boolean; snapshotHash: string; input: Omit<Draft, "loads" | "combinations"> & { loads: (Omit<Load, "value"> & { value: number })[]; combinations: (Omit<Combination, "terms"> & { terms: { caseId: string; factor: number }[] })[] }; summary: { cases: Resultant[]; combinations: Resultant[]; pending: string[] } };
type Resultant = { id: string; components: Record<string, number>; unit: string };
const cls = "block w-full rounded border p-2 text-sm", btn = "rounded border px-3 py-2 text-sm disabled:opacity-50";
function next(prefix: string, items: { id: string }[]) { let n = 1; while (items.some(i => i.id === `${prefix}-${n}`)) n++; return `${prefix}-${n}`; }
export function StructuralLoads({ projectId, revision }: { projectId: number; revision: StructuralRevision }) {
 const base = `/projects/${projectId}/structural-revisions/${revision.id}/loads`;
 const [targets, setTargets] = useState<Target[]>([]), [history, setHistory] = useState<Package[]>([]), [selected, setSelected] = useState<Package | null>(null);
 const [draft, setDraft] = useState<Draft>({ ownerIdentity: revision.ownerIdentity, cases: [], loads: [], combinations: [] });
 const [busy, setBusy] = useState(true), [error, setError] = useState(""), [message, setMessage] = useState("");
 function copy(p: Package) { setDraft({ ...p.input, loads: p.input.loads.map(l => ({ ...l, value: String(l.value) })), combinations: p.input.combinations.map(c => ({ ...c, terms: c.terms.map(t => ({ ...t, factor: String(t.factor) })) })) }); }
 useEffect(() => { let active = true; Promise.all([api<Target[]>(`${base}/targets`), api<Package[]>(base)]).then(([t, h]) => { if (active) { setTargets(t); setHistory(h); if (h[0]) { copy(h[0]); setSelected(h[0]); } } }).catch(e => { if (active) setError(e.message); }).finally(() => { if (active) setBusy(false); }); return () => { active = false; }; }, [base]);
 async function save() { setBusy(true); setError(""); setMessage(""); try { const p = await api<Package>(base, "POST", { ...draft, expectedRevision: history[0]?.revisionNumber ?? 0, loads: draft.loads.map(l => ({ ...l, value: Number(l.value) })), combinations: draft.combinations.map(c => ({ ...c, terms: c.terms.map(t => ({ ...t, factor: Number(t.factor) })) })) }); setHistory(h => [p, ...h.map(v => ({ ...v, stale: true }))]); setSelected(p); setMessage("Registro de cargas guardado; análisis no ejecutado."); } catch (e) { setError(e instanceof Error ? e.message : "No se pudieron guardar las cargas."); } finally { setBusy(false); } }
 const source = (label: string, value: string, update: (s: string) => void) => <label>{label}<select required className={cls} value={value} onChange={e => update(e.target.value)}><option value="">Seleccionar fuente</option>{revision.input.sources.map(s => <option key={s.id} value={s.id}>{s.id} · {s.title}</option>)}</select></label>;
 const updateLoad = (i: number, change: Partial<Load>) => setDraft({ ...draft, loads: draft.loads.map((l, n) => n === i ? { ...l, ...change } : l) });
 const updateCase = (i: number, change: Partial<Case>) => setDraft({ ...draft, cases: draft.cases.map((c, n) => n === i ? { ...c, ...change } : c) });
 const updateCombination = (i: number, change: Partial<Combination>) => setDraft({ ...draft, combinations: draft.combinations.map((c, n) => n === i ? { ...c, ...change } : c) });
 return <section aria-label="Inventario de cargas" className="space-y-3 rounded-xl bg-white p-4 shadow-sm">
  <h3 className="text-lg font-semibold">Inventario de cargas · captura estructural {revision.revisionNumber}</h3>
  <p>Registra cargas conocidas y combinaciones con fuente. Los muros compartidos y las superficies aparecen una sola vez por cuerpo físico. No ejecuta el análisis del edificio.</p>
  <p className="text-sm">X/Y horizontales; Z vertical positiva hacia arriba. Usa signo negativo hacia abajo. No se agregan peso propio ni factores normativos. Para agregar fuentes, guarda una captura estructural nueva.</p>
  <StructuralPreparation key={`${revision.id}-${revision.stale}-${history[0]?.id ?? "sin-cargas"}`}
    projectId={projectId} revisionId={revision.id} />
  {error && <p role="alert">{error}</p>}{message && <p role="status">{message}</p>}
  {revision.stale && <p>Captura desactualizada: guarda una captura estructural nueva antes de registrar cargas.</p>}
  <form onSubmit={e => { e.preventDefault(); void save(); }}><fieldset disabled={busy || revision.stale} className="space-y-3"><legend>Registro de cargas declaradas</legend>
   <label>Responsable del registro de cargas<input required maxLength={120} className={cls} value={draft.ownerIdentity} onChange={e => setDraft({ ...draft, ownerIdentity: e.target.value })} /></label>
   {draft.cases.map((c, i) => <fieldset key={c.id} className="grid gap-2 border p-3 md:grid-cols-2"><legend>Caso {c.id}</legend>
    <label>Nombre caso {i + 1}<input required maxLength={160} className={cls} value={c.name} onChange={e => updateCase(i, { name: e.target.value })} /></label>
    <label>Tipo caso {i + 1}<select className={cls} value={c.kind} onChange={e => updateCase(i, { kind: e.target.value })}>{Object.entries({ DEAD: "Permanente", LIVE: "Variable", WIND: "Viento", SEISMIC: "Sismo", OTHER: "Otro" }).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select></label>
    {source(`Fuente caso ${i + 1}`, c.sourceId, sourceId => updateCase(i, { sourceId }))}
    <button type="button" className={btn} onClick={() => setDraft({ ...draft, cases: draft.cases.filter((_, n) => n !== i) })}>Quitar caso {c.id}</button>
   </fieldset>)}
   <button type="button" className={btn} disabled={draft.cases.length >= 100} onClick={() => setDraft({ ...draft, cases: [...draft.cases, { id: next("caso", draft.cases), name: "", kind: "DEAD", sourceId: "" }] })}>Agregar caso de carga</button>
   {draft.loads.map((l, i) => <fieldset key={l.id} className="grid gap-2 border p-3 md:grid-cols-2"><legend>Carga {l.id}</legend>
    <label>Caso carga {i + 1}<select required className={cls} value={l.caseId} onChange={e => updateLoad(i, { caseId: e.target.value })}><option value="">Seleccionar caso</option>{draft.cases.map(c => <option key={c.id} value={c.id}>{c.id} · {c.name}</option>)}</select></label>
    <label>Destino carga {i + 1}<select className={cls} value={l.target === "PROJECT" ? "PROJECT" : `${l.target}:${l.targetId}`} onChange={e => { const [target, id] = e.target.value.split(":"); updateLoad(i, { target, targetId: id ? Number(id) : null, unit: target === "WALL" ? "kN/m" : target === "SURFACE" ? "kN/m2" : "kN" }); }}><option value="PROJECT">Fuerza de proyecto; ubicación analítica pendiente</option>{targets.map(t => <option key={`${t.target}:${t.id}`} value={`${t.target}:${t.id}`}>{t.target === "WALL" ? "Muro" : "Superficie"} #{t.id} · {t.measure ?? "sin medida"} {t.unit}</option>)}</select></label>
    <label>Dirección carga {i + 1}<select className={cls} value={l.direction} onChange={e => updateLoad(i, { direction: e.target.value })}>{["X", "Y", "Z"].map(d => <option key={d}>{d}</option>)}</select></label>
    <label>Valor carga {i + 1} ({l.unit})<input required type="number" step="any" className={cls} value={l.value} onChange={e => updateLoad(i, { value: e.target.value })} /></label>
    {source(`Fuente carga ${i + 1}`, l.sourceId, sourceId => updateLoad(i, { sourceId }))}
    <label>Procedencia carga {i + 1}<select className={cls} value={l.provenance} onChange={e => updateLoad(i, { provenance: e.target.value })}><option value="SPECIFIED">Especificada</option><option value="MEASURED">Medida</option><option value="PRELIMINARY_ASSUMPTION">Supuesto preliminar</option></select></label>
    {l.provenance === "PRELIMINARY_ASSUMPTION" && <label>Motivo carga {i + 1}<input required maxLength={1000} className={cls} value={l.assumptionReason ?? ""} onChange={e => updateLoad(i, { assumptionReason: e.target.value })} /></label>}
    <button type="button" className={btn} onClick={() => setDraft({ ...draft, loads: draft.loads.filter((_, n) => n !== i) })}>Quitar carga {l.id}</button>
   </fieldset>)}
   <button type="button" className={btn} disabled={draft.loads.length >= 500} onClick={() => setDraft({ ...draft, loads: [...draft.loads, { id: next("carga", draft.loads), caseId: "", target: "PROJECT", targetId: null, direction: "Z", value: "", unit: "kN", sourceId: "", provenance: "SPECIFIED", assumptionReason: null }] })}>Agregar carga declarada</button>
   {draft.combinations.map((c, i) => <fieldset key={c.id} className="space-y-2 border p-3"><legend>Combinación {c.id}</legend>
    <label>Nombre combinación {i + 1}<input required maxLength={160} className={cls} value={c.name} onChange={e => updateCombination(i, { name: e.target.value })} /></label>
    {source(`Fuente combinación ${i + 1}`, c.sourceId, sourceId => updateCombination(i, { sourceId }))}
    {draft.cases.map(v => <label key={v.id}>Factor {v.id} en combinación {i + 1}<input type="number" step="any" min={-100} max={100} className={cls} value={c.terms.find(t => t.caseId === v.id)?.factor ?? ""} onChange={e => { const terms = c.terms.filter(t => t.caseId !== v.id); if (e.target.value !== "") terms.push({ caseId: v.id, factor: e.target.value }); updateCombination(i, { terms }); }} /></label>)}
    <p className="text-sm">En blanco omite el caso. Quita referencias a casos eliminados antes de guardar.</p>
    <button type="button" className={btn} onClick={() => setDraft({ ...draft, combinations: draft.combinations.filter((_, n) => n !== i) })}>Quitar combinación {c.id}</button>
   </fieldset>)}
   <button type="button" className={btn} disabled={draft.combinations.length >= 100} onClick={() => setDraft({ ...draft, combinations: [...draft.combinations, { id: next("combinacion", draft.combinations), name: "", sourceId: "", terms: [] }] })}>Agregar combinación declarada</button>
   <div><button className={btn}>Guardar registro de cargas</button></div>
  </fieldset></form>
  <button className={btn} disabled={busy} onClick={async () => { setBusy(true); setError(""); try { const h = await api<Package[]>(base); setHistory(h); setSelected(p => h.find(v => v.id === p?.id) ?? null); } catch (e) { setError(e instanceof Error ? e.message : "No se pudo recargar."); } finally { setBusy(false); } }}>Recargar registros de cargas</button>
  {history.map(p => <button className={btn} key={p.id} onClick={() => setSelected(p)}>Cargas v{p.revisionNumber} · {p.stale || revision.stale ? "desactualizadas" : "vigentes"}</button>)}
  {selected && <div className="space-y-2"><h4 className="font-semibold">Sumas de fuerzas declaradas (kN)</h4><p>No son reacciones ni esfuerzos. No incluyen momentos o cargas no registradas.</p>
   {[...selected.summary.cases.map(c => ({ ...c, type: "Caso" })), ...selected.summary.combinations.map(c => ({ ...c, type: "Combinación" }))].map(c => <p key={`${c.type}:${c.id}`}>{c.type} {c.id}: {Object.entries(c.components).map(([d, v]) => `${d} = ${v} kN`).join("; ") || "sin cargas declaradas"}</p>)}
   <ul>{selected.summary.pending.map(p => <li key={p}>{p}</li>)}</ul><p className="break-all text-xs">Huella: {selected.snapshotHash}. Análisis: no ejecutado; sin revisión profesional.</p>
   <button className={btn} onClick={() => copy(selected)}>Copiar registro de cargas al formulario</button>
   <button className={btn} onClick={() => { const url = URL.createObjectURL(new Blob([JSON.stringify(selected, null, 2)], { type: "application/json" })); const a = document.createElement("a"); a.href = url; a.download = `cargas-${projectId}-${revision.id}-v${selected.revisionNumber}.json`; a.click(); URL.revokeObjectURL(url); }}>Descargar registro de cargas</button>
  </div>}
 </section>;
}
