import { SurfaceMaterials } from "./SurfaceMaterials";
import { PhysicalWallsPanel, type WallEditRequest } from "./PhysicalWallsPanel";
import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import type { FloorPlanRoom, RoomOpening } from "../types/floorPlan";
import type { Material } from "../types/material";
import {
  api,
  type Element,
  type Template,
} from "../services/estimationService";

const input = "rounded border border-slate-300 p-2 text-sm w-full";
const button =
  "rounded bg-brand-600 px-3 py-2 text-sm text-white disabled:opacity-50";

export function RoomEstimationPanel({
  room,
  projectId,
  onChanged,
  editRequest,
  wallFormHost,
}: {
  room: FloorPlanRoom;
  projectId: number;
  onChanged: () => Promise<void>;
  editRequest?: WallEditRequest | null;
  wallFormHost?: HTMLDivElement | null;
}) {
  const [openings, setOpenings] = useState<RoomOpening[]>(room.openings ?? []);
  const [elements, setElements] = useState<Element[]>([]);
  const [materials, setMaterials] = useState<Material[]>([]);
  const [templates, setTemplates] = useState<Template[]>([]);
  const [busy, setBusy] = useState(true);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");

  useEffect(() => {
    if (room.geometryMode === "PHYSICAL_WALLS") return;
    let active = true;
    setBusy(true);
    setOpenings(room.openings ?? []);
    setElements([]);
    setError("");
    setMessage("");
    Promise.all([
      api<Element[]>(`/rooms/${room.id}/construction-elements`),
      api<Material[]>("/materials"),
      api<Template[]>("/construction-templates"),
      api<FloorPlanRoom>(`/rooms/${room.id}`),
    ])
      .then(([e, m, t, saved]) => {
        if (active) {
          setElements(e);
          setMaterials(m);
          setTemplates(t);
          setOpenings(saved.openings ?? []);
        }
      })
      .catch((e) => {
        if (active) setError(e.message);
      })
      .finally(() => {
        if (active) setBusy(false);
      });
    return () => {
      active = false;
    };
  }, [room]);

  async function estimate() {
    setBusy(true);
    setError("");
    setMessage("");
    try {
      setElements(
        await api<Element[]>(`/rooms/${room.id}/estimation`, "PUT", {
          openings,
        }),
      );
      setMessage(
        "Superficies y materiales recalculados. Las aberturas quedaron guardadas.",
      );
    } catch (e) {
      setError(e instanceof Error ? e.message : "No se pudo estimar");
    } finally {
      setBusy(false);
    }
  }

  if (room.geometryMode === "PHYSICAL_WALLS")
    return <PhysicalWallsPanel room={room} projectId={projectId} onChanged={onChanged} editRequest={editRequest} wallFormHost={wallFormHost} />;

  if (room.shapeType !== "RECTANGLE" || room.wallCount !== 4)
    return (
      <section className="rounded-xl bg-white p-4">
        <p>
          Estimación pendiente: solo se admiten rectángulos de 4 paredes. La
          geometría abierta/irregular requiere una decisión de negocio.
        </p>
      </section>
    );
  return (
    <section className="space-y-4 rounded-xl bg-white p-4 shadow-sm ring-1 ring-slate-200">
      <h3 className="text-lg font-semibold">Estimación anterior: {room.name}</h3>
      <p className="text-sm text-slate-600">Se conservan las superficies y aberturas del modelo anterior. No se convierten ni eliminan automáticamente.</p>
      <button type="button" className={button} disabled={busy} onClick={() => void (async () => {
        setBusy(true); setError("");
        try { await api(`/rooms/${room.id}/walls/initialize`, "POST"); await onChanged(); }
        catch (e) { setError(e instanceof Error ? e.message : "No se pudo adoptar el modelo físico"); }
        finally { setBusy(false); }
      })()}>Adoptar muros físicos (solo espacios sin estimaciones ni aberturas)</button>
      <p className="text-sm text-slate-600">
        Paredes 1 y 3: ancho × altura. Paredes 2 y 4: largo × altura. Piso y
        techo: ancho × largo. Aberturas contadas lado a lado; no se modelan
        posiciones ni paredes compartidas.
      </p>
      <fieldset disabled={busy} className="space-y-3">
        <legend className="font-medium">Puertas y ventanas medidas</legend>
        {openings.map((o, i) => (
          <div key={i} className="grid gap-2 sm:grid-cols-5">
            <label>
              Tipo
              <select
                aria-label={`Tipo abertura ${i + 1}`}
                className={input}
                value={o.type}
                onChange={(e) =>
                  setOpenings(
                    openings.map((x, j) =>
                      j === i
                        ? { ...x, type: e.target.value as RoomOpening["type"] }
                        : x,
                    ),
                  )
                }
              >
                <option value="DOOR">Puerta</option>
                <option value="WINDOW">Ventana</option>
              </select>
            </label>
            <label>
              Pared
              <select
                className={input}
                value={o.wallNumber}
                onChange={(e) =>
                  setOpenings(
                    openings.map((x, j) =>
                      j === i
                        ? { ...x, wallNumber: Number(e.target.value) }
                        : x,
                    ),
                  )
                }
              >
                {[1, 2, 3, 4].map((n) => (
                  <option key={n}>{n}</option>
                ))}
              </select>
            </label>
            <label>
              Ancho (m)
              <input
                className={input}
                type="number"
                min="0.01"
                step="0.01"
                value={o.width || ""}
                onChange={(e) =>
                  setOpenings(
                    openings.map((x, j) =>
                      j === i ? { ...x, width: Number(e.target.value) } : x,
                    ),
                  )
                }
              />
            </label>
            <label>
              Alto (m)
              <input
                className={input}
                type="number"
                min="0.01"
                step="0.01"
                value={o.height || ""}
                onChange={(e) =>
                  setOpenings(
                    openings.map((x, j) =>
                      j === i ? { ...x, height: Number(e.target.value) } : x,
                    ),
                  )
                }
              />
            </label>
            <button
              type="button"
              className="text-red-700"
              onClick={() => setOpenings(openings.filter((_, j) => j !== i))}
            >
              Quitar abertura {i + 1}
            </button>
          </div>
        ))}
        <button
          type="button"
          className={button}
          onClick={() =>
            setOpenings([
              ...openings,
              { type: "DOOR", wallNumber: 1, width: 0, height: 0 },
            ])
          }
        >
          Añadir abertura
        </button>{" "}
        <button
          type="button"
          className={button}
          onClick={() => void estimate()}
        >
          {busy ? "Calculando…" : "Guardar aberturas y generar/recalcular"}
        </button>
      </fieldset>
      {!room.height && (
        <p className="text-amber-800">
          Completa y guarda la altura antes de estimar.
        </p>
      )}
      {error && (
        <p role="alert" className="text-red-700">
          {error}
        </p>
      )}
      {message && (
        <p role="status" className="text-emerald-700">
          {message}
        </p>
      )}
      {elements
        .filter((e) => e.generationKey)
        .map((e) => (
          <SurfaceMaterials
            key={`${e.id}-${e.calculatedArea}`}
            element={e}
            materials={materials}
            templates={templates}
          />
        ))}
      <Link
        className="inline-block text-brand-700 underline"
        to={`/quotations?projectId=${projectId}`}
      >
        Abrir cotización del proyecto y PDF
      </Link>
    </section>
  );
}
