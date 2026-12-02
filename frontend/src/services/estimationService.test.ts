import { describe, expect, it, vi } from "vitest";
import { api } from "./estimationService";

describe("API error contract", () => {
  it("surfaces field validation instead of hiding it behind a generic failure", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(new Response(JSON.stringify({ fieldErrors: ["Espesor obligatorio", "Altura inválida"] }), { status: 400 })));
    await expect(api("/rooms/1/walls", "POST", {})).rejects.toThrow("Espesor obligatorio; Altura inválida");
  });
  it("handles non-JSON server failures", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(new Response("upstream error", { status: 502 })));
    await expect(api("/projects")).rejects.toThrow("Error 502");
  });
  it("accepts empty delete responses", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(new Response(null, { status: 204 })));
    await expect(api("/rooms/1", "DELETE")).resolves.toBeUndefined();
  });
});
