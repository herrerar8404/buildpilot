import { useEffect, useState } from "react";
import type { NormativeAudit, NormativeDocument, NormativeProfile, ProfileMetadata, ProfileState } from "../../types/normative";
import { initialTerritory, profileStateLabel } from "../../types/normative";
import { TerritoryFields, fieldClass, buttonClass, catalogIdentifierPattern } from "./TerritoryFields";
import { catalogApi } from "./catalogApi";
const empty: ProfileMetadata = { title: "", territory: initialTerritory, normativeEdition: "", scopeDescription: "",
  maxLevels: 2, uses: ["Vivienda"], capabilities: ["CM1"], documentVersionIds: [], methodRevision: null,
  engineVersion: null, implementationRevision: null, implementedClauses: [], excludedClauses: [],
  requiredInputs: [], units: "kN, m, s", validationReference: null };
const listText = (values: string[]) => values.join("\n");
const lines = (text: string) => text.split("\n").map(s => s.trim()).filter(Boolean);
export function NormativeProfilesPanel({ profiles, documents, token, canManage, onSaved }: {
  profiles: NormativeProfile[]; documents: NormativeDocument[]; token: string; canManage: boolean; onSaved: () => Promise<void>;
}) {
  const [metadata, setMetadata] = useState<ProfileMetadata>(empty), [key, setKey] = useState(""), [reason, setReason] = useState("");
  const [selected, setSelected] = useState<NormativeProfile | null>(null), [transitionReason, setTransitionReason] = useState("");
  const [audit, setAudit] = useState<NormativeAudit[] | null>(null), [query, setQuery] = useState("");
  const [busy, setBusy] = useState(false), [error, setError] = useState(""), [message, setMessage] = useState("");
  useEffect(() => { setSelected(previous => profiles.find(p => p.id === previous?.id) ?? previous); }, [profiles]);
  const expected = Math.max(0, ...profiles.filter(p => p.key === key).map(p => p.revisionNumber));
  async function save() {
    setBusy(true); setError(""); setMessage("");
    try {
      const p = await catalogApi<NormativeProfile>("/profiles", token, "POST", { key, expectedRevision: expected, metadata: { ...metadata, uses: metadata.uses.map(s => s.trim()).filter(Boolean), implementedClauses: metadata.implementedClauses.map(s => s.trim()).filter(Boolean), excludedClauses: metadata.excludedClauses.map(s => s.trim()).filter(Boolean), requiredInputs: metadata.requiredInputs.map(s => s.trim()).filter(Boolean) }, reason });
      setSelected(p); setAudit(null); setReason(""); setMessage(`Perfil ${p.key} v${p.revisionNumber} guardado como borrador; no habilita cálculo.`);
      await onSaved();
    } catch (e) { setError(e instanceof Error ? e.message : "No se pudo guardar el perfil."); }
    finally { setBusy(false); }
  }
  async function transition(targetState: ProfileState) {
    if (!selected) return;
    if (!transitionReason.trim()) { setError("Registra el motivo de la transición."); return; }
    setBusy(true); setError(""); setMessage("");
    try {
      const p = await catalogApi<NormativeProfile>(`/profiles/${selected.id}/state`, token, "POST", {
        expectedState: selected.state, targetState, reason: transitionReason,
      });
      setSelected(p); setAudit(null); setTransitionReason(""); setMessage(`Estado registrado: ${profileStateLabel[p.state]}. El historial permanece intacto.`);
      await onSaved();
    } catch (e) { setError(e instanceof Error ? e.message : "No se pudo cambiar el estado."); }
    finally { setBusy(false); }
  }
  const text = (name: "title" | "normativeEdition" | "scopeDescription" | "methodRevision" | "engineVersion" | "implementationRevision" | "units" | "validationReference", label: string, max: number, required = false) => <label>{label}<textarea required={required} maxLength={max} className={fieldClass} value={metadata[name] ?? ""} onChange={e => setMetadata({ ...metadata, [name]: e.target.value || null })} /></label>;
  const list = (name: "uses" | "implementedClauses" | "excludedClauses" | "requiredInputs", label: string, required = false) => <label>{label} (uno por línea)<textarea required={required} className={fieldClass} value={listText(metadata[name])} onChange={e => setMetadata({ ...metadata, [name]: e.target.value.split("\n") })} onBlur={e => setMetadata({ ...metadata, [name]: lines(e.target.value) })} /></label>;
  const listed = profiles.filter(p => `${p.key} ${p.metadata.title} ${p.metadata.normativeEdition} ${p.metadata.territory.country} ${p.metadata.territory.region ?? ""} ${p.metadata.territory.municipality ?? ""}`.toLowerCase().includes(query.trim().toLowerCase()));
  return <section aria-label="Perfiles normativos" className="space-y-4 rounded-xl bg-white p-4 shadow-sm">
    <h2 className="text-xl font-semibold">Perfiles normativos versionados</h2>
    <p>Un perfil describe documentos, alcance y métodos. El contenido de cada versión se conserva; corregirlo crea otra versión. Descargar normas no implementa sus reglas.</p>
    <p className="text-sm">La aprobación profesional permanece bloqueada hasta contar con método implementado y validado, evidencia y permisos de revisión. La administración local permite registrar borradores, solicitudes de revisión y retiros.</p>
    {error && <p role="alert" className="text-red-700">{error}</p>}{message && <p role="status">{message}</p>}
    <form onSubmit={e => { e.preventDefault(); void save(); }}><fieldset disabled={busy || !canManage} className="space-y-3"><legend>Nueva versión de perfil</legend>
      <label>Identificador del perfil<input required pattern={catalogIdentifierPattern} maxLength={80} className={fieldClass} value={key} onChange={e => setKey(e.target.value)} /></label>
      {text("title", "Nombre del perfil", 200, true)}{text("normativeEdition", "Edición normativa del perfil", 120, true)}
      <TerritoryFields prefix="del perfil" value={metadata.territory} onChange={territory => setMetadata({ ...metadata, territory })} />
      {text("scopeDescription", "Dominio de aplicación y límites", 4000, true)}
      <label>Niveles máximos declarados del perfil<select className={fieldClass} value={metadata.maxLevels} onChange={e => setMetadata({ ...metadata, maxLevels: Number(e.target.value) })}><option value={1}>Uno</option><option value={2}>Dos</option></select></label>
      {list("uses", "Usos u ocupaciones admitidos", true)}
      <fieldset><legend>Capacidades propuestas del perfil</legend>{(["CM1", "RC1", "MX1"] as const).map(c => <label key={c} className="mr-3"><input type="checkbox" checked={metadata.capabilities.includes(c)} onChange={e => setMetadata({ ...metadata, capabilities: e.target.checked ? [...metadata.capabilities, c] : metadata.capabilities.filter(v => v !== c) })} />{c}</label>)}</fieldset>
      <fieldset className="space-y-1"><legend>Versiones documentales exactas</legend>
        {!documents.length && <p>No hay documentos; el perfil conservará este pendiente.</p>}
        {documents.map(d => <label key={d.id} className="block"><input type="checkbox" checked={metadata.documentVersionIds.includes(d.id)} onChange={e => setMetadata({ ...metadata, documentVersionIds: e.target.checked ? [...metadata.documentVersionIds, d.id] : metadata.documentVersionIds.filter(id => id !== d.id) })} />{d.metadata.title} · {d.key} v{d.revisionNumber} · {d.metadata.edition}{d.sha256 ? " · con huella" : " · solo referencia"}</label>)}
      </fieldset>
      {text("methodRevision", "Revisión del método de cálculo", 160)}{text("engineVersion", "Motor y versión declarados", 160)}
      {text("implementationRevision", "Revisión de código implementado", 160)}
      {list("implementedClauses", "Cláusulas implementadas declaradas")}{list("excludedClauses", "Cláusulas excluidas")}{list("requiredInputs", "Entradas requeridas por el método")}
      {text("units", "Sistema de unidades del perfil", 120, true)}{text("validationReference", "Referencia de validación y revisión pendiente", 4000)}
      <label>Motivo de la versión de perfil<input required maxLength={2000} className={fieldClass} value={reason} onChange={e => setReason(e.target.value)} /></label>
      <p className="text-sm">Se creará la versión {expected + 1}; no se reasignan proyectos al publicar una versión nueva.</p>
      <button className={buttonClass}>Guardar perfil como borrador</button>
    </fieldset></form>
    <label>Filtrar perfiles por nombre, edición o ubicación<input className={fieldClass} value={query} onChange={e => setQuery(e.target.value)} /></label>
    {!listed.length && <p>No hay perfiles que coincidan con el filtro.</p>}
    <div className="flex flex-wrap gap-2">{listed.map(p => <button className={buttonClass} key={p.id} onClick={() => { setSelected(p); setAudit(null); }}>{p.metadata.title} · {p.key} v{p.revisionNumber} · {profileStateLabel[p.state]}</button>)}</div>
    {selected && <article className="space-y-2 rounded border p-3"><h3 className="font-semibold">{selected.metadata.title} · v{selected.revisionNumber} · {profileStateLabel[selected.state]}</h3>
      <p>{selected.metadata.scopeDescription} · edición {selected.metadata.normativeEdition} · capacidades propuestas: {selected.metadata.capabilities.join(", ")}.</p>
      <p>Registrado por {selected.actor} el {new Date(selected.createdAt).toLocaleString()}.</p>
      <p className="break-all text-xs">Huella de contenido: {selected.snapshotHash}</p>
      <ul>{selected.pending.map((p, i) => <li key={i} className="text-sm">{p}</li>)}</ul>
      <p>Documentos fijados: {selected.documents.map(d => `${d.key} v${d.revisionNumber}`).join("; ") || "pendientes"}.</p>
      <button className={buttonClass} disabled={!canManage || busy} onClick={() => { setKey(selected.key); setMetadata(selected.metadata); setReason(""); }}>Copiar perfil a una versión nueva</button>
      <fieldset disabled={busy || !canManage || selected.state === "RETIRED"} className="space-y-2"><legend>Cambiar estado sin editar el contenido</legend>
        <label>Motivo del cambio de estado<input maxLength={2000} className={fieldClass} value={transitionReason} onChange={e => setTransitionReason(e.target.value)} /></label>
        {selected.state === "DRAFT" && <button className={buttonClass} onClick={() => void transition("IN_REVIEW")}>Registrar solicitud de revisión</button>}
        {selected.state === "IN_REVIEW" && <button className={buttonClass} onClick={() => void transition("DRAFT")}>Devolver a borrador</button>}
        {selected.state !== "RETIRED" && <button className={buttonClass} onClick={() => void transition("RETIRED")}>Retirar esta versión del perfil</button>}
      </fieldset>
      <button className={buttonClass} onClick={async () => { setError(""); try { setAudit(await catalogApi<NormativeAudit[]>(`/audit/PROFILE/${selected.id}`, token)); } catch (e) { setError(e instanceof Error ? e.message : "No se pudo consultar auditoría."); } }}>Ver auditoría del perfil</button>
      {audit && <ul>{audit.map(a => <li key={a.id}>{a.fromState ? `${profileStateLabel[a.fromState as ProfileState]} → ` : ""}{a.toState ? profileStateLabel[a.toState as ProfileState] : a.action} · {a.actor} · {new Date(a.createdAt).toLocaleString()} · {a.reason}</li>)}</ul>}
    </article>}
  </section>;
}
