import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { PlanValidationPanel } from "./PlanValidationPanel";
import { api } from "../services/estimationService";
import { rectanglePoints } from "../utils/polygon";
import type { PlanValidation } from "../types/floorPlan";
vi.mock("../services/estimationService", () => ({ api: vi.fn() }));
const mockedApi = vi.mocked(api);
const valid: PlanValidation = { status: "VALID", units: "m", distanceTolerance: .0001, checkedAt: "2026-12-03T16:00:00Z", issues: [] };
function mount(report = valid, boundary = rectanglePoints({ x: 0, y: 0, width: 4, length: 4 })) {
  const changed = vi.fn().mockResolvedValue(undefined), selected = vi.fn();
  render(<PlanValidationPanel projectId={9} report={report} boundary={boundary} landWidth={20} landLength={20} rooms={[]} disabled={false} onChanged={changed} onSelectRoom={selected} />);
  return { changed, selected };
}
beforeEach(() => { mockedApi.mockReset(); });
describe("plan geometry diagnostics", () => {
  it("separates warnings from errors and states the limits of geometric validation", () => {
    mount({ ...valid, issues: [{ code: "DISCONNECTED_SPACES", severity: "WARNING", message: "Anexo separado", levelId: 1, roomIds: [2], wallIds: [], surfaceIds: [] }] });
    expect(screen.getByRole("status")).toHaveTextContent("Sin errores geométricos");
    expect(screen.getByRole("heading", { name: "Advertencias (1)" })).toBeVisible();
    expect(screen.getByText(/no certifica capacidad estructural/)).toBeVisible();
  });
  it("identifies affected rooms for review instead of repairing them", async () => {
    const user = userEvent.setup(); const { selected } = mount({ ...valid, status: "INVALID", issues: [{ code: "ROOM_OVERLAP", severity: "ERROR", message: "A y B se solapan", levelId: 1, roomIds: [2, 3], wallIds: [], surfaceIds: [] }] });
    await user.click(screen.getByRole("button", { name: "Revisar espacio #3" }));
    expect(selected).toHaveBeenCalledWith(3); expect(mockedApi).not.toHaveBeenCalled();
  });
  it("refreshes the server report and keeps missing data visibly pending", async () => {
    const user = userEvent.setup(); mount();
    mockedApi.mockResolvedValue({ ...valid, status: "INCOMPLETE", issues: [{ code: "LAND_UNKNOWN", severity: "PENDING", message: "Completa el terreno", levelId: null, roomIds: [], wallIds: [], surfaceIds: [] }] });
    await user.click(screen.getByRole("button", { name: "Validar geometría guardada" }));
    expect(await screen.findByText("Completa el terreno")).toBeVisible();
    expect(screen.getByRole("status")).toHaveTextContent("Comprobación incompleta");
    expect(mockedApi).toHaveBeenCalledWith("/projects/9/floor-plan/validation");
  });
  it("only applies the explicit measured boundary on save", async () => {
    const user = userEvent.setup(); const { changed } = mount(valid, []);
    await user.click(screen.getByRole("button", { name: "Editar límite edificable" }));
    expect(mockedApi).not.toHaveBeenCalled();
    expect(screen.getByLabelText("X vértice 2 del límite edificable")).toHaveValue(20);
    mockedApi.mockResolvedValue(valid);
    await user.click(screen.getByRole("button", { name: "Guardar límite edificable" }));
    await waitFor(() => expect(changed).toHaveBeenCalledOnce());
    expect(mockedApi).toHaveBeenCalledWith("/projects/9/floor-plan/buildable-boundary", "PUT", { contour: rectanglePoints({ x: 0, y: 0, width: 20, length: 20 }) });
  });
  it("preserves the draft and explains a rejected boundary without refreshing saved data", async () => {
    const user = userEvent.setup(); const { changed } = mount();
    await user.click(screen.getByRole("button", { name: "Editar límite edificable" }));
    const x = screen.getByLabelText("X vértice 1 del límite edificable"); await user.clear(x); await user.type(x, "1");
    mockedApi.mockRejectedValue(new Error("Espacio A excede el límite edificable"));
    await user.click(screen.getByRole("button", { name: "Guardar límite edificable" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("Espacio A excede");
    expect(x).toHaveValue(1); expect(changed).not.toHaveBeenCalled();
  });
  it("rejects a degenerate boundary before sending it and preserves the prior report on read failure", async () => {
    const user = userEvent.setup(); mount();
    await user.click(screen.getByRole("button", { name: "Editar límite edificable" }));
    await user.click(screen.getByRole("button", { name: "Quitar vértice 4 del límite edificable" }));
    await user.click(screen.getByRole("button", { name: "Quitar vértice 3 del límite edificable" }));
    await user.click(screen.getByRole("button", { name: "Guardar límite edificable" }));
    expect(screen.getByRole("alert")).toHaveTextContent("Revisa los vértices"); expect(mockedApi).not.toHaveBeenCalled();
    mockedApi.mockRejectedValue(new Error("No disponible"));
    await user.click(screen.getByRole("button", { name: "Validar geometría guardada" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("No disponible");
    expect(screen.getAllByRole("status")[0]).toHaveTextContent("Sin errores geométricos");
  });
});
