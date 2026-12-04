import { useState } from "react";
import type { DocumentMetadata, NormativeAudit, NormativeDocument } from "../../types/normative";
import { initialTerritory } from "../../types/normative";
import { TerritoryFields, fieldClass, buttonClass, catalogIdentifierPattern } from "./TerritoryFields";
import { catalogApi, downloadDocument } from "./catalogApi";
const empty: DocumentMetadata = { title: "", issuer: "", territory: initialTerritory, referenceCode: null,
  edition: "", publicationDate: null, amendments: null, effectiveFrom: null, effectiveUntil: null,
  declaredValidity: null, sourceUrl: null, sourceDescription: "", storageAllowed: false,
  redistributionAllowed: false, rightsBasis: "" };
function fileBase64(file: File): Promise<string> {
  if (file.size > 8 * 1024 * 1024) return Promise.reject(new Error("El archivo excede 8 MiB."));
  return new Promise((resolve, reject) => { const reader = new FileReader(); reader.onload = () => resolve(String(reader.result).split(",", 2)[1]); reader.onerror = () => reject(new Error("No se pudo leer el archivo.")); reader.readAsDataURL(file); });
}
export function NormativeDocumentsPanel({ documents, token, canManage, onSaved }: {
  documents: NormativeDocument[]; token: string; canManage: boolean; onSaved: () => Promise<void>;
}) {
  const [metadata, setMetadata] = useState<DocumentMetadata>(empty), [key, setKey] = useState(""), [reason, setReason] = useState("");
  const [mode, setMode] = useState("REFERENCE"), [file, setFile] = useState<File | null>(null), [fileNonce, setFileNonce] = useState(0);
  const [query, setQuery] = useState(""), [selected, setSelected] = useState<NormativeDocument | null>(null), [audit, setAudit] = useState<NormativeAudit[] | null>(null);
  const [busy, setBusy] = useState(false), [error, setError] = useState(""), [message, setMessage] = useState("");
  const expected = Math.max(0, ...documents.filter(d => d.key === key).map(d => d.revisionNumber));
  function copy(d: NormativeDocument) { setMetadata(d.metadata); setKey(d.key); setMode("REFERENCE"); setFile(null); setFileNonce(n => n + 1); setReason(""); setMessage("Referencia copiada; elige explícitamente si adjuntas u obtienes un archivo para la versión nueva."); }
  async function save() {
    setBusy(true); setError(""); setMessage("");
    try {
      if (mode === "UPLOAD" && !file) throw new Error("Selecciona el archivo que quieres adjuntar.");
      const encoded = mode === "UPLOAD" && file ? await fileBase64(file) : null;
      const doc = await catalogApi<NormativeDocument>("/documents", token, "POST", { key, expectedRevision: expected, mode,
        metadata, contentBase64: encoded, mediaType: mode === "UPLOAD" && file ? file.type || (file.name.toLowerCase().endsWith(".pdf") ? "application/pdf" : "text/plain") : null, reason });
      setSelected(doc); setAudit(null); setReason("");
      setMessage(doc.retrievalState === "DOWNLOAD_FAILED" ? "Referencia guardada; la descarga falló y se conserva el motivo. No hay archivo ni huella ficticios." : `Documento ${doc.key} v${doc.revisionNumber} guardado. Metadatos sin verificación profesional.`);
      await onSaved();
    } catch (e) { setError(e instanceof Error ? e.message : "No se pudo guardar el documento."); }
    finally { setBusy(false); }
  }
  const text = (name: keyof DocumentMetadata, label: string, max: number, required = false) => <label>{label}<input required={required} maxLength={max} className={fieldClass} value={String(metadata[name] ?? "")} onChange={e => setMetadata({ ...metadata, [name]: e.target.value || null })} /></label>;
  const date = (name: "publicationDate" | "effectiveFrom" | "effectiveUntil", label: string) => <label>{label}<input type="date" className={fieldClass} value={metadata[name] ?? ""} onChange={e => setMetadata({ ...metadata, [name]: e.target.value || null })} /></label>;
  const listed = documents.filter(d => `${d.key} ${d.metadata.title} ${d.metadata.issuer} ${d.metadata.edition} ${d.metadata.territory.country} ${d.metadata.territory.region ?? ""} ${d.metadata.territory.municipality ?? ""}`.toLowerCase().includes(query.trim().toLowerCase()));
  return <section aria-label="Documentos normativos" className="space-y-4 rounded-xl bg-white p-4 shadow-sm">
    <h2 className="text-xl font-semibold">Documentos normativos</h2>
    <p>Guarda una referencia, adjunta un PDF/texto o solicita una descarga desde un host autorizado. La edición, vigencia y permisos son declaraciones; un documento disponible no activa reglas de cálculo.</p>
    {error && <p role="alert" className="text-red-700">{error}</p>}{message && <p role="status">{message}</p>}
    <form onSubmit={e => { e.preventDefault(); void save(); }}><fieldset disabled={busy || !canManage} className="space-y-3"><legend>Nueva versión documental</legend>
      <div className="grid gap-2 md:grid-cols-2"><label>Identificador del documento<input required pattern={catalogIdentifierPattern} maxLength={80} className={fieldClass} value={key} onChange={e => setKey(e.target.value)} /></label>
        {text("title", "Título del documento", 200, true)}{text("issuer", "Organismo emisor", 200, true)}{text("referenceCode", "Código o referencia oficial", 160)}{text("edition", "Edición del documento", 120, true)}
        {date("publicationDate", "Fecha de publicación")}{date("effectiveFrom", "Vigencia declarada desde")}{date("effectiveUntil", "Vigencia declarada hasta")}
      </div>
      <TerritoryFields prefix="del documento" value={metadata.territory} onChange={territory => setMetadata({ ...metadata, territory })} />
      {text("amendments", "Reformas o modificaciones declaradas", 2000)}{text("declaredValidity", "Fuente y alcance de la vigencia declarada", 2000)}
      {text("sourceUrl", "URL de la fuente documental", 2000)}{text("sourceDescription", "Origen o referencia del documento", 2000, true)}
      <label>Cómo obtener el documento<select className={fieldClass} value={mode} onChange={e => setMode(e.target.value)}><option value="REFERENCE">Conservar referencia o enlace</option><option value="UPLOAD">Adjuntar PDF o texto UTF-8</option><option value="DOWNLOAD">Descargar desde la fuente autorizada</option></select></label>
      {mode === "UPLOAD" && <label>Archivo del documento (máximo 8 MiB)<input key={fileNonce} aria-required="true" type="file" accept="application/pdf,text/plain,.pdf,.txt" className={fieldClass} onChange={e => setFile(e.target.files?.[0] ?? null)} /></label>}
      <label className="block"><input type="checkbox" checked={metadata.storageAllowed} onChange={e => setMetadata({ ...metadata, storageAllowed: e.target.checked })} />Las condiciones de uso permiten almacenar este archivo</label>
      <label className="block"><input type="checkbox" checked={metadata.redistributionAllowed} onChange={e => setMetadata({ ...metadata, redistributionAllowed: e.target.checked })} />Las condiciones de uso permiten descargarlo desde el catálogo sin acceso de administrador</label>
      {text("rightsBasis", "Referencia de las condiciones de uso", 2000, true)}
      <label>Motivo de la versión documental<input required maxLength={2000} className={fieldClass} value={reason} onChange={e => setReason(e.target.value)} /></label>
      <p className="text-sm">Se creará la versión {expected + 1}. Una huella distinta conserva los bytes anteriores; no los reemplaza.</p>
      <button className={buttonClass}>Guardar versión documental</button>
    </fieldset></form>
    {!canManage && <p className="text-sm">Para crear versiones hace falta acceso de administración del catálogo. Puedes consultar las referencias disponibles.</p>}
    <label>Filtrar documentos por título, edición o ubicación<input className={fieldClass} value={query} onChange={e => setQuery(e.target.value)} /></label>
    {!listed.length && <p>No hay documentos que coincidan con el filtro.</p>}
    <div className="flex flex-wrap gap-2">{listed.map(d => <button className={buttonClass} key={d.id} onClick={() => { setSelected(d); setAudit(null); }}>{d.metadata.title} · {d.key} v{d.revisionNumber} · {d.metadata.edition}</button>)}</div>
    {selected && <article className="space-y-2 rounded border p-3"><h3 className="font-semibold">{selected.metadata.title} · versión {selected.revisionNumber}</h3>
      <p>Fuente: {selected.metadata.issuer} · edición {selected.metadata.edition} · obtenido por {selected.actor} el {new Date(selected.createdAt).toLocaleString()}.</p>
      <p>{selected.retrievalState === "STORED" ? `Archivo disponible: ${selected.bytes} bytes` : selected.retrievalState === "DOWNLOAD_FAILED" ? "Descarga fallida; referencia conservada" : "Solo referencia; archivo no almacenado"}.</p>
      {selected.retrievalError && <p>{selected.retrievalError}</p>}
      <p className="break-all text-xs">SHA-256: {selected.sha256 ?? "sin archivo/huella disponible"}</p>
      <p>Vigencia declarada, sin verificación profesional: {selected.metadata.declaredValidity ?? "pendiente"}.</p>
      <p>Condiciones: {selected.metadata.rightsBasis}. Acceso al archivo: {selected.metadata.redistributionAllowed ? "descarga permitida según declaración" : "restringido al administrador"}.</p>
      {selected.metadata.sourceUrl && <a className="text-blue-700 underline" href={selected.metadata.sourceUrl} target="_blank" rel="noreferrer">Abrir referencia original</a>}
      {selected.retrievalState === "STORED" && <button className={buttonClass} disabled={!canManage && !selected.metadata.redistributionAllowed} onClick={async () => { setError(""); try { await downloadDocument(selected.id, token); } catch (e) { setError(e instanceof Error ? e.message : "No se pudo descargar."); } }}>Descargar archivo conservado</button>}
      <button className={buttonClass} disabled={!canManage} onClick={() => copy(selected)}>Copiar referencia a una versión nueva</button>
      <button className={buttonClass} onClick={async () => { setError(""); try { setAudit(await catalogApi<NormativeAudit[]>(`/audit/DOCUMENT/${selected.id}`, token)); } catch (e) { setError(e instanceof Error ? e.message : "No se pudo consultar auditoría."); } }}>Ver auditoría del documento</button>
      {audit && <ul>{audit.map(a => <li key={a.id}>{a.action} · {a.actor} · {new Date(a.createdAt).toLocaleString()} · {a.reason}</li>)}</ul>}
    </article>}
  </section>;
}
