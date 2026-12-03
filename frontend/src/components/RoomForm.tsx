import { ContourEditor } from "./ContourEditor";
import { rectanglePoints, type PlanPoint } from "../utils/polygon";
import type { ChangeEvent } from "react";
import type { RoomFormValues, RoomShapeType, RoomType } from "../types/floorPlan";

type RoomFormProps = {
  values: RoomFormValues;
  onChange: (field: keyof RoomFormValues, value: string) => void;
  disabled?: boolean;
  onContourChange?: (points: PlanPoint[]) => void;
};

const ROOM_TYPES: RoomType[] = [
  "BEDROOM",
  "KITCHEN",
  "LIVING_ROOM",
  "BATHROOM",
  "DINING_ROOM",
  "GARAGE",
  "OFFICE",
  "PATIO",
  "OTHER"
];

const SHAPE_TYPES: RoomShapeType[] = ["RECTANGLE", "OPEN_AREA", "IRREGULAR"];

function buildInputClass(disabled?: boolean): string {
  return `w-full rounded-md border border-slate-300 px-3 py-2 text-sm text-slate-900 outline-none transition ${
    disabled ? "bg-slate-100 text-slate-500" : "focus:border-brand-600 focus:ring-2 focus:ring-blue-100"
  }`;
}

function handleInput(
  event: ChangeEvent<HTMLInputElement | HTMLSelectElement>,
  onChange: (field: keyof RoomFormValues, value: string) => void
): void {
  const { name, value } = event.target;
  onChange(name as keyof RoomFormValues, value);
}

function getShapeHint(shapeType: RoomShapeType): string {
  if (shapeType === "OPEN_AREA") {
    return "Área abierta: reglas definitivas pendientes; sin estimación automática.";
  }
  if (shapeType === "IRREGULAR") {
    return "Área irregular: reglas definitivas pendientes; sin estimación automática.";
  }
  return "Estimación disponible únicamente con 4 paredes y medidas explícitas.";
}

export function RoomForm({ values, onChange, disabled = false, onContourChange }: RoomFormProps) {
  const shapeType = values.shapeType;
  const wallCountMin = shapeType === "OPEN_AREA" ? 2 : 3;

  function handleShapeChange(value: string): void {
    const nextShape = value as RoomShapeType;
    onChange("shapeType", nextShape);
    if (values.geometryMode === "LEGACY" && nextShape === "RECTANGLE") onChange("wallCount", "4");
    if (values.geometryMode === "PHYSICAL_WALLS") {
      if (nextShape === "RECTANGLE") onContourChange?.([]);
      else if (!(values.contour?.length)) onContourChange?.(rectanglePoints({ x: 0, y: 0, width: Number(values.width), length: Number(values.length) }));
    }
  }

  return (
    <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
      <label className="sm:col-span-2">
        <span className="mb-1 block text-sm font-medium text-slate-700">Nombre de habitación</span>
        <input
          name="name"
          value={values.name}
          onChange={(event) => handleInput(event, onChange)}
          className={buildInputClass(disabled)}
          placeholder="Sala"
          disabled={disabled}
          required
        />
      </label>

      <label>
        <span className="mb-1 block text-sm font-medium text-slate-700">Tipo de habitación</span>
        <select
          name="roomType"
          value={values.roomType}
          onChange={(event) => handleInput(event, onChange)}
          className={buildInputClass(disabled)}
          disabled={disabled}
        >
          {ROOM_TYPES.map((type) => (
            <option key={type} value={type}>
              {type.replace(/_/g, " ")}
            </option>
          ))}
        </select>
      </label>

      <label>
        <span className="mb-1 block text-sm font-medium text-slate-700">Forma arquitectónica</span>
        <select
          name="shapeType"
          value={shapeType}
          onChange={(event) => handleShapeChange(event.target.value)}
          className={buildInputClass(disabled)}
          disabled={disabled}
        >
          {(values.geometryMode === "PHYSICAL_WALLS" ? ["RECTANGLE", "IRREGULAR"] : SHAPE_TYPES).map((type) => (
            <option key={type} value={type}>
              {type.replace(/_/g, " ")}
            </option>
          ))}
        </select>
      </label>

      <p className="sm:col-span-2 rounded-md bg-slate-50 px-3 py-2 text-xs text-slate-600">{values.geometryMode === "PHYSICAL_WALLS" ? "Contorno independiente de sus muros. Configura abajo los tramos existentes; piso y cubierta no se generan automáticamente." : getShapeHint(shapeType)}</p>

      {values.geometryMode === "PHYSICAL_WALLS" && <div className="sm:col-span-2 space-y-3">
        <label>Condición del espacio<select className={buildInputClass(disabled)} disabled={disabled} value={values.enclosure ?? "UNSPECIFIED"} onChange={e => onChange("enclosure", e.target.value)}><option value="UNSPECIFIED">Sin declarar</option><option value="OPEN">Abierto</option><option value="CLOSED">Cerrado</option></select></label>
        <p className="text-xs text-slate-600">La condición no crea muros ni certifica que el espacio esté físicamente cerrado.</p>
        {shapeType === "IRREGULAR" && <fieldset disabled={disabled}><ContourEditor label="del espacio" local points={values.contour ?? []} onChange={points => onContourChange?.(points)} /></fieldset>}
      </div>}

      <label>
        <span className="mb-1 block text-sm font-medium text-slate-700">Altura (m), obligatoria</span>
        <input type="number" step="0.01" min="0.01" name="height" value={values.height}
          onChange={(event) => handleInput(event, onChange)} className={buildInputClass(disabled)} disabled={disabled} required />
      </label>
      <label>
        <span className="mb-1 block text-sm font-medium text-slate-700">Ancho (m)</span>
        <input
          type="number"
          step="0.01"
          min="0.01"
          name="width"
          readOnly={values.geometryMode === "PHYSICAL_WALLS" && shapeType === "IRREGULAR"}
          value={values.width}
          onChange={(event) => handleInput(event, onChange)}
          className={buildInputClass(disabled)}
          disabled={disabled}
          required
        />
      </label>

      <label>
        <span className="mb-1 block text-sm font-medium text-slate-700">Largo (m)</span>
        <input
          type="number"
          step="0.01"
          min="0.01"
          name="length"
          readOnly={values.geometryMode === "PHYSICAL_WALLS" && shapeType === "IRREGULAR"}
          value={values.length}
          onChange={(event) => handleInput(event, onChange)}
          className={buildInputClass(disabled)}
          disabled={disabled}
          required
        />
      </label>

      <label>
        <span className="mb-1 block text-sm font-medium text-slate-700">Posición X (m)</span>
        <input
          type="number"
          step="0.01"
          min="0"
          name="positionX"
          value={values.positionX}
          onChange={(event) => handleInput(event, onChange)}
          className={buildInputClass(disabled)}
          disabled={disabled}
          required
        />
      </label>

      <label>
        <span className="mb-1 block text-sm font-medium text-slate-700">Posición Y (m)</span>
        <input
          type="number"
          step="0.01"
          min="0"
          name="positionY"
          value={values.positionY}
          onChange={(event) => handleInput(event, onChange)}
          className={buildInputClass(disabled)}
          disabled={disabled}
          required
        />
      </label>

      {values.geometryMode === "PHYSICAL_WALLS" ? <p className="sm:col-span-2 text-sm text-slate-600">Tramos de muro: {values.wallCount}. Se deriva de los muros guardados, no de la forma del contorno.</p> : <label className="sm:col-span-2">
        <span className="mb-1 block text-sm font-medium text-slate-700">Número de paredes</span>
        <input
          type="number"
          step="1"
          min={wallCountMin}
          name="wallCount"
          value={values.wallCount}
          onChange={(event) => onChange("wallCount", event.target.value)}
          className={buildInputClass(disabled)}
          disabled={disabled}
          required
        />
      </label>}
    </div>
  );
}
