import { useEffect, useState, type FormEvent } from "react";
import { api } from "../services/estimationService";
import type { StructuralRevision } from "../types/structure";

type Node = { id: string; levelId: string; x: string; y: string; z: string; detailReference: string };
type Member = {
  id: string;
  kind: "COLUMN" | "BEAM";
  startNodeId: string;
  endNodeId: string;
  sectionWidth: string;
  sectionDepth: string;
  detailReference: string;
};
type Origin = {
  ownerIdentity: string;
  sourceId: string;
  provenance: "SPECIFIED" | "MEASURED" | "PRELIMINARY_ASSUMPTION";
  assumptionReason: string;
};
type Draft = Origin & { nodes: Node[]; members: Member[] };
type Snapshot = Origin & {
  nodes: (Omit<Node, "levelId" | "x" | "y" | "z"> & { levelId: number; x: number; y: number; z: number })[];
  members: (Omit<Member, "sectionWidth" | "sectionDepth"> & { sectionWidth: number | null; sectionDepth: number | null })[];
};
type Version = {
  id: number;
  revisionNumber: number;
  stale: boolean;
  loadPackageId: number | null;
  snapshotHash: string;
  input: Snapshot;
  pending: string[];
};
type Workspace = { currentLoadPackageId: number | null; history: Version[] };

const field = "block w-full rounded border border-slate-300 p-2 text-sm";
const button = "rounded border border-slate-300 px-3 py-2 text-sm disabled:opacity-50";
const coordinates = ["x", "y", "z"] as const;
const kindLabel = { COLUMN: "Columna", BEAM: "Trabe" };
const nextId = (prefix: string, items: { id: string }[]) => {
  let index = items.length + 1;
  while (items.some(item => item.id === prefix + index)) index++;
  return prefix + index;
};
const numberOrNull = (value: string) => value === "" ? null : Number(value);

function toDraft(input: Snapshot): Draft {
  return {
    ...input,
    nodes: input.nodes.map(n => ({ ...n, levelId: String(n.levelId), x: String(n.x), y: String(n.y), z: String(n.z) })),
    members: input.members.map(m => ({ ...m, sectionWidth: String(m.sectionWidth ?? ""), sectionDepth: String(m.sectionDepth ?? "") })),
  };
}

export function FrameDossierPanel({ projectId, revision }: { projectId: number; revision: StructuralRevision }) {
  const path = `/projects/${projectId}/structural-revisions/${revision.id}/frames`;
  const levels = Array.isArray(revision.architecture?.levels)
    ? revision.architecture.levels as { id: number; levelIndex: number; elevation: number | null }[]
    : [];
  const [draft, setDraft] = useState<Draft>({
    ownerIdentity: revision.ownerIdentity, sourceId: "", provenance: "SPECIFIED", assumptionReason: "", nodes: [], members: [],
  });
  const [workspace, setWorkspace] = useState<Workspace | null>(null);
  const [draftBase, setDraftBase] = useState(0);
  const [selectedId, setSelectedId] = useState<number | null>(null);
  const [busy, setBusy] = useState(true);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const selected = workspace?.history.find(version => version.id === selectedId);

  useEffect(() => {
    let active = true;
    api<Workspace>(path).then(result => {
      if (!active) return;
      setWorkspace(result);
      const latest = result.history[0];
      if (latest) {
        setSelectedId(latest.id);
        setDraftBase(latest.revisionNumber);
        setDraft(toDraft(latest.input));
      }
    }).catch(e => {
      if (active) setError(e.message);
    }).finally(() => {
      if (active) setBusy(false);
    });
    return () => { active = false; };
  }, [path]);

  async function reload() {
    setBusy(true);
    setError("");
    setMessage("");
    try {
      const refreshed = await api<Workspace>(path);
      setWorkspace(refreshed);
      const latest = refreshed.history[0];
      if (latest && latest.revisionNumber !== draftBase) {
        setSelectedId(latest.id);
        setMessage("Hay una versión más reciente. Revisa los cambios y copia una versión del historial para seguir editando.");
      }
    } catch (e) {
      setError(e instanceof Error ? e.message : "No se pudo recargar el expediente.");
    } finally {
      setBusy(false);
    }
  }

  async function save(event: FormEvent) {
    event.preventDefault();
    if (!workspace) return;
    setBusy(true);
    setError("");
    setMessage("");
    try {
      const saved = await api<Version>(path, "POST", {
        ...draft,
        expectedRevision: draftBase,
        expectedLoadPackageId: workspace.currentLoadPackageId,
        nodes: draft.nodes.map(n => ({ ...n, levelId: Number(n.levelId), x: Number(n.x), y: Number(n.y), z: Number(n.z) })),
        members: draft.members.map(m => ({ ...m, sectionWidth: numberOrNull(m.sectionWidth), sectionDepth: numberOrNull(m.sectionDepth) })),
      });
      setWorkspace({ ...workspace, history: [saved, ...workspace.history.map(v => ({ ...v, stale: true }))] });
      setSelectedId(saved.id);
      setDraftBase(saved.revisionNumber);
      setMessage(`Expediente de marcos v${saved.revisionNumber} guardado.`);
    } catch (e) {
      setError(e instanceof Error ? e.message : "No se pudo guardar el expediente.");
    } finally {
      setBusy(false);
    }
  }

  const changeNode = (id: string, patch: Partial<Node>) =>
    setDraft(current => ({ ...current, nodes: current.nodes.map(n => n.id === id ? { ...n, ...patch } : n) }));
  const changeMember = (id: string, patch: Partial<Member>) =>
    setDraft(current => ({ ...current, members: current.members.map(m => m.id === id ? { ...m, ...patch } : m) }));

  function download(version: Version) {
    const url = URL.createObjectURL(new Blob([JSON.stringify(version, null, 2)], { type: "application/json" }));
    const link = document.createElement("a");
    link.href = url;
    link.download = `marcos-${projectId}-${revision.id}-v${version.revisionNumber}.json`;
    link.click();
    URL.revokeObjectURL(url);
  }

  return <section aria-label="Expediente de marcos" className="space-y-3 rounded-xl bg-white p-4 shadow-sm">
    <h3 className="text-lg font-semibold">Expediente de marcos de concreto</h3>
    <p className="text-sm">Registra los puntos de conexión de las columnas y trabes. Usa el mismo nodo para los elementos que se unen en un punto declarado.</p>
    <p className="text-sm">X e Y usan el origen del plano. Z es la cota absoluta del proyecto. Las coordenadas y secciones se registran en metros.</p>
    {revision.stale && <p>Captura estructural desactualizada. Guarda una nueva para registrar un expediente.</p>}
    {workspace && <p className="text-sm">Inventario de cargas al guardar: {workspace.currentLoadPackageId
      ? `registro #${workspace.currentLoadPackageId}` : "pendiente"}.</p>}
    {error && <p role="alert">{error}</p>}
    {message && <p role="status">{message}</p>}
    <form onSubmit={save}>
      <fieldset disabled={busy || revision.stale || !workspace} className="space-y-3">
        <legend className="font-medium">Datos del marco declarado</legend>
        <div className="grid gap-2 sm:grid-cols-2">
          <label>Responsable del expediente de marcos<input className={field} required maxLength={120}
            value={draft.ownerIdentity} onChange={e => setDraft({ ...draft, ownerIdentity: e.target.value })} /></label>
          <label>Fuente del expediente de marcos<select className={field} required
            value={draft.sourceId} onChange={e => setDraft({ ...draft, sourceId: e.target.value })}>
            <option value="">Seleccionar fuente</option>
            {revision.input.sources.map(s => <option key={s.id} value={s.id}>{s.id} · {s.title}</option>)}
          </select></label>
          <label>Procedencia del marco<select className={field} value={draft.provenance}
            onChange={e => setDraft({ ...draft, provenance: e.target.value as Draft["provenance"] })}>
            <option value="SPECIFIED">Especificada</option><option value="MEASURED">Medida</option>
            <option value="PRELIMINARY_ASSUMPTION">Supuesto preliminar</option>
          </select></label>
          {draft.provenance === "PRELIMINARY_ASSUMPTION" && <label>Motivo del supuesto del marco
            <input className={field} required maxLength={1000} value={draft.assumptionReason}
              onChange={e => setDraft({ ...draft, assumptionReason: e.target.value })} />
          </label>}
        </div>
        {draft.nodes.map(node => <fieldset key={node.id} className="grid gap-2 rounded border p-3 sm:grid-cols-2">
          <legend>Nodo {node.id}</legend>
          <label>Planta de {node.id}<select className={field} required value={node.levelId}
            onChange={e => changeNode(node.id, { levelId: e.target.value })}>
            <option value="">Seleccionar planta</option>
            {levels.map(level => <option key={level.id} value={level.id}>
              Planta {level.levelIndex + 1} (#{level.id}){level.elevation === null ? "" : ` · cota ${level.elevation} m`}
            </option>)}
          </select></label>
          {coordinates.map(coordinate => <label key={coordinate}>{coordinate.toUpperCase()} de {node.id} (m)
            <input className={field} type="number" step="any" required value={node[coordinate]}
              onChange={e => changeNode(node.id, { [coordinate]: e.target.value })} />
          </label>)}
          <label>Referencia de conexión de {node.id}<input className={field} maxLength={2000}
            value={node.detailReference} onChange={e => changeNode(node.id, { detailReference: e.target.value })} /></label>
          <div><button className={button} type="button" disabled={draft.members.some(m => m.startNodeId === node.id || m.endNodeId === node.id)}
            onClick={() => setDraft({ ...draft, nodes: draft.nodes.filter(n => n.id !== node.id) })}>Quitar nodo {node.id}</button></div>
        </fieldset>)}
        <button className={button} type="button" disabled={!levels.length || draft.nodes.length >= 500}
          onClick={() => setDraft({ ...draft, nodes: [...draft.nodes, {
            id: nextId("N", draft.nodes), levelId: levels.length === 1 ? String(levels[0].id) : "", x: "", y: "", z: "", detailReference: "",
          }] })}>Agregar nodo de conexión</button>
        {draft.members.map(member => <fieldset key={member.id} className="grid gap-2 rounded border p-3 sm:grid-cols-2">
          <legend>Elemento {member.id}</legend>
          <label>Tipo de {member.id}<select className={field} value={member.kind}
            onChange={e => changeMember(member.id, { kind: e.target.value as Member["kind"] })}>
            <option value="COLUMN">Columna</option><option value="BEAM">Trabe</option>
          </select></label>
          {([["startNodeId", "Nodo inicial"], ["endNodeId", "Nodo final"]] as const).map(([key, label]) =>
            <label key={key}>{label} de {member.id}<select className={field} required value={member[key]}
              onChange={e => changeMember(member.id, { [key]: e.target.value })}>
              <option value="">Seleccionar nodo</option>
              {draft.nodes.map(node => <option key={node.id} value={node.id}>{node.id}</option>)}
            </select></label>)}
          {([["sectionWidth", "Ancho"], ["sectionDepth", "Peralte"]] as const).map(([key, label]) =>
            <label key={key}>{label} de sección de {member.id} (m)<input className={field} type="number" step="any" min="0.00000001"
              value={member[key]} onChange={e => changeMember(member.id, { [key]: e.target.value })} /></label>)}
          <label>Referencia de detalle de {member.id}<input className={field} maxLength={2000}
            value={member.detailReference} onChange={e => changeMember(member.id, { detailReference: e.target.value })} /></label>
          <div><button className={button} type="button"
            onClick={() => setDraft({ ...draft, members: draft.members.filter(m => m.id !== member.id) })}>Quitar elemento {member.id}</button></div>
        </fieldset>)}
        <div className="flex flex-wrap gap-2">
          <button className={button} type="button" disabled={draft.nodes.length < 2 || draft.members.length >= 500}
            onClick={() => setDraft({ ...draft, members: [...draft.members, {
              id: nextId("E", draft.members), kind: "COLUMN", startNodeId: "", endNodeId: "", sectionWidth: "", sectionDepth: "", detailReference: "",
            }] })}>Agregar columna o trabe</button>
          <button className={button} disabled={draftBase !== (workspace?.history[0]?.revisionNumber ?? 0)}>Guardar expediente de marcos</button>
        </div>
      </fieldset>
    </form>
    <div className="flex flex-wrap gap-2">
      <button type="button" className={button} disabled={busy} onClick={() => void reload()}>Recargar expediente de marcos</button>
      {workspace?.history.map(entry => <button key={entry.id} className={button} type="button"
        aria-pressed={entry.id === selectedId} onClick={() => setSelectedId(entry.id)}>
        Marcos v{entry.revisionNumber} · {entry.stale || revision.stale ? "desactualizada" : "vigente"}
      </button>)}
    </div>
    {selected && <div className="space-y-2 rounded border p-3">
      <h4 className="font-semibold">Detalle del expediente v{selected.revisionNumber}</h4>
      <p>Análisis no ejecutado. Inventario {selected.loadPackageId ? `#${selected.loadPackageId}` : "pendiente"}.</p>
      <p className="text-sm">Responsable {selected.input.ownerIdentity} · Fuente {selected.input.sourceId}</p>
      <ul>{selected.input.nodes.map(node => <li key={node.id}>
        Nodo {node.id} · Planta #{node.levelId} · ({node.x}, {node.y}, {node.z}) m
        {node.detailReference && ` · ${node.detailReference}`}
      </li>)}</ul>
      <ul>{selected.input.members.map(member => <li key={member.id}>
        {kindLabel[member.kind]} {member.id} · {member.startNodeId} → {member.endNodeId}
      </li>)}</ul>
      <ul className="list-disc pl-5">{selected.pending.map(item => <li key={item}>{item}</li>)}</ul>
      <p className="break-all text-xs">Huella {selected.snapshotHash}</p>
      <button className={button} type="button" disabled={busy} onClick={() => {
        setDraft(toDraft(selected.input));
        setDraftBase(workspace?.history[0]?.revisionNumber ?? 0);
        setError("");
        setMessage(`Datos de la versión ${selected.revisionNumber} copiados al formulario.`);
      }}>Copiar expediente de marcos</button>
      <button className={button} type="button" onClick={() => download(selected)}>Descargar expediente de marcos</button>
    </div>}
  </section>;
}
