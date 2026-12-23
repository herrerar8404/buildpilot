import { render, screen } from "@testing-library/react";
import { describe, it, expect } from "vitest";
import type { QuotationStructuralEstimate } from "../services/estimationService";
import { ArchivedStructuralScope } from "./QuotationHistoryPanel";

const archived: QuotationStructuralEstimate = {
  status: "INCLUDED", planningTotal: 1401, excludedLines: [], excludedBeamAllocations: [0],
  estimate: { id: 10, selectionId: 2, revisionNumber: 3, snapshot: {
    rule: "geometry-unit-rates-v1", notice: "Preliminar", subtotal: 1002,
    lines: [
      { label: "Ejes de columna", quantity: 2, unit: "eje", subtotal: null },
      { label: "Ejes de trabe", quantity: 8, unit: "m", subtotal: 1002 }
    ],
    beamAllocations: [
      { levelId: 1, roomId: 3, metres: 4, amount: 501, roomName: "Sala", levelName: "Baja" },
      { levelId: 2, roomId: 4, metres: 4, amount: 501, roomName: "Estudio", levelName: "Alta" }
    ],
  }},
};
describe("alcance estructural archivado", () => {
  it("muestra las asignaciones congeladas y cuáles ya estaban contempladas", () => {
    render(<ArchivedStructuralScope value={archived} />);
    expect(screen.getByText(/Total de planeación guardado: 1401.00 MXN/)).toBeTruthy();
    expect(screen.getByText(/Sala · Baja · 501.00 MXN · Ya contemplada/)).toBeTruthy();
    expect(screen.getByText(/Estudio · Alta · 501.00 MXN · Adicional de planeación/)).toBeTruthy();
  });
  it("conserva el alcance de partidas antiguas sin inventar asignaciones", () => {
    const legacy = { ...archived, excludedLines:[1], excludedBeamAllocations:undefined,
      estimate:{ ...archived.estimate,snapshot:{...archived.estimate.snapshot,beamAllocations:undefined} } };
    render(<ArchivedStructuralScope value={legacy} />);
    expect(screen.getByText(/Ejes de trabe · 1002.00 MXN · Ya contemplada/)).toBeTruthy();
    expect(screen.queryByText(/Sala · Baja/)).toBeNull();
  });
});
