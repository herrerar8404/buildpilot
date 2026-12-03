import { invalidPolygon, polygonArea, polygonBounds, type PlanPoint } from "../utils/polygon";
export function ContourEditor({ points, onChange, label, local = false }: { points: PlanPoint[]; onChange: (points: PlanPoint[]) => void; label: string; local?: boolean }) {
  const bounds = polygonBounds(points);
  return <fieldset className="space-y-2 rounded border border-slate-200 p-3" aria-label={`Contorno ${label}`}>
    <legend className="font-semibold">Contorno {label}</legend>
    <p className="text-xs">Vértices consecutivos en metros; no repitas el primero al final. {local ? "Coordenadas locales, mínimo X=0 e Y=0; usa posición del espacio para trasladarlo." : "Coordenadas globales del proyecto."} Al guardar se normalizan inicio y sentido; consulta después los lados confirmados.</p>
    {points.map((point, index) => <div key={index} className="flex flex-wrap items-end gap-2">
      {(["x", "y"] as const).map(axis => <label key={axis} className="text-sm">{axis.toUpperCase()} vértice {index + 1} {label}<input className="block w-28 rounded border p-2" type="number" required min="0" step="0.01" value={point[axis]} onChange={e => onChange(points.map((p, i) => i === index ? { ...p, [axis]: Number(e.target.value) } : p))} /></label>)}
      <button type="button" className="p-2 text-sm text-red-700" onClick={() => onChange(points.filter((_, i) => i !== index))}>Quitar vértice {index + 1} {label}</button>
    </div>)}
    <button type="button" className="rounded border p-2 text-sm" disabled={points.length >= 100} onClick={() => onChange([...points, { x: 0, y: 0 }])}>Añadir vértice {label}</button>
    <svg className="h-40 w-full rounded border bg-slate-50" viewBox={`${bounds.x - .2} ${bounds.y - .2} ${Math.max(bounds.width, 1) + .4} ${Math.max(bounds.length, 1) + .4}`} role="img" aria-label={`Vista previa contorno ${label}`}>
      <polygon points={points.map(p => `${p.x},${p.y}`).join(" ")} fill="#dbeafe" stroke="#2563eb" strokeWidth=".03" />
      {points.map((point, index) => <text key={index} x={point.x} y={point.y} fontSize=".16" fill="#0f172a">{index + 1}</text>)}
    </svg>
    {invalidPolygon(points, local) ? <p role="status" className="text-sm text-amber-800">Revisa el contorno: mínimo 3 vértices distintos, área positiva y lados sin cruces. La validación definitiva se realiza al guardar.</p> : <p className="text-sm">Área de vista previa: {polygonArea(points).toFixed(4)} m².</p>}
  </fieldset>;
}
