export interface PlanPoint { x: number; y: number }
export function polygonBounds(points: PlanPoint[]) {
  const x = points.length ? Math.min(...points.map(p => p.x)) : 0;
  const y = points.length ? Math.min(...points.map(p => p.y)) : 0;
  return { x, y, width: points.length ? Math.max(...points.map(p => p.x)) - x : 0, length: points.length ? Math.max(...points.map(p => p.y)) - y : 0 };
}
export function polygonArea(points: PlanPoint[]) {
  return Math.abs(points.reduce((sum, p, i) => { const q = points[(i + 1) % points.length]; return sum + p.x * q.y - q.x * p.y; }, 0)) / 2;
}
export function invalidPolygon(points: PlanPoint[], local = false): boolean {
  if (points.length < 3 || points.length > 100 || points.some(p => !Number.isFinite(p.x) || !Number.isFinite(p.y) || p.x < 0 || p.y < 0)) return true;
  const bounds = polygonBounds(points);
  if ((local && (bounds.x !== 0 || bounds.y !== 0)) || polygonArea(points) <= 0) return true;
  if (new Set(points.map(p => `${p.x}:${p.y}`)).size !== points.length) return true;
  const cross = (a: PlanPoint, b: PlanPoint, c: PlanPoint) => (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x);
  const on = (a: PlanPoint, b: PlanPoint, p: PlanPoint) => Math.abs(cross(a, b, p)) < 1e-9 && p.x >= Math.min(a.x, b.x) && p.x <= Math.max(a.x, b.x) && p.y >= Math.min(a.y, b.y) && p.y <= Math.max(a.y, b.y);
  for (let i = 0; i < points.length; i++) for (let j = i + 1; j < points.length; j++) {
    if (j === i + 1 || (i === 0 && j === points.length - 1)) continue;
    const a = points[i], b = points[(i + 1) % points.length], c = points[j], d = points[(j + 1) % points.length];
    if ((cross(a, b, c) * cross(a, b, d) < 0 && cross(c, d, a) * cross(c, d, b) < 0) || on(a, b, c) || on(a, b, d) || on(c, d, a) || on(c, d, b)) return true;
  }
  return false;
}
export function rectanglePoints(b: { x: number; y: number; width: number; length: number }): PlanPoint[] {
  return [{ x: b.x, y: b.y }, { x: b.x + b.width, y: b.y }, { x: b.x + b.width, y: b.y + b.length }, { x: b.x, y: b.y + b.length }];
}
