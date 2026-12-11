import { useEffect, useState } from "react";
import { api } from "../services/estimationService";
import type { StructuralRevision } from "../types/structure";
type Wall = { id: number; levelId: number; structuralRole: string; openings: number };
type Origin = { sourceId: string; provenance: string; assumptionReason: string | null };
type Panel = Origin & { wallId: number; pieceSpecification: string | null; mortarSpecification: string | null; assemblyReference: string | null; slabConnection: string | null; foundationConnection: string | null };
type Point<T> = { x: T; y: T; z: T };
type Axis<T> = { start: Point<T>; end: Point<T> };
type Member = Origin & { physicalId: string; kind: string; wallIds: number[]; length: string; sectionWidth: string; sectionDepth: string; axis: Axis<string> | null; detailReference: string | null };
type Draft = { ownerIdentity: string; panels: Panel[]; confinement: Member[] };
type Record = { id: number; revisionNumber: number; loadPackageId: number | null; stale: boolean; snapshotHash: string; input: Omit<Draft, "confinement"> & { confinement: (Omit<Member, "length" | "sectionWidth" | "sectionDepth" | "axis"> & { length: number | null; sectionWidth: number | null; sectionDepth: number | null; axis?: Axis<number> | null })[] }; report: { panels: { wallId: number; missingCapture: string[] }[]; pending: string[] } };
const cls = "block w-full rounded border p-2 text-sm", btn = "rounded border px-3 py-2 text-sm disabled:opacity-50";
const origin: Origin = { sourceId: "", provenance: "SPECIFIED", assumptionReason: null };
const coordinates = ["x", "y", "z"] as const;
const endpoints = [["start", "Inicio"], ["end", "Fin"]] as const;
const mapPoint = <T, U>(point: Point<T>, convert: (value: T) => U): Point<U> => ({
 x: convert(point.x), y: convert(point.y), z: convert(point.z),
});
const mapAxis = <T, U>(axis: Axis<T>, convert: (value: T) => U): Axis<U> => ({
 start: mapPoint(axis.start, convert), end: mapPoint(axis.end, convert),
});
const formatPoint = ({ x, y, z }: Point<number>) => `(${x}, ${y}, ${z})`;
export function MasonryDossierPanel({ projectId, revision }: { projectId: number; revision: StructuralRevision }) {
 const base = `/projects/${projectId}/structural-revisions/${revision.id}`;
 const [walls, setWalls] = useState<Wall[]>([]), [history, setHistory] = useState<Record[]>([]), [selected, setSelected] = useState<Record | null>(null), [loadId, setLoadId] = useState<number | null>(null);
 const [draft, setDraft] = useState<Draft>({ ownerIdentity: revision.ownerIdentity, panels: [], confinement: [] });
 const [busy, setBusy] = useState(true), [error, setError] = useState(""), [message, setMessage] = useState("");
 function copy(r: Record) { setDraft({ ...r.input, confinement: r.input.confinement.map(c => ({ ...c, length: c.length == null ? "" : String(c.length), sectionWidth: c.sectionWidth == null ? "" : String(c.sectionWidth), sectionDepth: c.sectionDepth == null ? "" : String(c.sectionDepth), axis: c.axis ? mapAxis(c.axis, String) : null })) }); }
 useEffect(() => { let active = true; Promise.all([api<Wall[]>(`${base}/masonry/walls`), api<Record[]>(`${base}/masonry`), api<{ id: number }[]>(`${base}/loads`)]).then(([w, h, l]) => { if (active) { setWalls(w); setHistory(h); setLoadId(l[0]?.id ?? null); if (h[0]) { copy(h[0]); setSelected(h[0]); } } }).catch(e => { if (active) setError(e.message); }).finally(() => { if (active) setBusy(false); }); return () => { active = false; }; }, [base]);
 const updatePanel = (i: number, change: Partial<Panel>) => setDraft({ ...draft, panels: draft.panels.map((p, n) => n === i ? { ...p, ...change } : p) });
 const updateMember = (i: number, change: Partial<Member>) => setDraft({ ...draft, confinement: draft.confinement.map((c, n) => n === i ? { ...c, ...change } : c) });
 function provenance(label: string, value: Origin, update: (v: Partial<Origin>) => void) { return <>
  <label>Fuente {label}<select required className={cls} value={value.sourceId} onChange={e => update({ sourceId: e.target.value })}><option value="">Seleccionar fuente</option>{revision.input.sources.map(s => <option key={s.id} value={s.id}>{s.id} · {s.title}</option>)}</select></label>
  <label>Procedencia {label}<select className={cls} value={value.provenance} onChange={e => update({ provenance: e.target.value })}><option value="SPECIFIED">Especificada</option><option value="MEASURED">Medida</option><option value="PRELIMINARY_ASSUMPTION">Supuesto preliminar</option></select></label>
  {value.provenance === "PRELIMINARY_ASSUMPTION" && <label>Motivo {label}<input required maxLength={1000} className={cls} value={value.assumptionReason ?? ""} onChange={e => update({ assumptionReason: e.target.value })} /></label>}
 </>; }
 async function save() { setBusy(true); setError(""); setMessage(""); try { const r = await api<Record>(`${base}/masonry`, "POST", { ...draft, expectedRevision: history[0]?.revisionNumber ?? 0, expectedLoadPackageId: loadId, confinement: draft.confinement.map(c => ({ ...c, length: c.length === "" ? null : Number(c.length), sectionWidth: c.sectionWidth === "" ? null : Number(c.sectionWidth), sectionDepth: c.sectionDepth === "" ? null : Number(c.sectionDepth), axis: c.axis ? mapAxis(c.axis, Number) : null })) }); setHistory(h => [r, ...h.map(v => ({ ...v, stale: true }))]); setSelected(r); setMessage("Expediente guardado; diseño y capacidad sin comprobar."); } catch (e) { setError(e instanceof Error ? e.message : "No se pudo guardar el expediente."); } finally { setBusy(false); } }
 if (revision.input.system === "RC1") return <p className="rounded bg-white p-4">El expediente de mampostería corresponde a CM1 o a la parte de mampostería de MX1.</p>;
 return <section aria-label="Expediente de mampostería" className="space-y-3 rounded-xl bg-white p-4 shadow-sm">
  <h3 className="text-lg font-semibold">Expediente de mampostería confinada</h3><p>Captura el sistema especificado: pieza, mortero, ensamblaje, castillos, cadenas y conexiones. Los datos desconocidos quedan pendientes. Registrar un detalle no comprueba su suficiencia ni propone armado.</p>
  <p className="text-sm">Un muro compartido tiene una sola ficha. Un castillo o cadena que atienda varios muros se registra una vez y se vincula a todos. No se integra al presupuesto ni genera cantidades o elementos automáticamente.</p>
  {error && <p role="alert">{error}</p>}{message && <p role="status">{message}</p>}
  <p>Inventario de cargas vinculado al guardar: {loadId ? `registro #${loadId}` : "pendiente"}. Recarga el expediente si acabas de guardar cargas.</p>
  {revision.stale && <p>Captura estructural desactualizada; crea una nueva antes de guardar el expediente.</p>}
  <form onSubmit={e => { e.preventDefault(); void save(); }}><fieldset disabled={busy || revision.stale} className="space-y-3"><legend>Datos declarados del sistema</legend>
   <label>Responsable del expediente<input required maxLength={120} className={cls} value={draft.ownerIdentity} onChange={e => setDraft({ ...draft, ownerIdentity: e.target.value })} /></label>
   {draft.panels.map((p, i) => <fieldset key={p.wallId} className="grid gap-2 border p-3 md:grid-cols-2"><legend>Muro #{p.wallId}</legend>
    {([['pieceSpecification', 'Especificación de pieza'], ['mortarSpecification', 'Especificación de mortero'], ['assemblyReference', 'Referencia de ensamblaje o ensayo'], ['slabConnection', 'Conexión con losa'], ['foundationConnection', 'Conexión con cimentación']] as const).map(([key, label]) => <label key={key}>{label} muro {p.wallId}<textarea maxLength={key === 'slabConnection' || key === 'foundationConnection' ? 2000 : 1000} className={cls} value={p[key] ?? ""} onChange={e => updatePanel(i, { [key]: e.target.value || null })} /></label>)}
    {provenance(`muro ${p.wallId}`, p, v => updatePanel(i, v))}
    <button type="button" className={btn} onClick={() => setDraft({ ...draft, panels: draft.panels.filter((_, n) => n !== i) })}>Quitar ficha muro {p.wallId}</button>
   </fieldset>)}
   <label>Agregar ficha de muro físico<select className={cls} value="" disabled={draft.panels.length >= 500} onChange={e => { if (e.target.value) setDraft({ ...draft, panels: [...draft.panels, { ...origin, wallId: Number(e.target.value), pieceSpecification: null, mortarSpecification: null, assemblyReference: null, slabConnection: null, foundationConnection: null }] }); }}><option value="">Seleccionar muro</option>{walls.filter(w => !draft.panels.some(p => p.wallId === w.id)).map(w => <option key={w.id} value={w.id}>Muro #{w.id} · planta #{w.levelId} · {w.openings} aberturas · {w.structuralRole}</option>)}</select></label>
   {draft.confinement.map((c, i) => <fieldset key={i} className="grid gap-2 border p-3 md:grid-cols-2"><legend>Confinamiento {i + 1}</legend>
    <label>Identidad física confinamiento {i + 1}<input required maxLength={80} className={cls} value={c.physicalId} onChange={e => updateMember(i, { physicalId: e.target.value })} /></label>
    <label>Función confinamiento {i + 1}<select className={cls} value={c.kind} onChange={e => updateMember(i, { kind: e.target.value })}><option value="CASTILLO">Castillo</option><option value="CADENA">Cadena</option></select></label>
    <fieldset><legend>Muros vinculados confinamiento {i + 1}</legend>{draft.panels.map(p => <label key={p.wallId} className="block"><input type="checkbox" checked={c.wallIds.includes(p.wallId)} onChange={e => updateMember(i, { wallIds: e.target.checked ? [...c.wallIds, p.wallId] : c.wallIds.filter(id => id !== p.wallId) })} />Muro #{p.wallId}</label>)}</fieldset>
    {([['length', 'Longitud'], ['sectionWidth', 'Ancho de sección'], ['sectionDepth', 'Peralte de sección']] as const).map(([key, label]) => <label key={key}>{label} confinamiento {i + 1} (m)<input type="number" step="any" min="0.00000001" className={cls} value={c[key]} onChange={e => updateMember(i, { [key]: e.target.value })} /></label>)}
    <fieldset className="space-y-2 md:col-span-2">
     <legend>Ubicación del eje del confinamiento {i + 1}</legend>
     <label><input type="checkbox" checked={c.axis !== null} onChange={e => updateMember(i, {
       axis: e.target.checked ? { start: { x: "", y: "", z: "" }, end: { x: "", y: "", z: "" } } : null,
     })} /> Registrar ubicación del eje {i + 1}</label>
     {c.axis && <>
      <p className="text-sm">Usa metros. X e Y siguen el origen del plano. Z usa la cota del proyecto, incluso si el elemento parte de otra planta.</p>
      {endpoints.map(([end, label]) => {
       const axis = c.axis!;
       return <div key={end} className="grid gap-2 sm:grid-cols-3">
        {coordinates.map(coordinate => <label key={coordinate}>
         {label} {coordinate.toUpperCase()} del eje {i + 1} (m)
         <input type="number" step="any" required className={cls} value={axis[end][coordinate]}
          onChange={e => updateMember(i, { axis: { ...axis, [end]: { ...axis[end], [coordinate]: e.target.value } } })} />
        </label>)}
       </div>;
      })}
     </>}
    </fieldset>
    <label>Referencia de detalle y armado confinamiento {i + 1}<textarea maxLength={2000} className={cls} value={c.detailReference ?? ""} onChange={e => updateMember(i, { detailReference: e.target.value || null })} /></label>
    {provenance(`confinamiento ${i + 1}`, c, v => updateMember(i, v))}
    <button type="button" className={btn} onClick={() => setDraft({ ...draft, confinement: draft.confinement.filter((_, n) => n !== i) })}>Quitar confinamiento {i + 1}</button>
   </fieldset>)}
   <button type="button" className={btn} disabled={draft.confinement.length >= 1000} onClick={() => setDraft({ ...draft, confinement: [...draft.confinement, { ...origin, physicalId: "", kind: "CASTILLO", wallIds: [], length: "", sectionWidth: "", sectionDepth: "", axis: null, detailReference: null }] })}>Agregar castillo o cadena declarados</button>
   <div><button className={btn}>Guardar expediente de mampostería</button></div>
  </fieldset></form>
  <button className={btn} disabled={busy} onClick={async () => { setBusy(true); setError(""); try { const [h, l] = await Promise.all([api<Record[]>(`${base}/masonry`), api<{ id: number }[]>(`${base}/loads`)]); setHistory(h); setLoadId(l[0]?.id ?? null); setSelected(p => h.find(v => v.id === p?.id) ?? null); } catch (e) { setError(e instanceof Error ? e.message : "No se pudo recargar."); } finally { setBusy(false); } }}>Recargar expediente y vínculo de cargas</button>
  {history.map(r => <button className={btn} key={r.id} onClick={() => setSelected(r)}>Mampostería v{r.revisionNumber} · {r.stale || revision.stale ? "desactualizada" : "captura vigente"}</button>)}
  {selected && <div className="space-y-2"><h4 className="font-semibold">Pendientes de captura y de método</h4><p>Diseño: no ejecutado. Capacidad: sin comprobar. Revisión profesional: sin revisar.</p>
   {selected.report.panels.map(p => <div key={p.wallId}><p>Muro #{p.wallId}</p><ul>{p.missingCapture.map(v => <li key={v}>{v}</li>)}</ul></div>)}<ul>{selected.report.pending.map(v => <li key={v}>{v}</li>)}</ul>
   {selected.input.confinement.map(member => member.axis && <p key={member.physicalId}>
    {member.kind === "CASTILLO" ? "Castillo" : "Cadena"} {member.physicalId} · Eje declarado de {formatPoint(member.axis.start)} a {formatPoint(member.axis.end)} m en X, Y, Z
   </p>)}
   <p className="break-all text-xs">Huella: {selected.snapshotHash}</p><button className={btn} onClick={() => copy(selected)}>Copiar expediente al formulario</button>
   <button className={btn} onClick={() => { const url = URL.createObjectURL(new Blob([JSON.stringify(selected, null, 2)], { type: "application/json" })); const a = document.createElement("a"); a.href = url; a.download = `mamposteria-${projectId}-${revision.id}-v${selected.revisionNumber}.json`; a.click(); URL.revokeObjectURL(url); }}>Descargar expediente de mampostería</button>
  </div>}
 </section>;
}
