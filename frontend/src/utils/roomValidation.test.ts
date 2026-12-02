import { describe, expect, it } from "vitest";
import type { RoomFormValues } from "../types/floorPlan";
import { hasInvalidRoomValues } from "./roomValidation";

const valid: RoomFormValues = {
  geometryMode: "PHYSICAL_WALLS", name: "Terraza", roomType: "PATIO",
  shapeType: "RECTANGLE", wallCount: "0", width: "6", length: "5",
  height: "3", positionX: "0", positionY: "0",
};

describe("room validation", () => {
  it("accepts an open rectangular physical space without walls", () => {
    expect(hasInvalidRoomValues(valid)).toBe(false);
  });
  it.each([
    { name: " " }, { width: "" }, { length: "0" }, { height: "-1" },
    { width: "Infinity" }, { positionX: "-0.01" }, { positionY: "" },
    { shapeType: "IRREGULAR" as const },
  ])("rejects incomplete or invalid geometry: %j", change => {
    expect(hasInvalidRoomValues({ ...valid, ...change })).toBe(true);
  });
  it("retains legacy count rules independently of physical geometry", () => {
    expect(hasInvalidRoomValues({ ...valid, geometryMode: "LEGACY", wallCount: "2" })).toBe(true);
    expect(hasInvalidRoomValues({ ...valid, geometryMode: "LEGACY", wallCount: "4" })).toBe(false);
    expect(hasInvalidRoomValues({ ...valid, geometryMode: "LEGACY", shapeType: "OPEN_AREA", wallCount: "2" })).toBe(false);
  });
});
