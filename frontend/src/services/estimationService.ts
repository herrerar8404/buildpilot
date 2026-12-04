export const API_BASE = import.meta.env.VITE_API_BASE_URL ?? "";

export async function api<T>(
  path: string,
  method = "GET",
  body?: unknown,
  extraHeaders?: Record<string, string>,
): Promise<T> {
  const response = await fetch(`${API_BASE}/api/v1${path}`, {
    method,
    headers: { "Content-Type": "application/json", ...extraHeaders },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  if (!response.ok) {
    const payload = await response.json().catch(() => null);
    throw new Error(
      payload?.fieldErrors?.join("; ") ||
        payload?.message ||
        `Error ${response.status}`,
    );
  }
  return response.status === 204
    ? (undefined as T)
    : (response.json() as Promise<T>);
}

export interface Element {
  horizontalSurfaceId?: number | null; surfaceAttachmentId?: number | null; surfaceComponent?: "BODY" | "TOP" | "BOTTOM" | null;
  roomId?: number; roomName?: string;
  physicalWallId?: number | null;
  wallComponent?: "BODY" | "FACE_A" | "FACE_B" | null;
  id: number;
  name: string;
  generationKey: string | null;
  calculatedArea: number;
  templateName: string | null;
}
export interface MaterialLine {
  id: number;
  materialName: string;
  materialUnitMeasure: string;
  materialUnitPrice: number;
  performancePerM2: number;
  requiredQuantity: number;
  wastePercentage: number;
  finalQuantity: number;
  calculatedCost: number;
}
export interface Template {
  id: number;
  name: string;
  active: boolean;
  unitType: string;
  templateMaterialsCount: number;
}
export interface Quotation {
  profitAmount: number;
  rooms: QuotationRoom[];
  id: number;
  projectName: string;
  materialCost: number;
  laborCost: number;
  indirectCost: number;
  profitMargin: number;
  subtotal: number;
  totalCost: number;
  notes: string | null;
}

export interface QuotationRoom {
  levelId: number;
  levelName: string;
  id: number;
  name: string;
  materialCost: number;
  elements: {
    id: number;
    name: string;
    elementType: string;
    quantity: number | null;
    unitMeasure: string | null;
    materialCost: number;
    materials: {
      id: number;
      materialId: number;
      name: string;
      unitMeasure: string;
      requiredQuantity: number;
      wastePercentage: number | null;
      finalQuantity: number;
      calculatedCost: number;
    }[];
  }[];
}
