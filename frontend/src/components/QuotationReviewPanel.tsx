import { useState } from "react";
import { api } from "../services/estimationService";

const statuses = {
  UNDEFINED: "Sin definir", PENDING: "Pendiente", QUOTED: "Cotizada",
  EXCLUDED: "Excluida", NOT_APPLICABLE: "No aplica",
};
const currency = new Intl.NumberFormat("es-MX", { style: "currency", currency: "MXN" });
const measure = new Intl.NumberFormat("es-MX", { maximumFractionDigits: 4 });

type Part = {
  elementId: number;
  name: string;
  level: string | null;
  space: string;
  type: string;
  quantity: number | null;
  unit: string | null;
  materialCost: number | null;
  status: keyof typeof statuses;
  pending: string[];
  pendingIfIncluded: string[];
  recipe: string | null;
};
type Review = {
  outcome: "REVIEW" | "CLARIFY";
  matches: Part[];
  exclusions: Part[];
  question: string;
  projectPending: string[];
};

export function QuotationReviewPanel({ projectId, dirty, onOpenPart }: {
  projectId: number;
  dirty: boolean;
  onOpenPart?: (id: number) => void;
}) {
  const path = `/projects/${projectId}/quotation-review`;
  const [availability, setAvailability] = useState<"idle" | "loading" | "available" | "disabled" | "error">("idle");
  const [request, setRequest] = useState("");
  const [result, setResult] = useState<Review | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  async function checkAvailability() {
    setAvailability("loading");
    try {
      const response = await api<{ available: boolean }>(path);
      setAvailability(response.available ? "available" : "disabled");
    } catch {
      setAvailability("error");
    }
  }

  async function review() {
    setBusy(true);
    setError("");
    setResult(null);
    try {
      setResult(await api<Review>(path, "POST", { request: request.trim() }));
    } catch (error) {
      setError(error instanceof Error ? error.message : "No se pudo revisar el alcance.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <details className="rounded-xl border border-stone-200 p-4"
      onToggle={event => {
        if (event.currentTarget.open && availability === "idle") void checkAvailability();
      }}>
      <summary className="cursor-pointer font-semibold text-[#172b3a]">Revisar alcance con IA</summary>
      <div className="mt-3 space-y-3 text-sm">
        {availability === "loading" && <p role="status">Comprobando disponibilidad…</p>}
        {availability === "disabled" && <p>La revisión con IA está desactivada en esta instalación.</p>}
        {availability === "error" && <div role="alert">
          No se pudo comprobar la disponibilidad de la IA.{" "}
          <button type="button" className="font-medium text-brand-700 underline"
            onClick={() => void checkAvailability()}>Reintentar</button>
        </div>}
        {availability === "available" && <form className="space-y-2" onSubmit={event => {
          event.preventDefault();
          if (request.trim() && !busy) void review();
        }}>
          <label className="block font-medium" htmlFor="quotation-review-request">Alcance que quieres cotizar</label>
          <textarea id="quotation-review-request" className="w-full rounded-md border border-stone-300 p-2"
            rows={3} maxLength={1200} required disabled={busy} value={request}
            placeholder="Quiero cotizar los muros de planta baja sin acabados. ¿Qué me falta?"
            aria-describedby="quotation-review-provider"
            onChange={event => setRequest(event.target.value)} />
          <p id="quotation-review-provider" className="text-slate-600">
            Al consultar, se envían a OpenAI tu solicitud y los nombres, ubicaciones, tipos e identificadores de las partidas,
            además de los nombres de recetas y trabajos.
          </p>
          {dirty && <p className="text-slate-700" role="status">La revisión usa el alcance y el inventario guardados.</p>}
          <button className="rounded bg-brand-600 px-4 py-2 font-semibold text-white disabled:opacity-50"
            disabled={busy || !request.trim()}>{busy ? "Revisando…" : "Consultar"}</button>
        </form>}
        {error && <p role="alert" className="text-red-800">{error}</p>}
        {result?.outcome === "CLARIFY" && <div role="status" className="rounded-md bg-amber-50 p-3 text-amber-950">
          <p className="font-semibold">{result.question}</p>
          <p>Amplía tu consulta con la aclaración y vuelve a enviarla.</p>
        </div>}
        {result?.outcome === "REVIEW" && <div className="space-y-4" aria-label="Resultado de la revisión">
          <PartList title="Partidas que coinciden" parts={result.matches}
            empty="Sin coincidencias con el alcance solicitado." onOpenPart={onOpenPart} />
          <PartList title="Exclusiones sugeridas" parts={result.exclusions}
            empty="Sin exclusiones sugeridas." onOpenPart={onOpenPart} />
          {result.projectPending.length > 0 && <div>
            <h4 className="font-semibold">Pendientes generales de la cotización</h4>
            <ul className="ml-5 list-disc">{result.projectPending.map(item => <li key={item}>{item}</li>)}</ul>
          </div>}
        </div>}
      </div>
    </details>
  );
}

function PartList({ title, parts, empty, onOpenPart }: {
  title: string;
  parts: Part[];
  empty: string;
  onOpenPart?: (id: number) => void;
}) {
  return <section className="space-y-1">
    <h4 className="font-semibold">{title}</h4>
    {parts.length === 0 ? <p className="text-slate-600">{empty}</p> :
      <ul className="divide-y divide-stone-200">
        {parts.map(part => {
          const additional = part.pendingIfIncluded.filter(item => !part.pending.includes(item));
          return <li key={part.elementId} className="space-y-1 py-2">
            <p className="font-medium">{part.name} <span className="font-normal text-slate-600">· {part.level ?? "Nivel sin definir"} · {part.space}</span></p>
            <dl className="flex flex-wrap gap-x-4 text-slate-700">
              <div><dt className="inline font-medium">Cantidad </dt><dd className="inline">{part.quantity == null ? "Pendiente" : `${measure.format(part.quantity)} ${part.unit ?? ""}`}</dd></div>
              <div><dt className="inline font-medium">Material estimado </dt><dd className="inline">{part.materialCost == null ? "Pendiente" : currency.format(part.materialCost)}</dd></div>
              <div><dt className="inline font-medium">Estado </dt><dd className="inline">{statuses[part.status]}</dd></div>
              {part.recipe && <div><dt className="inline font-medium">Receta </dt><dd className="inline">{part.recipe}</dd></div>}
            </dl>
            {part.pending.length > 0 && <ul className="ml-5 list-disc">{part.pending.map(item => <li key={item}>{item}</li>)}</ul>}
            {additional.length > 0 && <div>
              <p className="font-medium">Datos necesarios para incluirla</p>
              <ul className="ml-5 list-disc">{additional.map(item => <li key={item}>{item}</li>)}</ul>
            </div>}
            {onOpenPart && <button type="button" className="font-medium text-brand-700 underline"
              onClick={() => onOpenPart(part.elementId)}>Ir a la partida {part.name}</button>}
          </li>;
        })}
      </ul>}
  </section>;
}
