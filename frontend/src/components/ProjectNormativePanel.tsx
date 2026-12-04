import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { api } from "../services/estimationService";
import type { ContextHistory, Eligibility, NormativeContext, NormativeProfile, ProjectLocation } from "../types/normative";
import { profileStateLabel } from "../types/normative";
import { fieldClass, buttonClass } from "./normative/TerritoryFields";
const emptyLocation: ProjectLocation = { countryCode: null, country: null, region: null, municipality: null, locality: null, address: null, latitude: null, longitude: null };
function matches(location: ProjectLocation, profile: NormativeProfile) {
  const t = profile.metadata.territory;
  const same = (a: string | null, b: string | null) => (a ?? "").trim().toLowerCase() === (b ?? "").trim().toLowerCase();
  return same(location.countryCode, t.countryCode) && (t.scope === "COUNTRY" || same(location.region, t.region))
    && (t.scope !== "MUNICIPALITY" || same(location.municipality, t.municipality));
}
export function ProjectNormativePanel({ projectId, onChanged }: { projectId: number; onChanged: () => void }) {
  const base = `/projects/${projectId}/normative`;
  const [context, setContext] = useState<ContextHistory | null>(null), [profiles, setProfiles] = useState<NormativeProfile[]>([]);
  const [location, setLocation] = useState<ProjectLocation>(emptyLocation), [profileId, setProfileId] = useState("");
  const [actor, setActor] = useState(""), [reason, setReason] = useState("");
  const [eligibility, setEligibility] = useState<Eligibility | null>(null), [capability, setCapability] = useState("CM1"), [levels, setLevels] = useState(1), [use, setUse] = useState("");
  const [selected, setSelected] = useState<NormativeContext | null>(null);
  const [busy, setBusy] = useState(true), [error, setError] = useState(""), [message, setMessage] = useState("");
  useEffect(() => {
    let active = true;
    Promise.all([api<ContextHistory>(base), api<NormativeProfile[]>("/normative/profiles")]).then(([c, p]) => {
      if (!active) return;
      setContext(c); setProfiles(p); setLocation(c.current.location); setProfileId(c.current.profile ? String(c.current.profile.id) : "");
      setActor(c.current.actor ?? ""); setSelected(c.current.id ? c.current : null);
    }).catch(e => { if (active) setError(e.message); }).finally(() => { if (active) setBusy(false); });
    return () => { active = false; };
  }, [base]);
  async function check() {
    setError(""); setBusy(true);
    try { setEligibility(await api<Eligibility>(`${base}/eligibility?capability=${capability}&levels=${levels}&use=${encodeURIComponent(use)}`)); }
    catch (e) { setError(e instanceof Error ? e.message : "No se pudo consultar compatibilidad."); }
    finally { setBusy(false); }
  }
  async function save() {
    setBusy(true); setError(""); setMessage("");
    try {
      const c = await api<NormativeContext>(base, "POST", { expectedRevision: context?.current.revisionNumber ?? 0, location,
        profileVersionId: profileId ? Number(profileId) : null, capturedBy: actor, reason });
      setContext(previous => previous ? { ...previous, current: c, history: [c, ...previous.history] } : null);
      setSelected(c); setReason(""); setEligibility(null); onChanged();
      setMessage("Ubicación y perfil guardados en una versión nueva. Las capturas estructurales anteriores deben actualizarse; no se habilitó cálculo.");
    } catch (e) { setError(e instanceof Error ? e.message : "No se pudo guardar la ubicación."); }
    finally { setBusy(false); }
  }
  async function refresh() {
    setBusy(true); setError("");
    try { const [c, p] = await Promise.all([api<ContextHistory>(base), api<NormativeProfile[]>("/normative/profiles")]); setContext(c); setProfiles(p); setSelected(old => c.history.find(v => v.id === old?.id) ?? null); setEligibility(null); onChanged(); }
    catch (e) { setError(e instanceof Error ? e.message : "No se pudo recargar."); }
    finally { setBusy(false); }
  }
  const text = (key: keyof ProjectLocation, label: string, max: number) => <label>{label}<input maxLength={max} className={fieldClass} value={String(location[key] ?? "")} onChange={e => setLocation({ ...location, [key]: key === "countryCode" ? e.target.value.toUpperCase() || null : e.target.value || null })} /></label>;
  return <section aria-label="Ubicación y perfil del proyecto" className="space-y-3 rounded-xl bg-white p-4 shadow-sm">
    <h2 className="text-lg font-semibold">Ubicación y perfil del proyecto</h2>
    <p>La ubicación es configurable. Sin un perfil compatible y validado puedes seguir dibujando y cotizando. Seleccionar un borrador o descargar una norma no ejecuta cálculo.</p>
    <Link className="text-blue-700 underline" to="/normative">Abrir documentos y perfiles normativos</Link>
    {error && <p role="alert" className="text-red-700">{error}</p>}{message && <p role="status">{message}</p>}
    <form onSubmit={e => { e.preventDefault(); void save(); }}><fieldset disabled={busy} className="space-y-3"><legend>Ubicación declarada</legend>
      <p className="text-sm">No se asigna Sombrerete automáticamente a un proyecto existente ni se infieren datos del terreno.</p>
      <button type="button" className={buttonClass} disabled={!context} onClick={() => { if (context) setLocation({ ...location, countryCode: context.suggestion.countryCode, country: context.suggestion.country, region: context.suggestion.region, municipality: context.suggestion.municipality }); }}>Usar sugerencia inicial: Sombrerete, Zacatecas</button>
      <div className="grid gap-2 md:grid-cols-2">
        {text("countryCode", "Código de país del proyecto (dos letras)", 2)}{text("country", "País del proyecto", 120)}
        {text("region", "Estado/provincia del proyecto", 160)}{text("municipality", "Municipio del proyecto", 160)}{text("locality", "Localidad del proyecto", 160)}{text("address", "Dirección o referencia del sitio", 1000)}
        <label>Latitud del sitio<input type="number" step="0.00000001" min={-90} max={90} className={fieldClass} value={location.latitude ?? ""} onChange={e => setLocation({ ...location, latitude: e.target.value === "" ? null : Number(e.target.value) })} /></label>
        <label>Longitud del sitio<input type="number" step="0.00000001" min={-180} max={180} className={fieldClass} value={location.longitude ?? ""} onChange={e => setLocation({ ...location, longitude: e.target.value === "" ? null : Number(e.target.value) })} /></label>
      </div>
      <label>Perfil y edición del proyecto<select className={fieldClass} value={profileId} onChange={e => setProfileId(e.target.value)}><option value="">Sin perfil; cálculo pendiente</option>{profiles.map(p => <option key={p.id} value={p.id} disabled={!matches(location, p) || p.state === "RETIRED"}>{p.metadata.title} · {p.key} v{p.revisionNumber} · {p.metadata.normativeEdition} · {profileStateLabel[p.state]}{!matches(location, p) ? " · ubicación incompatible" : ""}</option>)}</select></label>
      <label>Responsable de captura de ubicación<input required maxLength={160} className={fieldClass} value={actor} onChange={e => setActor(e.target.value)} /></label>
      <label>Motivo de esta versión de ubicación<input required maxLength={2000} className={fieldClass} value={reason} onChange={e => setReason(e.target.value)} /></label>
      <button className={buttonClass}>Guardar ubicación y perfil</button>
    </fieldset></form>
    <button className={buttonClass} disabled={busy} onClick={() => void refresh()}>Recargar ubicación y perfiles sin reemplazar formulario</button>
    <fieldset className="grid gap-2 md:grid-cols-3" disabled={busy}><legend>Consultar disponibilidad del cálculo con la ubicación guardada</legend>
      <label>Capacidad a consultar<select className={fieldClass} value={capability} onChange={e => setCapability(e.target.value)}><option>CM1</option><option>RC1</option><option>MX1</option></select></label>
      <label>Niveles a consultar<select className={fieldClass} value={levels} onChange={e => setLevels(Number(e.target.value))}><option value={1}>Uno</option><option value={2}>Dos</option></select></label>
      <label>Uso u ocupación a consultar<input maxLength={200} className={fieldClass} value={use} onChange={e => setUse(e.target.value)} /></label>
      <button className={buttonClass} onClick={() => void check()}>Consultar disponibilidad estructural</button>
    </fieldset>
    {eligibility && <div><p className="font-semibold">{eligibility.eligible ? "Capacidad disponible en el alcance indicado" : "Cálculo estructural pendiente"}</p><ul>{eligibility.reasons.map((r, i) => <li key={i} className="text-sm">{r}</li>)}</ul></div>}
    <h3 className="font-semibold">Historial de ubicación y perfil</h3>
    {!context?.history.length && <p>Aún no hay ubicación estructurada guardada; se conserva la dirección anterior sin asignar jurisdicción.</p>}
    {context?.history.map(c => <button className={buttonClass} key={c.id} onClick={() => setSelected(c)}>Ubicación v{c.revisionNumber} · {c.location.municipality ?? "municipio pendiente"}</button>)}
    {selected && <div className="space-y-2 rounded border p-3"><p>Versión {selected.revisionNumber}: {[selected.location.country, selected.location.region, selected.location.municipality, selected.location.locality, selected.location.address].filter(Boolean).join(" · ")}</p>
      <p>Coordenadas: {selected.location.latitude ?? "pendiente"}, {selected.location.longitude ?? "pendiente"}.</p>
      <p>Perfil guardado: {selected.profile ? `${selected.profile.key} v${selected.profile.revisionNumber}; estado actual del catálogo: ${profileStateLabel[selected.profile.state]}` : "ninguno"}.</p>
      <p>{selected.actor} · {selected.createdAt ? new Date(selected.createdAt).toLocaleString() : ""} · {selected.reason}</p>
      <p className="text-sm">El historial de ubicación muestra el estado actual del catálogo. Cada instantánea estructural conserva además el contexto exacto utilizado al guardarla.</p>
      <button className={buttonClass} onClick={() => { setLocation(selected.location); setProfileId(selected.profile ? String(selected.profile.id) : ""); }}>Copiar ubicación y perfil al formulario</button>
    </div>}
  </section>;
}
