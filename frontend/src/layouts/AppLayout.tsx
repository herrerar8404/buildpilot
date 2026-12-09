import { useState } from "react";
import { useAccount } from "../access/SessionGate";
import { sessionAction } from "../services/sessionService";
import { NavLink, Outlet } from "react-router-dom";

function buildLinkClass(isActive: boolean): string {
  return isActive
    ? "rounded-md bg-blue-50 px-3 py-2 text-sm font-semibold text-brand-700"
    : "rounded-md px-3 py-2 text-sm font-medium text-slate-600 hover:bg-[#f5f4f0] hover:text-slate-900";
}

export function AppLayout() {
  const { session, update } = useAccount();
  const [error, setError] = useState("");
  async function logout() {
    try { update(await sessionAction("logout", "POST")); }
    catch { setError("No se pudo cerrar la sesión."); }
  }
  return (
    <div className="min-h-screen bg-slate-100">
      <header className="border-b border-slate-200 bg-white">
        <div className="mx-auto flex w-full max-w-[96rem] flex-wrap items-center justify-between gap-3 px-6 py-4 md:px-10">
          <div>
            <h1 className="text-xl font-bold text-slate-900">BuildPilot</h1>
            <p className="text-xs text-slate-500">Panel administrativo</p>
          </div>

          <nav className="flex flex-wrap gap-2">
            <NavLink to="/dashboard" className={({ isActive }) => buildLinkClass(isActive)}>
              Dashboard
            </NavLink>
            <NavLink to="/floor-plan" className={({ isActive }) => buildLinkClass(isActive)}>
              Plano
            </NavLink>
            <NavLink to="/structure" className={({ isActive }) => buildLinkClass(isActive)}>
              Estructura
            </NavLink>
            <NavLink to="/normative" className={({ isActive }) => buildLinkClass(isActive)}>
              Normativa
            </NavLink>
            <NavLink to="/materials" className={({ isActive }) => buildLinkClass(isActive)}>
              Materiales
            </NavLink>
            <NavLink to="/operations" className={({ isActive }) => buildLinkClass(isActive)}>Operaciones</NavLink>
            <NavLink to="/recipes" className={({ isActive }) => buildLinkClass(isActive)}>Recetas</NavLink>
            <NavLink to="/quotations" className={({ isActive }) => buildLinkClass(isActive)}>
              Cotizaciones
            </NavLink>
            {session.enabled && <>
              <NavLink to="/account" className={({ isActive }) => buildLinkClass(isActive)}>Mi cuenta</NavLink>
              <button type="button" className={buildLinkClass(false)} onClick={() => void logout()}>Cerrar sesión</button>
            </>}
          </nav>
          {error && <p role="alert" className="text-red-700">{error}</p>}
        </div>
      </header>

      <main className="mx-auto w-full max-w-[96rem] px-6 py-6 md:px-10">
        <Outlet />
      </main>
    </div>
  );
}
