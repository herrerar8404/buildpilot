import { useEffect, useState } from "react";
import type { Material } from "../types/material";
import { api, type Element, type MaterialLine, type Template } from "../services/estimationService";
const input = "rounded border border-slate-300 p-2 text-sm w-full";
const button = "rounded bg-brand-600 px-3 py-2 text-sm text-white disabled:opacity-50";

export function SurfaceMaterials({
  element,
  materials,
  templates,
}: {
  element: Element;
  materials: Material[];
  templates: Template[];
}) {
  const [lines, setLines] = useState<MaterialLine[]>([]);
  const [materialId, setMaterialId] = useState("");
  const [rate, setRate] = useState("");
  const [waste, setWaste] = useState("0");
  const [templateId, setTemplateId] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  useEffect(() => {
    let active = true;
    api<MaterialLine[]>(`/construction-elements/${element.id}/materials`)
      .then((l) => {
        if (active) setLines(l);
      })
      .catch((e) => {
        if (active) setError(e.message);
      });
    return () => {
      active = false;
    };
  }, [element]);
  async function change(action: () => Promise<unknown>) {
    setBusy(true);
    setError("");
    try {
      await action();
      setLines(
        await api<MaterialLine[]>(
          `/construction-elements/${element.id}/materials`,
        ),
      );
    } catch (e) {
      setError(e instanceof Error ? e.message : "No se pudo guardar");
    } finally {
      setBusy(false);
    }
  }
  return (
    <section className="space-y-3 border-t border-slate-200 pt-3">
      <h4 className="font-semibold">
        {element.name}: {Number(element.calculatedArea).toFixed(4)} m² netos
      </h4>
      <div className="overflow-x-auto">
        <table className="w-full text-left text-sm">
          <thead>
            <tr>
              {[
                "Material",
                "Consumo/u por m²",
                "Base",
                "Merma %",
                "Cantidad final",
                "Precio unitario",
                "Costo",
                "",
              ].map((s, i) => (
                <th className="p-2" key={i}>
                  {s}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {lines.map((l) => (
              <tr key={l.id}>
                <td className="p-2">
                  {l.materialName} ({l.materialUnitMeasure})
                </td>
                <td>{l.performancePerM2}</td>
                <td>{l.requiredQuantity}</td>
                <td>{l.wastePercentage}</td>
                <td>{l.finalQuantity}</td>
                <td>${l.materialUnitPrice}</td>
                <td>${l.calculatedCost}</td>
                <td>
                  <button
                    disabled={busy}
                    className="text-red-700"
                    onClick={() =>
                      void change(() =>
                        api(`/element-materials/${l.id}`, "DELETE"),
                      )
                    }
                  >
                    Quitar {l.materialName}
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <p className="text-sm">
        Costo de superficie: $
        {lines.reduce((s, l) => s + Number(l.calculatedCost), 0).toFixed(2)}
      </p>
      <form
        className="grid gap-2 sm:grid-cols-4"
        onSubmit={(e) => {
          e.preventDefault();
          void change(() =>
            api(
              `/construction-elements/${element.id}/materials/${materialId}`,
              "POST",
              {
                performancePerM2: Number(rate),
                requiredQuantity: Number(
                  (Number(rate) * Number(element.calculatedArea)).toFixed(4),
                ),
                wastePercentage: Number(waste),
              },
            ),
          );
        }}
      >
        <label>
          Material
          <select
            required
            disabled={busy}
            className={input}
            value={materialId}
            onChange={(e) => setMaterialId(e.target.value)}
          >
            <option value="">Seleccionar</option>
            {materials
              .filter((m) => m.isActive)
              .map((m) => (
                <option key={m.id} value={m.id}>
                  {m.name} ({m.unitMeasure})
                </option>
              ))}
          </select>
        </label>
        <label>
          Consumo por m²
          <input
            required
            disabled={busy}
            className={input}
            type="number"
            min="0.0001"
            step="0.0001"
            value={rate}
            onChange={(e) => setRate(e.target.value)}
          />
        </label>
        <label>
          Merma %
          <input
            required
            disabled={busy}
            className={input}
            type="number"
            min="0"
            step="0.01"
            value={waste}
            onChange={(e) => setWaste(e.target.value)}
          />
        </label>
        <button disabled={busy} className={button}>
          Agregar material
        </button>
      </form>
      {lines.length === 0 && (
        <div className="flex gap-2">
          <select
            aria-label={`Plantilla ${element.name}`}
            className={input}
            disabled={busy}
            value={templateId}
            onChange={(e) => setTemplateId(e.target.value)}
          >
            <option value="">Plantilla existente</option>
            {templates
              .filter(
                (t) =>
                  t.active &&
                  t.unitType === "M2" &&
                  t.templateMaterialsCount > 0,
              )
              .map((t) => (
                <option key={t.id} value={t.id}>
                  {t.name}
                </option>
              ))}
          </select>
          <button
            className={button}
            disabled={busy || !templateId}
            onClick={() =>
              void change(() =>
                api(
                  `/construction-elements/${element.id}/apply-template/${templateId}`,
                  "POST",
                ),
              )
            }
          >
            Aplicar
          </button>
        </div>
      )}
      <p className="text-xs text-slate-500">
        Cantidad = área neta × consumo; final = cantidad × (1 + merma/100). Usa
        quitar/agregar para cambiar el consumo. Las plantillas vacías requieren
        configurar sus materiales en la API existente.
      </p>
      {error && (
        <p role="alert" className="text-red-700">
          {error}
        </p>
      )}
    </section>
  );
}
