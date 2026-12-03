import { describe, expect, it } from "vitest";
import { invalidPolygon, polygonArea, polygonBounds, rectanglePoints } from "./polygon";
const l = [{ x: 0, y: 0 }, { x: 4, y: 0 }, { x: 4, y: 2 }, { x: 2, y: 2 }, { x: 2, y: 4 }, { x: 0, y: 4 }];
describe("polygon capture", () => {
  it("measures the L rather than its bounding rectangle for every winding and start", () => {
    for (let i = 0; i < l.length; i++) for (const points of [[...l.slice(i), ...l.slice(0, i)], [...l.slice(i), ...l.slice(0, i)].reverse()]) {
      expect(invalidPolygon(points, true)).toBe(false);
      expect(polygonArea(points)).toBe(12);
      expect(polygonBounds(points)).toEqual({ x: 0, y: 0, width: 4, length: 4 });
    }
  });
  it("rejects crossings, repeated vertices, degenerate contours and invalid coordinates", () => {
    for (const points of [[], l.slice(0, 2), [...l, l[0]], [{ x: 0, y: 0 }, { x: 1, y: 0 }, { x: 2, y: 0 }],
      [{ x: 0, y: 0 }, { x: 4, y: 4 }, { x: 0, y: 4 }, { x: 4, y: 0 }],
      [{ x: -1, y: 0 }, ...l.slice(1)], [{ x: NaN, y: 0 }, ...l.slice(1)]]) expect(invalidPolygon(points)).toBe(true);
  });
  it("distinguishes local coordinates from global surface placement", () => {
    const translated = l.map(p => ({ x: p.x + 3, y: p.y + 5 }));
    expect(invalidPolygon(translated)).toBe(false);
    expect(invalidPolygon(translated, true)).toBe(true);
    expect(polygonArea(rectanglePoints({ x: 3, y: 5, width: 4, length: 2 }))).toBe(8);
  });
});
