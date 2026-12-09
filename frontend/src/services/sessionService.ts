const base = import.meta.env.VITE_API_BASE_URL ?? "";

export type Session = { enabled: boolean; username: string | null; owner: boolean; csrf: string | null };
export type ProjectRole = "OWNER" | "EDITOR" | "CONSULTA";
let current: Session | undefined;

export async function loadSession(): Promise<Session> {
  const response = await fetch(`${base}/api/v1/session`);
  if (!response.ok) throw new Error("No se pudo consultar la sesión.");
  current = await response.json() as Session;
  return current;
}

export async function authFetch(input: RequestInfo | URL, options?: RequestInit): Promise<Response> {
  const method = options?.method?.toUpperCase() ?? "GET";
  const headers = current?.csrf && method !== "GET" && method !== "HEAD" ? new Headers(options?.headers) : null;
  if (headers && current?.csrf) headers.set("X-CSRF-TOKEN", current.csrf);
  const response = await fetch(input, headers ? { ...options, headers } : options);
  if (response.status === 401 && current?.username) window.dispatchEvent(new Event("buildpilot-session-expired"));
  return response;
}

export async function sessionAction(path: string, method: "POST" | "PUT", body?: unknown) {
  const response = await authFetch(`${base}/api/v1/session/${path}`, {
    method, headers: { "Content-Type": "application/json" },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  if (!response.ok) {
    const error = await response.json().catch(() => null);
    throw new Error(error?.message ?? "No se pudo completar la operación de cuenta.");
  }
  return loadSession();
}
