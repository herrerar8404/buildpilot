import { useEffect, useState } from "react";
import { PreliminaryLayoutPanel } from "./PreliminaryLayoutPanel";
import { FrameDossierPanel } from "./FrameDossierPanel";
import { MasonryDossierPanel } from "./MasonryDossierPanel";
import { StructuralLoads } from "./StructuralLoads";
import { Link } from "react-router-dom";
import { api } from "../services/estimationService";
import type { StructuralField, StructuralInput, StructuralMeasurement, StructuralRevision, StructuralSource, StructuralSystem } from "../types/structure";
const inputClass = "block w-full rounded border border-slate-300 p-2 text-sm";
const buttonClass = "rounded border border-slate-300 px-3 py-2 text-sm disabled:opacity-50";
type Draft = Omit<StructuralInput, "expectedRevision" | "measurements"> & { measurements: (Omit<StructuralMeasurement, "value"> & { value: string })[] };
const empty: Draft = { ownerIdentity: "", system: "CM1", declaredLevels: 1, occupancy: "", location: "", jurisdiction: null, preferences: null, sources: [], measurements: [] };
export function StructuralDossier({ projectId, contextRevision = 0 }: { projectId: number; contextRevision?: number }) {
  const [history, setHistory] = useState<StructuralRevision[]>([]), [fields, setFields] = useState<StructuralField[]>([]);
  const [draft, setDraft] = useState<Draft>(empty), [selected, setSelected] = useState<StructuralRevision | null>(null);
  const [busy, setBusy] = useState(true), [error, setError] = useState(""), [message, setMessage] = useState("");
  function copy(r: StructuralRevision) { setDraft({ ...r.input, measurements: r.input.measurements.map(m => ({ ...m, value: String(m.value) })) }); }
  useEffect(() => {
    let active = true; setBusy(true); setError(""); setMessage(""); setSelected(null); setHistory([]); setDraft(empty);
    Promise.all([api<StructuralRevision[]>(`/projects/${projectId}/structural-revisions`), api<StructuralField[]>(`/projects/${projectId}/structural-revisions/fields`)])
      .then(([revisions, definitions]) => { if (active) { setHistory(revisions); setFields(definitions); if (revisions[0]) { copy(revisions[0]); setSelected(revisions[0]); } } })
      .catch(e => { if (active) setError(e.message); }).finally(() => { if (active) setBusy(false); });
    return () => { active = false; };
  }, [projectId]);
  async function refresh() { setBusy(true); setError(""); try { const revisions = await api<StructuralRevision[]>(`/projects/${projectId}/structural-revisions`); setHistory(revisions); setSelected(previous => revisions.find(r => r.id === previous?.id) ?? null); } catch (e) { setError(e instanceof Error ? e.message : "No se pudo cargar el historial."); } finally { setBusy(false); } }
  useEffect(() => { if (contextRevision > 0) void refresh(); }, [contextRevision]);
  async function save() {
    setBusy(true); setError(""); setMessage("");
    try {
      const payload: StructuralInput = { ...draft, expectedRevision: history[0]?.revisionNumber ?? 0, measurements: draft.measurements.map(m => ({ ...m, value: Number(m.value) })) };
      const revision = await api<StructuralRevision>(`/projects/${projectId}/structural-revisions`, "POST", payload);
      setHistory(previous => [revision, ...previous.map(r => ({ ...r, stale: true }))]); setSelected(revision);
      setMessage(`Versión ${revision.revisionNumber} guardada. No se ejecutó ni aprobó un cálculo estructural.`);
    } catch (e) { setError(e instanceof Error ? e.message : "No se pudo guardar la versión."); }
    finally { setBusy(false); }
  }
  function source(index: number, change: Partial<StructuralSource>) { setDraft({ ...draft, sources: draft.sources.map((s, i) => i === index ? { ...s, ...change } : s) }); }
  function measurement(index: number, change: Partial<Draft["measurements"][number]>) { setDraft({ ...draft, measurements: draft.measurements.map((m, i) => i === index ? { ...m, ...change } : m) }); }
  function download(revision: StructuralRevision) { const url = URL.createObjectURL(new Blob([JSON.stringify(revision, null, 2)], { type: "application/json" })); const a = document.createElement("a"); a.href = url; a.download = `estructura-${projectId}-v${revision.revisionNumber}.json`; a.click(); URL.revokeObjectURL(url); }
  const definitions = fields.filter(f => f.systems.includes(draft.system));
  return <section aria-label="Datos y versiones estructurales" className="space-y-4">
    <header className="rounded-xl bg-white p-4 shadow-sm">
      <h2 className="text-xl font-semibold">Datos y versiones estructurales</h2>
      <p>Proyecto #{projectId}. Captura medidas y fuentes para preparar el análisis. Un borrador o propuesta preliminar no significa cálculo ejecutado ni cumplimiento.</p>
      <p className="text-sm text-slate-600">La jurisdicción propuesta no activa una norma. La revisión profesional requiere identidad y permiso; esta captura local queda sin revisar.</p>
      <Link className="text-blue-700 underline" to={`/floor-plan/${projectId}`}>Volver al plano</Link>
    </header>
    {error && <p role="alert" className="rounded bg-red-50 p-3 text-red-700">{error}</p>}
    {message && <p role="status" className="rounded bg-green-50 p-3">{message}</p>}
    <form className="space-y-3 rounded-xl bg-white p-4 shadow-sm" onSubmit={e => { e.preventDefault(); void save(); }}>
      <fieldset disabled={busy} className="space-y-3">
        <legend className="text-lg font-semibold">Nueva captura inmutable</legend>
        <p className="text-sm">Al guardar se toma una copia del plano actual y de estos datos. Cada guardado crea una versión nueva; revisa las fuentes y supuestos después de cambiar el plano. Los datos desconocidos se dejan pendientes.</p>
        <div className="grid gap-3 md:grid-cols-2">
          <label>Responsable de captura (uso local)<input required maxLength={120} className={inputClass} value={draft.ownerIdentity} onChange={e => setDraft({ ...draft, ownerIdentity: e.target.value })} /></label>
          <label>Sistema propuesto<select className={inputClass} value={draft.system} onChange={e => { const system = e.target.value as StructuralSystem; if (draft.measurements.some(m => !fields.some(f => f.key === m.key && f.systems.includes(system)))) { setError("Conserva tus datos: quita explícitamente las propiedades incompatibles antes de cambiar de sistema."); return; } setDraft({ ...draft, system }); setError(""); }}><option value="CM1">Mampostería confinada</option><option value="RC1">Marcos de concreto armado</option><option value="MX1">Mixto: mampostería y marcos</option></select></label>
          <label>Niveles declarados<select className={inputClass} value={draft.declaredLevels} onChange={e => setDraft({ ...draft, declaredLevels: Number(e.target.value) })}><option value={1}>Un nivel</option><option value={2}>Dos niveles</option></select></label>
          <label>Uso y ocupación<input required maxLength={200} className={inputClass} value={draft.occupancy} onChange={e => setDraft({ ...draft, occupancy: e.target.value })} /></label>
          <label>Ubicación del proyecto<input required maxLength={500} className={inputClass} value={draft.location} onChange={e => setDraft({ ...draft, location: e.target.value })} /></label>
          <label>Jurisdicción propuesta (opcional)<input maxLength={200} className={inputClass} value={draft.jurisdiction ?? ""} onChange={e => setDraft({ ...draft, jurisdiction: e.target.value || null })} /></label>
        </div>
        <label>Preferencias y restricciones<textarea maxLength={2000} className={inputClass} value={draft.preferences ?? ""} onChange={e => setDraft({ ...draft, preferences: e.target.value || null })} /></label>
        <p className="text-sm">La compatibilidad normativa usa la ubicación estructurada guardada del proyecto. Los textos libres de esta captura se conservan como referencia y no sustituyen su perfil.</p>
        <h3 className="font-semibold">Fuentes de los datos</h3>
        {draft.sources.map((s, index) => <fieldset key={index} className="grid gap-2 rounded border p-3 md:grid-cols-2"><legend>Fuente {index + 1}</legend>
          <label>Identificador interno fuente {index + 1}<input required className={inputClass} maxLength={80} value={s.id} onChange={e => source(index, { id: e.target.value })} /></label>
          <label>Título fuente {index + 1}<input required className={inputClass} maxLength={160} value={s.title} onChange={e => source(index, { title: e.target.value })} /></label>
          <label>Documento o referencia fuente {index + 1}<input required className={inputClass} maxLength={2000} value={s.reference} onChange={e => source(index, { reference: e.target.value })} /></label>
          <label>Revisión del documento fuente {index + 1}<input className={inputClass} maxLength={120} value={s.revision ?? ""} onChange={e => source(index, { revision: e.target.value || null })} /></label>
          <label>SHA-256 declarado fuente {index + 1} (opcional)<input className={inputClass} pattern="[a-fA-F0-9]{64}" value={s.sha256 ?? ""} onChange={e => source(index, { sha256: e.target.value || null })} /></label>
          <button className={buttonClass} type="button" onClick={() => setDraft({ ...draft, sources: draft.sources.filter((_, i) => i !== index) })}>Quitar fuente {index + 1}</button>
        </fieldset>)}
        <button type="button" className={buttonClass} disabled={draft.sources.length >= 100} onClick={() => { let next = 1; while (draft.sources.some(s => s.id === `fuente-${next}`)) next++; setDraft({ ...draft, sources: [...draft.sources, { id: `fuente-${next}`, title: "", reference: "", revision: null, sha256: null }] }); }}>Agregar fuente</button>
        <h3 className="font-semibold">Propiedades conocidas</h3>
        <p className="text-sm">Los valores se capturan en la unidad indicada; no hay conversiones ocultas. La referencia y su huella son declaradas por quien captura, sin verificación documental automática.</p>
        {draft.measurements.map((m, index) => <fieldset key={index} className="grid gap-2 rounded border p-3 md:grid-cols-2"><legend>Dato {index + 1}</legend>
          <label>Propiedad dato {index + 1}<select className={inputClass} value={m.key} onChange={e => measurement(index, { key: e.target.value, unit: definitions.find(f => f.key === e.target.value)?.unit ?? "" })}>{definitions.map(f => <option key={f.key} value={f.key}>{f.label}</option>)}</select></label>
          <label>Valor dato {index + 1} ({m.unit})<input required type="number" step="any" min={definitions.find(f => f.key === m.key)?.positive ? "0.00000001" : "0"} className={inputClass} value={m.value} onChange={e => measurement(index, { value: e.target.value })} /></label>
          <label>Procedencia dato {index + 1}<select className={inputClass} value={m.provenance} onChange={e => measurement(index, { provenance: e.target.value as StructuralMeasurement["provenance"] })}><option value="MEASURED">Medido, con fuente</option><option value="SPECIFIED">Especificado, con fuente</option><option value="PRELIMINARY_ASSUMPTION">Supuesto preliminar explícito</option></select></label>
          <label>Fuente dato {index + 1}<select required className={inputClass} value={m.sourceId} onChange={e => measurement(index, { sourceId: e.target.value })}><option value="">Seleccionar fuente</option>{draft.sources.map((s, i) => <option key={i} value={s.id}>{s.id} · {s.title}</option>)}</select></label>
          {m.provenance === "PRELIMINARY_ASSUMPTION" && <label>Motivo del supuesto dato {index + 1}<textarea required maxLength={1000} className={inputClass} value={m.assumptionReason ?? ""} onChange={e => measurement(index, { assumptionReason: e.target.value || null })} /></label>}
          <p className="text-sm">Destino: {m.subject === "PROJECT" ? "proyecto completo" : `${m.subject} #${m.subjectId}`}. Registrado por el responsable de esta captura.</p>
          <button type="button" className={buttonClass} onClick={() => setDraft({ ...draft, measurements: draft.measurements.filter((_, i) => i !== index) })}>Quitar dato {index + 1}</button>
        </fieldset>)}
        <button type="button" className={buttonClass} disabled={!definitions.length || draft.measurements.length >= 300} onClick={() => setDraft({ ...draft, measurements: [...draft.measurements, { key: definitions[0].key, unit: definitions[0].unit, value: "", subject: "PROJECT", subjectId: null, provenance: "SPECIFIED", sourceId: "", assumptionReason: null }] })}>Agregar dato conocido</button>
        <div><button className={buttonClass}>Guardar nueva versión estructural</button></div>
      </fieldset>
    </form>
    <section aria-label="Historial estructural" className="space-y-3 rounded-xl bg-white p-4 shadow-sm">
      <h3 className="text-lg font-semibold">Historial estructural</h3>
      <button className={buttonClass} disabled={busy} onClick={() => void refresh()}>Recargar historial</button>
      {!history.length && <p>No hay versiones estructurales guardadas.</p>}
      {history.map(r => <button className={buttonClass} key={r.id} disabled={busy} onClick={() => { setSelected(r); setMessage(""); }}>Versión {r.revisionNumber} · {r.stale ? "desactualizada" : "captura vigente"} · {r.ownerIdentity}</button>)}
      {selected && <div className="space-y-2 rounded border p-3">
        <h4 className="font-semibold">Detalle de versión {selected.revisionNumber}</h4>
        <p>{selected.stale ? "Desactualizada" : "Captura vigente"}. {selected.stage === "PRELIMINARY_PROPOSAL" ? "Propuesta preliminar con supuestos" : "Borrador arquitectónico"}. Cálculo: no ejecutado. Revisión profesional: sin revisar.</p>
        <p className="break-all text-xs">Huella de instantánea: {selected.snapshotHash}</p>
        <p className="text-sm">Registrada por {selected.ownerIdentity} el {new Date(selected.createdAt).toLocaleString()}.</p>
        <ul>{selected.pending.map((p, i) => <li key={i} className="text-sm text-amber-900">{p}</li>)}</ul>
        <button className={buttonClass} onClick={() => { copy(selected); setMessage("Datos copiados al formulario; revisa su vigencia y fuentes antes de crear otra versión."); }}>Copiar datos a nueva captura</button>
        <button className={buttonClass} onClick={() => download(selected)}>Descargar instantánea JSON</button>
      </div>}
    </section>
    {selected && (selected.input.system === "RC1" || selected.input.system === "MX1")
      && <PreliminaryLayoutPanel key={`layout-${selected.id}`} projectId={projectId} revision={selected} />}
    {selected && <StructuralLoads key={`loads-${selected.id}`} projectId={projectId} revision={selected} />}
    {selected && (selected.input.system === "RC1" || selected.input.system === "MX1")
      && <FrameDossierPanel key={`frames-${selected.id}`} projectId={projectId} revision={selected} />}
    {selected && <MasonryDossierPanel key={`masonry-${selected.id}`} projectId={projectId} revision={selected} />}
  </section>;
}
