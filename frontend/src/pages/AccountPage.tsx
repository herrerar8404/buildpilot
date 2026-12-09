import { useEffect, useState, type FormEvent } from "react";
import { Navigate } from "react-router-dom";
import { useAccount } from "../access/SessionGate";
import { api } from "../services/estimationService";
import { sessionAction } from "../services/sessionService";
import { useProjects } from "../hooks/useProjects";

type Membership = { username: string; role: "EDITOR" | "CONSULTA" };
type Audit = { id: number; actor: string; action: string; resource: string; occurredAt: string };

export function AccountPage() {
  const { session, update } = useAccount();
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  async function changePassword(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    setBusy(true); setError("");
    try { update(await sessionAction("password", "PUT", { previous: form.get("previous"), next: form.get("next") })); }
    catch (e) { setError(e instanceof Error ? e.message : "No se pudo cambiar la contraseña."); }
    finally { setBusy(false); }
  }
  if (!session.enabled) return <Navigate to="/dashboard" replace />;
  return <section className="space-y-4">
    <h2 className="text-2xl font-bold">Cuenta de {session.username}</h2>
    <form onSubmit={event => void changePassword(event)} className="max-w-lg space-y-3 rounded-xl bg-white p-4">
      <h3 className="font-semibold">Cambiar contraseña</h3>
      <label className="block">Contraseña actual<input className="block w-full rounded border p-2" name="previous" type="password" autoComplete="current-password" required /></label>
      <label className="block">Contraseña nueva<input className="block w-full rounded border p-2" name="next" type="password" minLength={12} autoComplete="new-password" required /></label>
      <button disabled={busy} className="rounded bg-brand-600 px-3 py-2 text-white">Cambiar contraseña</button>
      {error && <p role="alert" className="text-red-700">{error}</p>}
    </form>
    {session.owner && <Collaborators />}
  </section>;
}

function Collaborators() {
  const { projects } = useProjects();
  const [project, setProject] = useState(0);
  const [accounts, setAccounts] = useState<string[]>([]);
  const [members, setMembers] = useState<Membership[]>([]);
  const [audit, setAudit] = useState<Audit[]>([]);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const path = `/projects/${project}/collaborators`;

  function report(e: unknown) { setError(e instanceof Error ? e.message : "No se pudo completar la operación."); }

  useEffect(() => { void api<string[]>("/collaborators").then(setAccounts).catch(report); }, []);
  useEffect(() => {
    setMembers([]); setAudit([]);
    if (!project) return;
    let active = true;
    void Promise.all([api<Membership[]>(path), api<Audit[]>(`/projects/${project}/collaboration-audit`)])
      .then(([list, history]) => { if (active) { setMembers(list); setAudit(history); } })
      .catch(e => { if (active) report(e); });
    return () => { active = false; };
  }, [project, path]);

  async function run(action: () => Promise<void>) {
    setBusy(true); setError("");
    try { await action(); } catch (e) { report(e); } finally { setBusy(false); }
  }

  async function add(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const data = new FormData(form);
    await run(async () => {
      await api("/collaborators", "POST", { username: data.get("username"), password: data.get("password") });
      form.reset();
      setAccounts(await api<string[]>("/collaborators"));
    });
  }

  async function updateMembership(username: string, role?: Membership["role"]) {
    await run(async () => {
      await api(`${path}/${encodeURIComponent(username)}`, role ? "PUT" : "DELETE", role ? { role } : undefined);
      const [list, history] = await Promise.all([api<Membership[]>(path), api<Audit[]>(`/projects/${project}/collaboration-audit`)]);
      setMembers(list); setAudit(history);
    });
  }

  return <section className="space-y-4 rounded-xl bg-white p-4">
    <h3 className="text-lg font-semibold">Colaboradores</h3>
    <form className="flex flex-wrap items-end gap-3" onSubmit={event => void add(event)}>
      <label>Cuenta nueva<input className="block rounded border p-2" name="username" autoComplete="off" minLength={3} maxLength={80} required /></label>
      <label>Contraseña inicial<input className="block rounded border p-2" type="password" name="password" autoComplete="new-password" minLength={12} required /></label>
      <button disabled={busy} className="rounded bg-brand-600 px-3 py-2 text-white">Crear cuenta</button>
    </form>
    <label className="block">Proyecto para asignar acceso
      <select disabled={busy} className="block rounded border p-2" value={project} onChange={event => setProject(Number(event.target.value))}>
        <option value={0}>Selecciona un proyecto</option>
        {projects.map(item => <option key={item.id} value={item.id}>{item.projectName}</option>)}
      </select>
    </label>
    {project > 0 && <>
      {!!accounts.length && <form key={project} className="flex flex-wrap items-end gap-3" onSubmit={event => {
        event.preventDefault();
        const data = new FormData(event.currentTarget);
        void updateMembership(String(data.get("username")), data.get("role") as Membership["role"]);
      }}>
        <label>Colaborador<select className="block rounded border p-2" name="username" required>
          {accounts.map(item => <option key={item}>{item}</option>)}
        </select></label>
        <label>Permiso<select className="block rounded border p-2" name="role">
          <option value="CONSULTA">Consulta</option><option value="EDITOR">Editor</option>
        </select></label>
        <button disabled={busy} className="rounded bg-brand-600 px-3 py-2 text-white">Guardar acceso</button>
      </form>}
      {members.length ? <ul className="space-y-2">{members.map(member => <li key={member.username} className="flex flex-wrap items-center gap-3">
        {member.username} · {member.role === "EDITOR" ? "Editor" : "Consulta"}
        <button type="button" disabled={busy} className="rounded border px-2 py-1" onClick={() => {
          if (window.confirm(`¿Revocar el acceso de ${member.username} a este proyecto?`)) void updateMembership(member.username);
        }}>Revocar acceso</button>
      </li>)}</ul> : <p>Este proyecto todavía no tiene colaboradores.</p>}
      <details><summary className="cursor-pointer font-medium">Actividad reciente</summary>
        {audit.length ? <ul className="mt-2 space-y-1 text-sm">{audit.map(event => <li key={event.id}>
          {new Date(event.occurredAt).toLocaleString("es-MX")} · {event.actor} · {event.action} · {event.resource}
        </li>)}</ul> : <p>Sin actividad registrada.</p>}
      </details>
    </>}
    {error && <p role="alert" className="text-red-700">{error}</p>}
  </section>;
}
