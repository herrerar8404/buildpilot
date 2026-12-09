import { useEffect, useRef, useState, type PointerEvent } from "react";
import type { PlanTool } from "../components/PlanDrawingLayer";
import { FloorPlanRequestError, getFloorPlan, updateRoom } from "../services/floorPlanService";
import type { FloorPlanRoom, RoomFormValues } from "../types/floorPlan";
import { footprint, metres, outline, polygonFootprint, roomGeometryRequest, snapPoint, type Footprint } from "../utils/planEditing";
import type { PlanPoint } from "../utils/polygon";

type Gesture = { origin: PlanPoint; shape?: Footprint; vertex?: number };
type GeometryChange = { roomId: number; before: Footprint; after: Footprint; expected: string };
const geometry = (room: FloorPlanRoom) => JSON.stringify([room.levelId, footprint(room), room.height, room.shapeType, room.walls]);

export function usePlanGeometryEditor({
  projectId, levelId, rooms, selectedRoom, layout, onUpdated, onDraw,
}: {
  projectId: number | null;
  levelId: number | null;
  rooms: FloorPlanRoom[];
  selectedRoom: FloorPlanRoom | null;
  layout: { landX: number; landY: number; scale: number };
  onUpdated: () => Promise<void>;
  onDraw: (values: Partial<RoomFormValues>) => void;
}) {
  const svg = useRef<SVGSVGElement>(null);
  const gesture = useRef<Gesture | null>(null);
  const [tool, setTool] = useState<PlanTool>("select");
  const [draft, setDraft] = useState<Footprint | null>(null);
  const [vertices, setVertices] = useState<PlanPoint[]>([]);
  const [grid, setGrid] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [affected, setAffected] = useState<number[]>([]);
  const [past, setPast] = useState<GeometryChange[]>([]);
  const [future, setFuture] = useState<GeometryChange[]>([]);
  const selected = selectedRoom && footprint(selectedRoom);

  function choose(next: PlanTool) {
    gesture.current = null;
    setTool(next);
    setDraft(null);
    setVertices([]);
    setError("");
    setAffected([]);
  }

  useEffect(() => {
    choose("select");
    setPast([]);
    setFuture([]);
  }, [projectId, levelId]);

  const project = ({ x, y }: PlanPoint) => ({ x: layout.landX + x * layout.scale, y: layout.landY + y * layout.scale });

  function rawPoint(event: PointerEvent<SVGElement>): PlanPoint | null {
    const matrix = svg.current?.getScreenCTM();
    if (!matrix) return null;
    const point = new DOMPoint(event.clientX, event.clientY).matrixTransform(matrix.inverse());
    return { x: (point.x - layout.landX) / layout.scale, y: (point.y - layout.landY) / layout.scale };
  }

  function snap(point: PlanPoint, excludeSelected = false) {
    return snapPoint(point, rooms.filter(room => !excludeSelected || room.id !== selectedRoom?.id), 8 / layout.scale, grid);
  }

  function start(event: PointerEvent<SVGElement>, vertex?: number) {
    if (busy || event.button !== 0) return;
    const origin = rawPoint(event);
    if (!origin) return;
    setError("");
    setAffected([]);
    if (tool === "polygon") {
      const point = snap(origin);
      setVertices(previous => previous.length >= 100 ? previous : [...previous, point]);
      return;
    }
    if (tool !== "rectangle" && !selected) return;
    if (tool === "vertex" && vertex == null) return;
    gesture.current = {
      origin: tool === "rectangle" ? snap(origin) : origin,
      shape: draft ?? selected ?? undefined, vertex,
    };
    event.currentTarget.setPointerCapture(event.pointerId);
  }

  function gestureShape(point: PlanPoint): Footprint | null {
    const current = gesture.current;
    if (!current) return null;
    const { origin, shape, vertex } = current;
    if (tool === "rectangle") {
      const end = snap(point);
      return { x: Math.min(origin.x, end.x), y: Math.min(origin.y, end.y),
        width: metres(Math.abs(end.x - origin.x)), length: metres(Math.abs(end.y - origin.y)) };
    }
    if (!shape) return null;
    if (tool === "move") {
      return { ...shape, ...snap({ x: shape.x + point.x - origin.x, y: shape.y + point.y - origin.y }, true) };
    }
    if (tool === "resize") {
      const end = snap({ x: shape.x + shape.width + point.x - origin.x, y: shape.y + shape.length + point.y - origin.y }, true);
      return { ...shape, width: Math.max(0, metres(end.x - shape.x)), length: Math.max(0, metres(end.y - shape.y)) };
    }
    if (tool === "vertex" && vertex != null) {
      const points = outline(shape);
      points[vertex] = snap(point, true);
      return polygonFootprint(points);
    }
    return null;
  }

  function move(event: PointerEvent<SVGElement>) {
    if (!gesture.current) return;
    const point = rawPoint(event);
    if (!point) return;
    const next = gestureShape(point);
    if (next) setDraft(next);
  }

  function cancelGesture() {
    gesture.current = null;
    setDraft(null);
  }

  function finish(event: PointerEvent<SVGElement>) {
    if (!gesture.current) return;
    const point = rawPoint(event);
    const next = point && gestureShape(point);
    gesture.current = null;
    if (!next || next.width < 0.01 || next.length < 0.01) {
      setDraft(null);
      setError("El contorno debe encerrar un área válida y sus bordes no deben cruzarse.");
      return;
    }
    setDraft(next);
  }

  function confirmDrawing() {
    const next = tool === "polygon" ? polygonFootprint(vertices) : draft;
    if (!next) { setError("Dibuja un contorno válido antes de continuar."); return; }
    onDraw({
      shapeType: next.contour ? "IRREGULAR" : "RECTANGLE", contour: next.contour ?? [],
      width: String(next.width), length: String(next.length),
      positionX: String(next.x), positionY: String(next.y),
    });
    choose("select");
  }

  function report(failure: unknown, roomId: number) {
    setError(failure instanceof Error ? failure.message : "No se pudo guardar el cambio.");
    const related = failure instanceof FloorPlanRequestError
      ? failure.validation?.issues.flatMap(issue => issue.roomIds) ?? []
      : [];
    setAffected([roomId, ...related]);
  }

  async function apply(room: FloorPlanRoom, target: Footprint, expected: string) {
    if (!projectId) throw new Error("Selecciona un proyecto.");
    const latest = (await getFloorPlan(projectId)).rooms.find(candidate => candidate.id === room.id);
    if (!latest || geometry(latest) !== expected) {
      await onUpdated();
      throw new Error("La geometría o sus muros cambiaron. Revisa el plano antes de volver a editar.");
    }
    await updateRoom(room.id, roomGeometryRequest(latest, target));
    const current = (await getFloorPlan(projectId)).rooms.find(candidate => candidate.id === room.id);
    await onUpdated();
    if (!current) throw new Error("El espacio guardado ya no está disponible en el plano.");
    return geometry(current);
  }

  async function save() {
    if (!selectedRoom || !selected || !draft || busy) return;
    if (JSON.stringify(selected) === JSON.stringify(draft)) { choose("select"); return; }
    setBusy(true);
    try {
      const expected = await apply(selectedRoom, draft, geometry(selectedRoom));
      setPast(previous => [...previous, { roomId: selectedRoom.id, before: selected, after: draft, expected }]);
      setFuture([]);
      choose("select");
    } catch (failure) { report(failure, selectedRoom.id); }
    finally { setBusy(false); }
  }

  async function replay(undo: boolean) {
    const history = undo ? past : future;
    const change = history[history.length - 1];
    const room = rooms.find(candidate => candidate.id === change?.roomId);
    if (!change || !room || busy) return;
    setBusy(true);
    setError("");
    try {
      const expected = await apply(room, undo ? change.before : change.after, change.expected);
      if (undo) {
        setPast(past.slice(0, -1));
        setFuture([...future, { ...change, expected }]);
      } else {
        setFuture(future.slice(0, -1));
        setPast([...past, { ...change, expected }]);
      }
      choose("select");
    } catch (failure) { report(failure, room.id); }
    finally { setBusy(false); }
  }

  return {
    svg, tool, choose, draft, vertices, selected, project, grid, setGrid, busy, error, affected,
    start, move, finish, cancelGesture, confirmDrawing, save, replay,
    canUndo: rooms.some(room => room.id === past[past.length - 1]?.roomId),
    canRedo: rooms.some(room => room.id === future[future.length - 1]?.roomId),
  };
}
