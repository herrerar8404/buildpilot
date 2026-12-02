import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { SurfaceMaterials } from "./SurfaceMaterials";
import { api, type Element } from "../services/estimationService";
import type { Material } from "../types/material";

vi.mock("../services/estimationService", () => ({ api: vi.fn() }));
const mockedApi = vi.mocked(api);
const element: Element = { id: 8, name: "Muro — cara A", calculatedArea: 16, generationKey: null, templateName: null };
const materials: Material[] = [
  { id: 9, name: "Pintura", materialType: "PAINT", unitMeasure: "LITER", unitPrice: 10, isActive: true, description: null, createdAt: "", updatedAt: "" },
  { id: 10, name: "Inactivo", materialType: "OTHER", unitMeasure: "UNIT", unitPrice: 1, isActive: false, description: null, createdAt: "", updatedAt: "" },
];

describe("face material assignment", () => {
  it("submits consumption and waste for this face and displays persisted cost", async () => {
    mockedApi.mockResolvedValueOnce([]).mockResolvedValueOnce({}).mockResolvedValueOnce([{
      id: 11, materialName: "Pintura", materialUnitMeasure: "LITER", materialUnitPrice: 10,
      performancePerM2: 0.5, requiredQuantity: 8, wastePercentage: 5, finalQuantity: 8.4, calculatedCost: 84,
    }]);
    const user = userEvent.setup();
    render(<SurfaceMaterials element={element} materials={materials} templates={[]} />);
    await waitFor(() => expect(mockedApi).toHaveBeenCalledWith("/construction-elements/8/materials"));
    expect(screen.queryByRole("option", { name: /Inactivo/ })).not.toBeInTheDocument();
    await user.selectOptions(screen.getByLabelText("Material", { exact: true }), "9");
    await user.type(screen.getByLabelText("Consumo por m²"), "0.5");
    await user.clear(screen.getByLabelText("Merma %"));
    await user.type(screen.getByLabelText("Merma %"), "5");
    await user.click(screen.getByRole("button", { name: "Agregar material" }));
    await waitFor(() => expect(mockedApi).toHaveBeenCalledWith("/construction-elements/8/materials/9", "POST", {
      performancePerM2: 0.5, requiredQuantity: 8, wastePercentage: 5,
    }));
    expect(await screen.findByText("Costo de superficie: $84.00")).toBeInTheDocument();
  });
  it("keeps the server conflict visible without inventing a successful assignment", async () => {
    mockedApi.mockResolvedValueOnce([]).mockRejectedValueOnce(new Error("Material ya asignado"));
    const user = userEvent.setup();
    render(<SurfaceMaterials element={element} materials={materials} templates={[]} />);
    await user.selectOptions(screen.getByLabelText("Material", { exact: true }), "9");
    await user.type(screen.getByLabelText("Consumo por m²"), "1");
    await user.click(screen.getByRole("button", { name: "Agregar material" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("Material ya asignado");
    expect(screen.queryByRole("button", { name: "Quitar Pintura" })).not.toBeInTheDocument();
  });
});
