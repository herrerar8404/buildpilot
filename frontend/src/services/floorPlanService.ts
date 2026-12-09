import { authFetch } from "./sessionService";
import type { ApiErrorResponse, FloorPlanResponse, PlanValidation, RoomUpsertRequest } from "../types/floorPlan";

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL ?? "";

export class FloorPlanRequestError extends Error {
  constructor(message: string, readonly validation?: PlanValidation) { super(message); }
}

async function parseError(response: Response): Promise<FloorPlanRequestError> {
  let errorMessage = `Request failed with status ${response.status}`;

  let validation: PlanValidation | undefined;
  try {
    const errorPayload = (await response.json()) as ApiErrorResponse & { validation?: PlanValidation };
    validation = errorPayload.validation;
    if (errorPayload.message) {
      errorMessage = errorPayload.message;
    }
  } catch {
    // Keep default message when backend does not return JSON.
  }

  return new FloorPlanRequestError(errorMessage, validation);
}

async function requestJson<T>(input: RequestInfo | URL, init?: RequestInit): Promise<T> {
  const response = await authFetch(input, init);

  if (!response.ok) {
    throw await parseError(response);
  }

  return (await response.json()) as T;
}

export async function getFloorPlan(projectId: number): Promise<FloorPlanResponse> {
  return requestJson<FloorPlanResponse>(`${API_BASE_URL}/api/v1/projects/${projectId}/floor-plan`, {
    method: "GET",
    headers: {
      Accept: "application/json"
    }
  });
}

export async function createRoom(projectId: number, payload: RoomUpsertRequest): Promise<void> {
  await requestJson(`${API_BASE_URL}/api/v1/projects/${projectId}/rooms`, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      Accept: "application/json"
    },
    body: JSON.stringify(payload)
  });
}

export async function updateRoom(roomId: number, payload: RoomUpsertRequest): Promise<void> {
  await requestJson(`${API_BASE_URL}/api/v1/rooms/${roomId}`, {
    method: "PUT",
    headers: {
      "Content-Type": "application/json",
      Accept: "application/json"
    },
    body: JSON.stringify(payload)
  });
}

export async function deleteRoom(roomId: number): Promise<void> {
  const response = await authFetch(`${API_BASE_URL}/api/v1/rooms/${roomId}`, {
    method: "DELETE"
  });

  if (!response.ok) {
    throw await parseError(response);
  }
}
