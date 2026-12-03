import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { PhysicalWallsPanel } from "./PhysicalWallsPanel";
import { api } from "../services/estimationService";
import type { FloorPlanRoom, PhysicalWallGeometry } from "../types/floorPlan";

vi.mock("../services/estimationService", () => ({ api: vi.fn() }));
const mockedApi = vi.mocked(api);
const room: FloorPlanRoom = { id: 1, name: "A", levelId: 1, levelName: "Baja", geometryMode: "PHYSICAL_WALLS", walls: [],
  roomType: "OTHER", shapeType: "RECTANGLE", wallCount: 1, openings: [], height: 2, width: 4, length: 5, positionX: 0, positionY: 0 };
const wall: PhysicalWallGeometry = { id: 7, name: "Medianero", sideNumber: 2, offset: 0, length: 5, height: 2, thickness: .15,
  structuralRole: "UNDETERMINED", openings: [], ownerRoomId: 1, ownerRoomName: "A", sharedRoomId: null, sharedRoomName: null };
const options = [room, { ...room, id: 2, name: "B", positionX: 4 }, { ...room, id: 3, levelId: 2, name: "Arriba" }, { ...room, id: 4, geometryMode: "LEGACY", name: "Legado" }];
let current = wall;
let failure = false;
beforeEach(() => {
  current = { ...wall }; failure = false;
  mockedApi.mockImplementation(async (path, method, body) => {
    if (path === "/projects/9/rooms") return options;
    if (method === "POST") {
      if (failure) throw new Error("Las aberturas no coinciden");
      expect(body).toEqual({ targetRoomId: 2, from: 1, length: 3, targetSideNumber: 4, targetOffset: 1 });
      current = { ...wall, offset: 1, length: 3, sharedRoomId: 2, sharedRoomName: "B" };
      return {};
    }
    if (path.endsWith("/walls")) return [{ wall: current, netArea: 10, geometricVolume: 1.5, components: [] }];
    return [];
  });
});
function mount(selected = room) {
  const changed = vi.fn().mockResolvedValue(undefined);
  render(<MemoryRouter future={{ v7_startTransition: true, v7_relativeSplatPath: true }}><PhysicalWallsPanel room={selected} projectId={9} onChanged={changed} /></MemoryRouter>);
  return changed;
}
async function configure() {
  const user = userEvent.setup();
  await user.click(await screen.findByRole("button", { name: "Compartir Medianero" }));
  expect(screen.queryByRole("option", { name: "Arriba" })).not.toBeInTheDocument();
  expect(screen.queryByRole("option", { name: "Legado" })).not.toBeInTheDocument();
  await user.selectOptions(screen.getByLabelText("Habitación destino"), "2");
  await user.clear(screen.getByLabelText("Inicio dentro del muro origen (m)"));
  await user.type(screen.getByLabelText("Inicio dentro del muro origen (m)"), "1");
  await user.clear(screen.getByLabelText("Longitud compartida (m)"));
  await user.type(screen.getByLabelText("Longitud compartida (m)"), "3");
  await user.clear(screen.getByLabelText("Desplazamiento en lado destino (m)"));
  await user.type(screen.getByLabelText("Desplazamiento en lado destino (m)"), "1");
  await user.click(screen.getByRole("button", { name: "Confirmar vinculación" }));
}
describe("shared-wall controls", () => {
  it("submits an explicit partial link and displays ownership after refresh", async () => {
    const changed = mount(); await configure();
    expect(await screen.findByRole("note")).toHaveTextContent("Muro compartido único #7");
    await waitFor(() => expect(changed).toHaveBeenCalledOnce());
    expect(screen.getByRole("button", { name: "Eliminar Medianero" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Desvincular Medianero" })).toBeEnabled();
  });
  it("preserves the form and current wall when reconciliation is required", async () => {
    failure = true; const changed = mount(); await configure();
    expect(await screen.findByRole("alert")).toHaveTextContent("Las aberturas no coinciden");
    expect(screen.getByLabelText("Longitud compartida (m)")).toHaveValue(3);
    expect(changed).not.toHaveBeenCalled(); expect(screen.queryByRole("note")).not.toBeInTheDocument();
  });
  it("keeps the destination side valid when a triangular room replaces a rectangle", async () => {
    const original = mockedApi.getMockImplementation()!;
    mockedApi.mockImplementation(async (path, method, body) => {
      if (path === "/projects/9/rooms") return [room, { ...room, id: 2, name: "Triángulo", shapeType: "IRREGULAR", sides: [1, 2, 3].map(number => ({ number, x1: 0, y1: 0, x2: 1, y2: 1, length: 1, interiorSign: 1 })) }];
      if (method === "POST") return {};
      return original(path, method, body);
    });
    const user = userEvent.setup(); mount();
    await user.click(await screen.findByRole("button", { name: "Compartir Medianero" }));
    await user.selectOptions(screen.getByLabelText("Habitación destino"), "2");
    expect(screen.getByLabelText("Lado en destino")).toHaveValue("1");
    expect(screen.queryByRole("option", { name: "Lado 4" })).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Confirmar vinculación" }));
    await waitFor(() => expect(mockedApi).toHaveBeenCalledWith("/rooms/1/walls/7/sharing", "POST", expect.objectContaining({ targetSideNumber: 1 })));
  });
  it("hides ownership actions from the opposite room", async () => {
    current = { ...wall, sharedRoomId: 2, sharedRoomName: "B" }; mount({ ...room, id: 2, name: "B" });
    expect(await screen.findByRole("note")).toHaveTextContent("Cuerpo común completo en A");
    expect(screen.queryByRole("button", { name: "Desvincular Medianero" })).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Eliminar Medianero" })).toBeDisabled();
  });
});
