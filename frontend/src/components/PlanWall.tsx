import type { PhysicalWallGeometry } from "../types/floorPlan";

export function PlanWall({ wall, start, end, scale, selected, dimensions, onSelect, reference = false }: {
  wall: PhysicalWallGeometry;
  start: [number, number];
  end: [number, number];
  scale: number;
  selected: boolean;
  dimensions: boolean;
  onSelect: (offset?: number) => void;
  reference?: boolean;
}) {
  const dx = end[0] - start[0];
  const dy = end[1] - start[1];
  const length = Math.hypot(dx, dy);
  if (length <= 0 || wall.length <= 0) return null;
  const angle = Math.atan2(dy, dx) * 180 / Math.PI;
  const thickness = Math.max(3, wall.thickness * scale);
  const ink = selected ? "#116b73" : "#172b3a";
  const openings = wall.openings.map((opening, index) => ({
    ...opening, index,
    start: Math.max(0, opening.x / wall.length * length),
    end: Math.min(length, (opening.x + opening.width) / wall.length * length),
  })).filter(opening => opening.end > opening.start).sort((a, b) => a.start - b.start);
  const segments: [number, number][] = [];
  let cursor = 0;
  for (const opening of openings) {
    if (opening.start > cursor) segments.push([cursor, opening.start]);
    cursor = Math.max(cursor, opening.end);
  }
  if (cursor < length) segments.push([cursor, length]);

  return <g data-testid={reference ? undefined : "physical-wall-line"} role={reference ? undefined : "button"}
    tabIndex={reference ? undefined : 0} aria-hidden={reference || undefined}
    aria-label={reference ? undefined : `Seleccionar muro ${wall.name}`} aria-pressed={reference ? undefined : selected}
    opacity={reference ? 0.2 : 1} pointerEvents={reference ? "none" : undefined}
    className="plan-wall cursor-pointer"
    transform={`translate(${start.join(" ")}) rotate(${angle})`}
    onClick={reference ? undefined : event => {
      const matrix = event.currentTarget.getScreenCTM();
      if (!matrix) { onSelect(); return; }
      const along = new DOMPoint(event.clientX, event.clientY).matrixTransform(matrix.inverse()).x;
      onSelect(Math.min(wall.length, Math.max(0, Number((along / length * wall.length).toFixed(4)))));
    }} onKeyDown={event => {
      if (!reference && (event.key === "Enter" || event.key === " ")) {
        event.preventDefault();
        onSelect();
      }
    }}>
    <title>{wall.name} · {wall.length} m</title>
    <line className="plan-wall-focus" x2={length} stroke="#116b73" strokeWidth={thickness + 8}
      strokeOpacity={0} pointerEvents="none" />
    {segments.map(([from, to]) => <line key={from} x1={from} x2={to}
      stroke={ink} strokeWidth={thickness} />)}
    {openings.map(opening => <g key={opening.id ?? opening.index} data-testid={reference ? undefined : `plan-opening-${opening.type.toLowerCase()}`}>
      <title>{opening.type === "WINDOW" ? "Ventana" : "Puerta"} · {opening.width} m</title>
      {opening.type === "WINDOW" ? <>
        <rect x={opening.start} y={-thickness / 2} width={opening.end - opening.start} height={thickness}
          fill="#dceff0" stroke={ink} strokeWidth={0.8} />
        <line x1={opening.start} x2={opening.end} stroke={ink} strokeWidth={0.8} />
      </> : <line x1={opening.start} x2={opening.end} stroke={ink} strokeWidth={1} strokeDasharray="3 2" />}
    </g>)}
    {selected && <>
      <circle r={3} fill="white" stroke={ink} />
      <circle cx={length} r={3} fill="white" stroke={ink} />
      {dimensions && <text x={length / 2} y={-thickness / 2 - 7} textAnchor="middle"
        transform={Math.abs(angle) > 90 ? `rotate(180 ${length / 2} ${-thickness / 2 - 7})` : undefined}
        fill={ink} fontSize={11}>{wall.length.toLocaleString("es-MX")} m</text>}
    </>}
    <line x2={length} stroke="transparent" strokeWidth={Math.max(12, thickness)} />
  </g>;
}
