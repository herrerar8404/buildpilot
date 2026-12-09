import { authFetch } from "../../services/sessionService";
import { api, API_BASE } from "../../services/estimationService";
export function catalogApi<T>(path: string, token: string, method = "GET", body?: unknown): Promise<T> {
  return api<T>(`/normative${path}`, method, body, token ? { "X-Normative-Admin-Token": token } : undefined);
}
export async function downloadDocument(id: number, token: string) {
  const response = await authFetch(`${API_BASE}/api/v1/normative/documents/${id}/file`, {
    headers: token ? { "X-Normative-Admin-Token": token } : {},
  });
  if (!response.ok) {
    const payload = await response.json().catch(() => null);
    throw new Error(payload?.message ?? `No se pudo descargar el archivo (${response.status}).`);
  }
  const suffix = response.headers.get("Content-Type")?.includes("application/pdf") ? ".pdf" : ".txt";
  const url = URL.createObjectURL(await response.blob());
  const link = document.createElement("a"); link.href = url; link.download = `normativa-${id}${suffix}`; link.click();
  URL.revokeObjectURL(url);
}
