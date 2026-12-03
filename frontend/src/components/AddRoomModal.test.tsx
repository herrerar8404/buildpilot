import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { AddRoomModal } from "./AddRoomModal";

async function complete() {
  const user = userEvent.setup();
  await user.type(screen.getByLabelText("Nombre de habitación"), "  Terraza  ");
  await user.type(screen.getByLabelText("Altura (m), obligatoria"), "3");
  return user;
}

describe("new room form", () => {
  it("requires measured height and submits a physical space with zero walls", async () => {
    const submit = vi.fn().mockResolvedValue(undefined), close = vi.fn();
    render(<AddRoomModal open onClose={close} onSubmit={submit} />);
    expect(screen.getByLabelText("Altura (m), obligatoria")).toBeRequired();
    expect(screen.queryByLabelText("Número de paredes")).not.toBeInTheDocument();
    expect(screen.getByLabelText("Forma arquitectónica").querySelectorAll("option")).toHaveLength(2);
    const user = await complete();
    await user.click(screen.getByRole("button", { name: "Crear habitación" }));
    await waitFor(() => expect(close).toHaveBeenCalledOnce());
    expect(submit).toHaveBeenCalledWith(expect.objectContaining({
      name: "Terraza", height: 3, geometryMode: "PHYSICAL_WALLS", wallCount: 0,
    }));
  });
  it("shows a rejected save, preserves input and permits retry", async () => {
    const submit = vi.fn().mockRejectedValueOnce(new Error("El tramo no cabe")).mockResolvedValueOnce(undefined);
    const close = vi.fn();
    render(<AddRoomModal open onClose={close} onSubmit={submit} />);
    const user = await complete();
    await user.click(screen.getByRole("button", { name: "Crear habitación" }));
    expect(await screen.findByText("El tramo no cabe")).toBeInTheDocument();
    expect(close).not.toHaveBeenCalled();
    expect(screen.getByLabelText("Nombre de habitación")).toHaveValue("  Terraza  ");
    await user.click(screen.getByRole("button", { name: "Crear habitación" }));
    await waitFor(() => expect(close).toHaveBeenCalledOnce());
    expect(submit).toHaveBeenCalledTimes(2);
  });
});
