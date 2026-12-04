import { useEffect, useState } from "react";
import type { NormativeAccess, NormativeDocument, NormativeProfile } from "../types/normative";
import { NormativeDocumentsPanel } from "../components/normative/NormativeDocumentsPanel";
import { NormativeProfilesPanel } from "../components/normative/NormativeProfilesPanel";
import { catalogApi } from "../components/normative/catalogApi";
import { fieldClass, buttonClass } from "../components/normative/TerritoryFields";
export function NormativePage() {
  const [tokenInput, setTokenInput] = useState(""), [token, setToken] = useState("");
  const [access, setAccess] = useState<NormativeAccess | null>(null), [documents, setDocuments] = useState<NormativeDocument[]>([]), [profiles, setProfiles] = useState<NormativeProfile[]>([]);
  const [busy, setBusy] = useState(true), [error, setError] = useState("");
  async function load(key = token) {
    setBusy(true); setError("");
    try { const [a, d, p] = await Promise.all([catalogApi<NormativeAccess>("/access", key), catalogApi<NormativeDocument[]>("/documents", key), catalogApi<NormativeProfile[]>("/profiles", key)]); setAccess(a); setDocuments(d); setProfiles(p); }
    catch (e) { setError(e instanceof Error ? e.message : "No se pudo cargar el catálogo."); }
    finally { setBusy(false); }
  }
  useEffect(() => { void load(""); }, []);
  return <section className="space-y-4">
    <header className="space-y-2 rounded-xl bg-white p-4 shadow-sm"><h1 className="text-2xl font-semibold">Normativa y ubicaciones</h1>
      <p>Documentos de referencia y perfiles versionados. Sombrerete es la sugerencia inicial; la ubicación se configura por proyecto desde Estructura.</p>
      <p className="text-sm">Administrar un catálogo no acredita competencia ni aprobación profesional. El análisis estructural requiere además perfil, método y capacidad implementados y validados.</p>
    </header>
    {error && <p role="alert" className="text-red-700">{error}</p>}
    <section aria-label="Acceso de administración normativa" className="space-y-2 rounded-xl bg-white p-4 shadow-sm">
      <h2 className="text-lg font-semibold">Administración del catálogo</h2>
      <p>{access?.canManageCatalog ? "Acceso de administración disponible." : "Consulta disponible; administración sin autorizar."}</p>
      {access && !access.localAdministrationConfigured && <p className="text-sm">El acceso local no está configurado. El administrador del servidor puede habilitarlo con una identidad y credencial propias; no concede permiso de revisión estructural.</p>}
      <form onSubmit={e => { e.preventDefault(); setToken(tokenInput); void load(tokenInput); }} className="space-y-2"><label>Clave local de administración normativa<input type="password" autoComplete="off" className={fieldClass} value={tokenInput} onChange={e => setTokenInput(e.target.value)} /></label><button disabled={busy} className={buttonClass}>Comprobar acceso al catálogo</button></form>
      <button className={buttonClass} disabled={busy} onClick={() => { setToken(""); setTokenInput(""); void load(""); }}>Olvidar clave de esta página</button>
      <p className="text-xs">La clave permanece solo en memoria durante esta visita. No se conserva en el navegador ni se convierte en una firma profesional.</p>
      <p className="text-sm">Hosts permitidos para obtener archivos: {access?.allowedDownloadHosts.join(", ") ?? "cargando"}. PDF o texto UTF-8; máximo 8 MiB.</p>
      <button disabled={busy} className={buttonClass} onClick={() => void load()}>Recargar catálogo sin reemplazar formularios</button>
    </section>
    <NormativeDocumentsPanel documents={documents} token={token} canManage={!!access?.canManageCatalog && !busy} onSaved={() => load()} />
    <NormativeProfilesPanel profiles={profiles} documents={documents} token={token} canManage={!!access?.canManageCatalog && !busy} onSaved={() => load()} />
  </section>;
}
