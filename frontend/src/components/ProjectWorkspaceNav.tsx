import { Link } from "react-router-dom";

export function ProjectWorkspaceNav({ projectId, name, current }: {
  projectId: number | string;
  name: string;
  current: "Plano" | "Presupuesto" | "Cotizaciones";
}) {
  const tabs = [
    ["Plano", `/floor-plan/${projectId}`],
    ["Presupuesto", `/operations?projectId=${projectId}`],
    ["Cotizaciones", `/quotations?projectId=${projectId}`],
  ];
  return <header className="min-w-0 border-b border-stone-300">
    <div className="flex flex-wrap items-baseline gap-2 text-sm text-slate-700">
      <Link className="underline" to="/dashboard">Proyectos</Link>
      <span aria-hidden="true">/</span>
      <strong className="text-lg text-[#172b3a]">{name}</strong>
    </div>
    <nav aria-label="Secciones del proyecto" className="mt-2 flex flex-wrap gap-x-2">
      {tabs.map(([label, to]) => <Link key={label} to={to} aria-current={current === label ? "page" : undefined}
        className={`border-b-2 px-3 py-2.5 text-sm ${current === label
          ? "border-brand-600 font-semibold text-brand-700"
          : "border-transparent text-slate-700 hover:border-stone-400"}`}>{label}</Link>)}
    </nav>
  </header>;
}
