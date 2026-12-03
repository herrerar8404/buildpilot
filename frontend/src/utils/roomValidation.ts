import { invalidPolygon } from "./polygon";
import type { RoomFormValues } from "../types/floorPlan";

// Compatibility with the existing backend/V8 rules, pending the canonical business decision.
// Estimation eligibility remains a separate RECTANGLE + four walls requirement.
export function hasInvalidRoomValues(values: RoomFormValues): boolean {
  const walls = Number(values.wallCount);
  const minimumWalls = values.shapeType === "OPEN_AREA" ? 2 : 3;
  return (
    values.name.trim().length === 0 ||
    (values.geometryMode === "PHYSICAL_WALLS" ? (values.shapeType !== "RECTANGLE" && values.shapeType !== "IRREGULAR") || (values.shapeType === "IRREGULAR" && invalidPolygon(values.contour ?? [], true)) : (!Number.isInteger(walls) || walls < minimumWalls)) ||
    ![values.width, values.length, values.height].every(
      v => v.trim() !== "" && Number.isFinite(Number(v)) && Number(v) > 0
    ) ||
    ![values.positionX, values.positionY].every(
      v => v.trim() !== "" && Number.isFinite(Number(v)) && Number(v) >= 0
    )
  );
}
