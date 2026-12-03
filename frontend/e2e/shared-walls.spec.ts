import { test, expect } from "./fixtures";
const backend = process.env.E2E_API_URL ?? "http://127.0.0.1:8080";

test("a shared wall charges one body and assigns each finish to its room", async ({ page, request, project }) => {
  async function post(path: string, data: unknown) {
    const response = await request.post(`${backend}/api/v1${path}`, { data });
    expect(response.ok(), await response.text()).toBeTruthy(); return response.json();
  }
  const rooms = [];
  for (const [name, x] of [["A", 0], ["B", 4]] as const) rooms.push(await post(`/projects/${project.id}/rooms`, {
    name, shapeType: "RECTANGLE", width: 4, length: 5, height: 2, positionX: x, positionY: 0,
  }));
  const [a, b] = rooms;
  const source = await post(`/rooms/${a.id}/walls`, { name: "Medianero", sideNumber: 2, offset: 0, length: 5,
    height: 2, thickness: .15, structuralRole: "UNDETERMINED", openings: [] });
  for (const [component, rate] of [["BODY", 10], ["FACE_A", 2], ["FACE_B", 3]] as const) {
    const element = source.components.find((c: { wallComponent: string }) => c.wallComponent === component);
    await post(`/construction-elements/${element.id}/materials/${project.materialId}`, { requiredQuantity: 1, performancePerM2: rate, wastePercentage: 0 });
  }
  await page.goto(`/floor-plan/${project.id}`);
  await page.locator('[data-testid="active-room"][aria-label="A"]').click();
  const panel = page.getByRole("region", { name: "Muros físicos del espacio" });
  await panel.getByRole("button", { name: "Compartir Medianero" }).click();
  await panel.getByLabel("Habitación destino").selectOption(String(b.id));
  await panel.getByRole("button", { name: "Confirmar vinculación" }).click();
  await expect(panel.getByRole("note")).toContainText(`Muro compartido único #${source.wall.id}`);
  await expect(panel.getByRole("button", { name: "Eliminar Medianero" })).toBeDisabled();
  await page.locator('[data-testid="active-room"][aria-label="B"]').click();
  await expect(panel.getByRole("heading", { name: "Muros físicos: B" })).toBeVisible();
  await expect(panel.getByRole("note")).toContainText("Cuerpo común completo en A");
  await expect(panel.getByRole("button", { name: "Desvincular Medianero" })).toHaveCount(0);
  await panel.getByRole("link", { name: /Abrir cotización/ }).click();
  await page.getByRole("button", { name: "Guardar y recalcular" }).click();
  await expect(page.getByRole("heading", { name: /\/ A · Materiales \$1,200.00/ })).toBeVisible();
  await expect(page.getByRole("heading", { name: /\/ B · Materiales \$300.00/ })).toBeVisible();
  await expect(page.locator("dl").getByText("$1,500.00")).toHaveCount(3);
  const quote = await (await request.get(`${backend}/api/v1/projects/${project.id}/quotation`)).json();
  expect(quote.rooms.reduce((sum: number, r: { materialCost: number }) => sum + r.materialCost, 0)).toBe(1500);
});
