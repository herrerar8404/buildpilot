import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { HorizontalSurfacesPanel } from "./HorizontalSurfacesPanel";
import { api } from "../services/estimationService";
import type { FloorPlanRoom, ProjectLevel } from "../types/floorPlan";
import type { HorizontalSurface } from "../types/horizontalSurface";
vi.mock("../services/estimationService", () => ({ api: vi.fn() }));
const mockedApi = vi.mocked(api);
const room: FloorPlanRoom = { id: 1, name: "Patio", levelId: 1, levelName: "Baja", geometryMode: "PHYSICAL_WALLS", walls: [], roomType: "PATIO", shapeType: "RECTANGLE", wallCount: 0, openings: [], height: 3, width: 4, length: 4, positionX: 0, positionY: 0 };
const level: ProjectLevel = { id: 1, projectId: 9, levelIndex: 0, name: "Baja", elevation: 0, height: null, referenceElevation: true, roomCount: 1 };
const surface: HorizontalSurface = { id: 5, name: "Piso", kind: "FLOOR", x: 0, y: 0, width: 4, length: 4, elevation: 0, thickness: .1, ownerRoomId: 1, ownerRoomName: "Patio", netArea: 16, geometricVolume: 1.6, holes: [], attachments: [{ id: 3, roomId: 1, roomName: "Patio", levelId: 1, face: "TOP", x: 0, y: 0, width: 4, length: 4, netArea: 16 }], components: [] };
beforeEach(() => { mockedApi.mockReset(); mockedApi.mockResolvedValue([]); });
function mount(surfaces: HorizontalSurface[] = [], levels = [level]) {
  const changed = vi.fn().mockResolvedValue(undefined);
  render(<HorizontalSurfacesPanel projectId={9} rooms={[room]} levels={levels} surfaces={surfaces} selectedRoom={room} onChanged={changed} />);
  return changed;
}
async function measuredFloor() {
  const user = userEvent.setup();
  await user.click(await screen.findByRole("button", { name: "Agregar superficie física" }));
  await user.type(screen.getByLabelText("Espesor de superficie (m)"), "0.1");
  return user;
}
describe("horizontal surface editor", () => {
  it("creates an explicit floor with one finish relation and no implicit roof", async () => {
    const changed = mount(); const user = await measuredFloor();
    await user.click(screen.getByRole("button", { name: "Guardar superficie y relaciones" }));
    await waitFor(() => expect(changed).toHaveBeenCalledOnce());
    expect(mockedApi).toHaveBeenCalledWith("/projects/9/surfaces", "POST", expect.objectContaining({
      kind: "FLOOR", elevation: 0, thickness: .1, holes: [], attachments: [expect.objectContaining({ roomId: 1, face: "TOP", width: 4, length: 4 })],
    }));
  });
  it("keeps invalid geometry and the server explanation visible for correction", async () => {
    mockedApi.mockImplementation(async (_path, method) => { if (method === "POST") throw new Error("La cota de la cara no coincide"); return []; });
    const changed = mount(); const user = await measuredFloor();
    await user.click(screen.getByRole("button", { name: "Guardar superficie y relaciones" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("La cota de la cara no coincide");
    expect(screen.getByLabelText("Espesor de superficie (m)")).toHaveValue(.1);expect(changed).not.toHaveBeenCalled();
  });
  it("requires confirmation before removing a relationship and its finish", async () => {
    const confirm = vi.spyOn(window, "confirm").mockReturnValue(false); mount([surface]);
    const user = userEvent.setup(); await user.click(screen.getByRole("button", { name: "Desvincular Patio TOP" }));
    expect(confirm).toHaveBeenCalledOnce();expect(mockedApi.mock.calls.some(call => call[1] === "DELETE")).toBe(false);
  });
  it("does not invent an unknown level elevation or a construction thickness", async () => {
    mount([], [{ ...level, elevation: null }]);const user = userEvent.setup();
    await user.click(await screen.findByRole("button", { name: "Agregar superficie física" }));
    expect(screen.getByLabelText("Cota superior de superficie (m)")).toHaveValue(null);
    expect(screen.getByLabelText("Espesor de superficie (m)")).toHaveValue(null);
    expect(screen.getByLabelText("Cota superior de superficie (m)")).toBeRequired();
  });
});
