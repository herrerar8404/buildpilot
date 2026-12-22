import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { api, type QuotationStructuralEstimate } from "../services/estimationService";
import { QuotationStructuralEstimatePanel } from "./QuotationStructuralEstimatePanel";

vi.mock("../services/estimationService", () => ({ api: vi.fn() }));
const estimate: QuotationStructuralEstimate["estimate"] = {
  id: 10, selectionId: 2, revisionNumber: 3,
  snapshot: {
    rule: "geometry-unit-rates-v1", notice: "Preliminar", subtotal: 1002,
    lines: [
      { label: "Ejes de columna", quantity: 2, unit: "eje", subtotal: null },
      { label: "Ejes de trabe", quantity: 8, unit: "m", subtotal: 1002 },
    ],
    beamAllocations: [
      { levelId: 1, roomId: 1, metres: 4, amount: 501, roomName: "Sala", levelName: "Baja" },
      { levelId: 2, roomId: 2, metres: 4, amount: 501, roomName: "Estudio", levelName: "Alta" },
    ],
  },
};

describe("conciliación de trabes", () => {
  beforeEach(() => vi.resetAllMocks());

  it("previsualiza y guarda una sola asignación sin cambiar el monto comercial", async () => {
    const onSaved = vi.fn();
    vi.mocked(api).mockResolvedValueOnce({ estimate, expectedEstimateId: null, basis: "basis", commercialTotal: 900 })
      .mockResolvedValueOnce({ totalCost: 900 });
    render(<MemoryRouter><QuotationStructuralEstimatePanel projectId={1} estimateId={10} value={null} editable blocked={false} onSaved={onSaved} /></MemoryRouter>);
    fireEvent.click(screen.getByRole("button", { name: /Revisar presupuesto/ }));
    const preview = await screen.findByRole("region", { name: "Vista previa de planeación" });
    expect(within(preview).getByText(/Total de planeación:/).textContent).toContain("1,902");
    fireEvent.click(screen.getByRole("checkbox", { name: /Sala · Baja/ }));
    expect(within(preview).getByText(/Total de planeación:/).textContent).toContain("1,401");
    expect(within(preview).getByText(/Cotización comercial:/).textContent).toContain("900");
    fireEvent.click(screen.getByRole("checkbox", { name: /Confirmo que revisé/ }));
    fireEvent.click(screen.getByRole("button", { name: "Vincular al total de planeación" }));
    await waitFor(() => expect(onSaved).toHaveBeenCalledWith({ totalCost: 900 }));
    expect(api).toHaveBeenLastCalledWith("/projects/1/quotation/structural-estimate", "PUT", expect.objectContaining({
      excludedLines: [], excludedBeamAllocations: [0], basis: "basis",
    }));
  });

  it("no ofrece cobertura parcial para estimaciones antiguas sin asignaciones con tarifa", async () => {
    vi.mocked(api).mockResolvedValueOnce({ estimate: { ...estimate, snapshot: { ...estimate.snapshot, beamAllocations: [] } },
      expectedEstimateId: null, basis: "basis", commercialTotal: 900 });
    render(<MemoryRouter><QuotationStructuralEstimatePanel projectId={1} estimateId={10} value={null} editable blocked={false} onSaved={vi.fn()} /></MemoryRouter>);
    fireEvent.click(screen.getByRole("button", { name: /Revisar presupuesto/ }));
    await screen.findByRole("checkbox", { name: /Ejes de trabe/ });
    expect(screen.queryByRole("checkbox", { name: /Sala · Baja/ })).toBeNull();
  });
});
