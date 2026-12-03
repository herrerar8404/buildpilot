import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { ProjectFormModal } from "./ProjectFormModal";
async function fields() {
  const user = userEvent.setup();
  await user.type(screen.getByLabelText("Nombre del proyecto"), "Casa");
  await user.type(screen.getByLabelText("Cliente"), "Ricardo");
  return user;
}
describe("project land dimensions", () => {
  it("keeps unknown land dimensions null when creating a project", async () => {
    const submit = vi.fn().mockResolvedValue(undefined), close = vi.fn();
    render(<ProjectFormModal open mode="create" onClose={close} onSubmit={submit} />);
    const user = await fields(); await user.click(screen.getByRole("button", { name: "Crear proyecto" }));
    await waitFor(() => expect(close).toHaveBeenCalledOnce());
    expect(submit).toHaveBeenCalledWith(expect.objectContaining({ landWidth: null, landLength: null }));
  });
  it("distinguishes an invalid zero dimension from an unknown empty field", async () => {
    const submit = vi.fn(); render(<ProjectFormModal open mode="create" onClose={vi.fn()} onSubmit={submit} />);
    const user = await fields(); const width = screen.getByLabelText("Ancho del terreno (m)");
    await user.type(width, "0"); await user.click(screen.getByRole("button", { name: "Crear proyecto" }));
    expect(width).toBeInvalid(); expect(submit).not.toHaveBeenCalled();
  });
  it("retains entered dimensions when the API rejects a land boundary conflict", async () => {
    const submit = vi.fn().mockRejectedValue(new Error("Espacio A excede el terreno definido")), close = vi.fn();
    render(<ProjectFormModal open mode="edit" initialProject={{ id: 1, projectName: "Casa", clientName: "Ricardo", landWidth: 20, landLength: 20,
      constructionType: null, address: null, description: null, creationDate: "2026-12-03", status: "PENDING", roomCount: 1 }} onClose={close} onSubmit={submit} />);
    const user = userEvent.setup(); const width = screen.getByLabelText("Ancho del terreno (m)");
    await user.clear(width); await user.type(width, "19");
    await user.click(screen.getByRole("button", { name: "Guardar cambios" }));
    expect(await screen.findByText("Espacio A excede el terreno definido")).toBeVisible();
    expect(screen.getByLabelText("Ancho del terreno (m)")).toHaveValue(19); expect(close).not.toHaveBeenCalled();
  });
});
