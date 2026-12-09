import type { FloorPlanRoom, PhysicalWallGeometry, RoomUpsertRequest } from "../types/floorPlan";
import { invalidPolygon, polygonBounds, rectanglePoints, type PlanPoint } from "./polygon";

export type Footprint = {
  x: number;
  y: number;
  width: number;
  length: number;
  contour?: PlanPoint[];
};

export const metres = (value: number) => Number(value.toFixed(2));

export function footprint(room: FloorPlanRoom): Footprint | null {
  if (room.positionX == null || room.positionY == null || !room.width || !room.length) return null;
  return {
    x: room.positionX, y: room.positionY, width: room.width, length: room.length,
    contour: room.shapeType === "IRREGULAR" && room.contour?.length ? room.contour : undefined,
  };
}

export function outline(shape: Footprint): PlanPoint[] {
  return shape.contour?.map(point => ({ x: metres(shape.x + point.x), y: metres(shape.y + point.y) }))
    ?? rectanglePoints(shape);
}

export function polygonFootprint(points: PlanPoint[]): Footprint | null {
  if (invalidPolygon(points)) return null;
  const bounds = polygonBounds(points);
  return {
    ...bounds,
    width: metres(bounds.width), length: metres(bounds.length),
    contour: points.map(point => ({ x: metres(point.x - bounds.x), y: metres(point.y - bounds.y) })),
  };
}

export function roomGeometryRequest(room: FloorPlanRoom, next: Footprint): RoomUpsertRequest {
  if (!room.height) throw new Error("Completa la altura del espacio antes de editar su geometría.");
  const before = footprint(room);
  const contourChanged = JSON.stringify(before?.contour) !== JSON.stringify(next.contour);
  return {
    expectedRevision: room.editRevision, name: room.name, roomType: room.roomType, geometryMode: room.geometryMode,
    shapeType: room.shapeType, wallCount: room.wallCount, levelId: room.levelId,
    height: room.height, enclosure: room.enclosure,
    positionX: next.x, positionY: next.y, width: next.width, length: next.length,
    contour: contourChanged ? next.contour : undefined,
  };
}

export function snapPoint(point: PlanPoint, rooms: FloorPlanRoom[], tolerance: number, grid: boolean): PlanPoint {
  let closest: PlanPoint | undefined;
  let distance = tolerance;
  for (const room of rooms) {
    const shape = footprint(room);
    if (!shape) continue;
    const points = outline(shape);
    for (let index = 0; index < points.length; index++) {
      const a = points[index];
      const b = points[(index + 1) % points.length];
      const dx = b.x - a.x, dy = b.y - a.y;
      const squaredLength = dx * dx + dy * dy;
      const along = squaredLength > 0 ? ((point.x - a.x) * dx + (point.y - a.y) * dy) / squaredLength : 0;
      const fraction = Math.min(1, Math.max(0, along));
      for (const candidate of [a, { x: a.x + fraction * dx, y: a.y + fraction * dy }]) {
        const gap = Math.hypot(point.x - candidate.x, point.y - candidate.y);
        if (gap < distance) { closest = candidate; distance = gap; }
      }
    }
  }
  const resolved = closest ?? (grid ? { x: Math.round(point.x * 4) / 4, y: Math.round(point.y * 4) / 4 } : point);
  return { x: Math.max(0, metres(resolved.x)), y: Math.max(0, metres(resolved.y)) };
}

export type ShareCandidate = {
  targetRoomId: string;
  from: string;
  length: string;
  targetSideNumber: string;
  targetOffset: string;
};

export function wallShareCandidates(
  wall: PhysicalWallGeometry, rooms: FloorPlanRoom[],
): { room: FloorPlanRoom; values: ShareCandidate }[] {
  const { startX, startY, endX, endY } = wall;
  if (wall.sharedRoomId != null || startX == null || startY == null || endX == null || endY == null) return [];
  const span = Math.hypot(endX - startX, endY - startY);
  const ownerSide = rooms.find(room => room.id === wall.ownerRoomId)?.sides?.find(side => side.number === wall.sideNumber);
  if (!span || !ownerSide) return [];
  const ux = (endX - startX) / span, uy = (endY - startY) / span;
  const round = (n: number) => Number(n.toFixed(4)).toString();
  return rooms.flatMap(room => {
    const { positionX: x, positionY: y } = room;
    if (room.id === wall.ownerRoomId || room.geometryMode !== "PHYSICAL_WALLS" || x == null || y == null) return [];
    return (room.sides ?? []).flatMap(side => {
      const ax = x + side.x1 - startX, ay = y + side.y1 - startY;
      const bx = x + side.x2 - startX, by = y + side.y2 - startY;
      if (Math.abs(ax * uy - ay * ux) > 0.0001 || Math.abs(bx * uy - by * ux) > 0.0001) return [];
      const a = ax * ux + ay * uy, b = bx * ux + by * uy;
      const normals = (b - a) / side.length * ownerSide.interiorSign * side.interiorSign;
      if (normals > -0.999999 || (room.height ?? 0) < wall.height) return [];
      const from = Math.max(0, Math.min(a, b));
      const to = Math.min(span, Math.max(a, b));
      if (to - from < 0.01) return [];
      return [{ room, values: {
        targetRoomId: String(room.id), from: round(from), length: round(to - from),
        targetSideNumber: String(side.number), targetOffset: round(Math.min(Math.abs(from - a), Math.abs(to - a))),
      } }];
    });
  });
}
