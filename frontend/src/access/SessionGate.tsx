import { createContext, useContext, useEffect, useState, type FormEvent, type ReactNode } from "react";
import { loadSession, sessionAction, type Session } from "../services/sessionService";

type AccountContext = { session: Session; update: (session: Session) => void };
const context = createContext<AccountContext>({
  session: { enabled: false, username: null, owner: false, csrf: null }, update: () => {},
});

export const useAccount = () => useContext(context);

export function SessionGate({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<Session>();
  const [error, setError] = useState("");

  async function refresh() {
    setError("");
    try { setSession(await loadSession()); }
    catch { setSession(undefined); setError("No se pudo consultar la sesión."); }
  }

  useEffect(() => {
    void refresh();
    const reload = () => { void refresh(); };
    window.addEventListener("buildpilot-session-expired", reload);
    return () => window.removeEventListener("buildpilot-session-expired", reload);
  }, []);

  if (!session) {
    return <main className="mx-auto max-w-md p-8">
      {error ? <><p role="alert">{error}</p><button onClick={() => void refresh()}>Reintentar</button></> : "Cargando BuildPilot…"}
    </main>;
  }
  if (session.enabled && !session.username) return <Login onSession={setSession} />;
  return <context.Provider value={{ session, update: setSession }}>{children}</context.Provider>;
}

function Login({ onSession }: { onSession: (session: Session) => void }) {
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);

  async function signIn(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const values = new FormData(event.currentTarget);
    setBusy(true); setError("");
    try { onSession(await sessionAction("login", "POST", { username: values.get("username"), password: values.get("password") })); }
    catch (e) {
      await loadSession().catch(() => undefined);
      setError(e instanceof Error ? e.message : "No se pudo iniciar sesión.");
    } finally { setBusy(false); }
  }

  return <main className="grid min-h-screen place-items-center bg-stone-100 p-4">
    <form className="w-full max-w-md space-y-4 rounded-xl bg-white p-6 shadow-sm" onSubmit={event => void signIn(event)}>
      <h1 className="text-2xl font-bold">BuildPilot</h1>
      <h2 className="text-lg font-semibold">Iniciar sesión</h2>
      <label className="block">Cuenta<input className="block w-full rounded border p-2" name="username" autoComplete="username" required maxLength={80} /></label>
      <label className="block">Contraseña<input className="block w-full rounded border p-2" name="password" type="password" autoComplete="current-password" required /></label>
      {error && <p role="alert" className="text-red-700">{error}</p>}
      <button disabled={busy} className="rounded bg-brand-600 px-4 py-2 text-white">Entrar</button>
    </form>
  </main>;
}
