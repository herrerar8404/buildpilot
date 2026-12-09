import type { PointerEvent } from "react";
import type { Footprint } from "../utils/planEditing";
import { outline } from "../utils/planEditing";
import type { PlanPoint } from "../utils/polygon";

export type PlanTool = "select" | "rectangle" | "polygon" | "move" | "resize" | "vertex" | "opening";
export const planWidth = 920;
export const planHeight = 560;

export function PlanDrawingLayer({ tool, draft, vertices, selected, rejected, project,
  onStart, onMove, onFinish, onCancel }: {
  tool: PlanTool;
  draft: Footprint | null;
  vertices: PlanPoint[];
  selected: Footprint | null;
  rejected: boolean;
  project: (point: PlanPoint) => PlanPoint;
  onStart: (event: PointerEvent<SVGElement>, vertex?: number) => void;
  onMove: (event: PointerEvent<SVGElement>) => void;
  onFinish: (event: PointerEvent<SVGElement>) => void;
  onCancel: () => void;
}) {
  if (tool === "select" || tool === "opening") return null;
  const preview = draft ? outline(draft) : vertices;
  const points = preview.map(project).map(p => `${p.x},${p.y}`).join(" ");
  const colour = rejected ? "#b91c1c" : "#116b73";
  return <g>
    <rect data-testid="plan-drawing-layer" width={planWidth} height={planHeight} fill="transparent"
      className="cursor-crosshair" style={{ touchAction: "none" }}
      onPointerDown={onStart} onPointerMove={onMove} onPointerUp={onFinish} onPointerCancel={onCancel} />
    {draft ? <polygon points={points} fill={colour} fillOpacity={0.13} stroke={colour} strokeWidth={2} strokeDasharray="6 3" pointerEvents="none" />
      : preview.length > 0 && <polyline points={points} stroke={colour} strokeWidth={2} fill="none" pointerEvents="none" />}
    {tool === "polygon" && preview.map((point, index) => {
      const p = project(point);
      return <circle key={index} cx={p.x} cy={p.y} r={4} fill={colour} pointerEvents="none" />;
    })}
    {tool === "vertex" && (draft ?? selected) && outline((draft ?? selected)!).map((point, index) => {
      const p = project(point);
      return <circle key={index} data-testid="plan-vertex-handle" cx={p.x} cy={p.y} r={6} stroke={colour}
        fill="white" strokeWidth={2} className="cursor-grab" style={{ touchAction: "none" }}
        onPointerDown={event => onStart(event, index)} onPointerMove={onMove} onPointerUp={onFinish} onPointerCancel={onCancel} />;
    })}
  </g>;
}
