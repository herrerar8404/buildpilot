import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { describe, expect, it, vi } from "vitest";
import { QuotationsPage } from "./QuotationsPage";
import type { Quotation } from "../services/estimationService";

const quote: Quotation = { id: 2, projectName: "Casa", materialCost: 80, laborCost: 0,
  indirectCost: 0, profitMargin: 0, profitAmount: 0, subtotal: 80, totalCost: 80, notes: "", rooms: [] };
function mount() {
  render(<MemoryRouter initialEntries={["/quotations?projectId=1"]} future={{ v7_startTransition: true, v7_relativeSplatPath: true }}><QuotationsPage /></MemoryRouter>);
}
function respond(value: unknown, status = 200) { return new Response(JSON.stringify(value), { status }); }

describe("quotation document controls", () => {
  it("requires saving changed financial inputs before offering the PDF", async () => {
    const fetcher = vi.fn().mockResolvedValueOnce(respond({ id: 1 })).mockResolvedValueOnce(respond(quote))
      .mockResolvedValueOnce(respond({ ...quote, laborCost: 20, subtotal: 100, totalCost: 100 }));
    vi.stubGlobal("fetch", fetcher);
    const user = userEvent.setup();
    mount();
    expect(await screen.findByRole("button", { name: "Descargar PDF actualizado" })).toBeEnabled();
    await user.clear(screen.getByLabelText("Mano de obra", { exact: true }));
    await user.type(screen.getByLabelText("Mano de obra", { exact: true }), "20");
    expect(screen.queryByRole("button", { name: "Descargar PDF actualizado" })).not.toBeInTheDocument();
    expect(screen.getByRole("status")).toHaveTextContent("cambios sin guardar");
    await user.click(screen.getByRole("button", { name: "Guardar y recalcular" }));
    expect(await screen.findByRole("button", { name: "Descargar PDF actualizado" })).toBeEnabled();
    const [, options] = fetcher.mock.calls[2];
    expect(options.method).toBe("PUT");
    expect(JSON.parse(options.body).laborCost).toBe(20);
  });
  it("does not treat a nonexistent project as an empty quotation", async () => {
    const fetcher = vi.fn().mockResolvedValue(respond({ message: "Proyecto no encontrado" }, 404));
    vi.stubGlobal("fetch", fetcher);
    mount();
    expect(await screen.findByRole("alert")).toHaveTextContent("Proyecto no encontrado");
    expect(screen.queryByRole("button", { name: "Guardar y recalcular" })).not.toBeInTheDocument();
    expect(fetcher).toHaveBeenCalledTimes(1);
  });
  it("shows PDF download failures and permits retry", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValueOnce(respond({ id: 1 })).mockResolvedValueOnce(respond(quote))
      .mockResolvedValueOnce(new Response("Unavailable", { status: 503 })));
    const user = userEvent.setup();
    mount();
    await user.click(await screen.findByRole("button", { name: "Descargar PDF actualizado" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("No se pudo descargar el PDF");
    expect(screen.getByRole("button", { name: "Descargar PDF actualizado" })).toBeEnabled();
  });
});
