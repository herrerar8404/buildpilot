import { useState } from "react";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it } from "vitest";
import { ContourEditor } from "./ContourEditor";
function Editor() {
  const [points, setPoints] = useState([{ x: 0, y: 0 }, { x: 4, y: 0 }, { x: 0, y: 3 }]);
  return <ContourEditor label="de prueba" local points={points} onChange={setPoints} />;
}
describe("numeric contour editor", () => {
  it("updates the preview and measured area when a vertex changes", async () => {
    const user = userEvent.setup(); render(<Editor />);
    expect(screen.getByText("Área de vista previa: 6.0000 m².")).toBeVisible();
    const y = screen.getByLabelText("Y vértice 3 de prueba");
    await user.clear(y); await user.type(y, "4");
    expect(screen.getByText("Área de vista previa: 8.0000 m².")).toBeVisible();
    expect(screen.getByRole("img").querySelector("polygon")).toHaveAttribute("points", "0,0 4,0 0,4");
  });
  it("shows invalid capture while adding or removing vertices without saving", async () => {
    const user = userEvent.setup(); render(<Editor />);
    await user.click(screen.getByRole("button", { name: "Añadir vértice de prueba" }));
    expect(screen.getByRole("status")).toHaveTextContent("Revisa el contorno");
    await user.click(screen.getByRole("button", { name: "Quitar vértice 4 de prueba" }));
    expect(screen.queryByRole("status")).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Quitar vértice 3 de prueba" }));
    expect(screen.getByRole("status")).toHaveTextContent("mínimo 3 vértices");
  });
});
