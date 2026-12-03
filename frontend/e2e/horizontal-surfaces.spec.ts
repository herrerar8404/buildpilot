import { readFile } from "node:fs/promises";
import { test, expect } from "./fixtures";
const backend = process.env.E2E_API_URL ?? "http://127.0.0.1:8080";
test("one interfloor body, separate room finishes and a shared stair opening reconcile through PDF", async ({ page, request, project }, testInfo) => {
  async function post(path: string, data: unknown) {
    const response = await request.post(`${backend}/api/v1${path}`, { data });expect(response.ok(), await response.text()).toBeTruthy();return response.json();
  }
  const upper = await post(`/projects/${project.id}/levels`, { name: "Alta", elevation: 3.2, height: 3 });
  const a = await post(`/projects/${project.id}/rooms`, { name: "Abajo", shapeType: "RECTANGLE", width: 4, length: 4, height: 3, positionX: 0, positionY: 0 });
  const b = await post(`/projects/${project.id}/rooms`, { name: "Arriba B", levelId: upper.id, shapeType: "RECTANGLE", width: 2, length: 4, height: 3, positionX: 0, positionY: 0 });
  const c = await post(`/projects/${project.id}/rooms`, { name: "Arriba C", levelId: upper.id, shapeType: "RECTANGLE", width: 2, length: 4, height: 3, positionX: 2, positionY: 0 });
  await page.goto(`/floor-plan/${project.id}`);
  await page.getByTestId("active-room").click();
  const panel = page.getByRole("region", { name: "Pisos, cubiertas y entrepisos", exact: true });
  await panel.getByRole("button", { name: "Agregar superficie física" }).click();
  await panel.getByLabel("Nombre de superficie").fill("Entrepiso E2E");
  await panel.getByLabel("Tipo de superficie").selectOption("INTERFLOOR");
  await panel.getByLabel("Cota superior de superficie (m)").fill("3.2");
  await panel.getByLabel("Espesor de superficie (m)").fill("0.2");
  await panel.getByLabel("Cara relación 1").selectOption("BOTTOM");
  for (const [index, roomId] of [[2, b.id], [3, c.id]]) {
    await panel.getByRole("button", { name: "Añadir relación con habitación" }).click();
    await panel.getByLabel(`Habitación relación ${index}`).selectOption(String(roomId));
  }
  await panel.getByRole("button", { name: "Añadir hueco", exact: true }).click();
  await panel.getByLabel("X hueco 1 (m)", { exact: true }).fill("1");
  await panel.getByLabel("Y hueco 1 (m)", { exact: true }).fill("1");
  await panel.getByLabel("Ancho hueco 1 (m)").fill("2");
  await panel.getByLabel("Largo hueco 1 (m)").fill("1");
  await panel.getByRole("button", { name: "Guardar superficie y relaciones" }).click();
  const surface = panel.getByRole("region", { name: "Superficie Entrepiso E2E", exact: true });
  await expect(surface.getByText(/Cuerpo común en Abajo · área neta 14.0000/)).toBeVisible();
  await expect(page.getByTestId("horizontal-surface-outline")).toHaveCount(1);
  await expect(page.getByTestId("surface-hole-outline")).toHaveCount(1);
  const savedResponse = await request.get(`${backend}/api/v1/projects/${project.id}/surfaces`);expect(savedResponse.ok()).toBeTruthy();
  const saved = (await savedResponse.json())[0];
  for (const [roomId, component, rate, expected] of [[a.id, "BODY", "10", "1400.00"], [a.id, "BOTTOM", "2", "280.00"], [b.id, "TOP", "3", "210.00"], [c.id, "TOP", "4", "280.00"]] as const) {
    const element = saved.components.find((e: { roomId: number; surfaceComponent: string }) => e.roomId === roomId && e.surfaceComponent === component);
    const group = surface.getByRole("group", { name: `Materiales ${component} de ${element.roomName} #${element.id}`, exact: true });
    await group.getByRole("combobox", { name: "Material", exact: true }).selectOption(String(project.materialId));
    await group.getByLabel("Consumo por m²").fill(rate);
    await group.getByRole("button", { name: "Agregar material" }).click();
    await expect(group.getByText(`Costo de superficie: $${expected}`, { exact: true })).toBeVisible();
  }
  await page.goto(`/quotations?projectId=${project.id}`);
  await page.getByRole("button", { name: "Guardar y recalcular" }).click();
  await expect(page.locator("dl").getByText("$2,170.00", { exact: true })).toHaveCount(3);
  await expect(page.getByRole("heading", { name: /\/ Abajo · Materiales \$1,680.00/ })).toBeVisible();
  await expect(page.getByRole("heading", { name: /\/ Arriba B · Materiales \$210.00/ })).toBeVisible();
  const downloadPromise = page.waitForEvent("download");await page.getByRole("button", { name: "Descargar PDF actualizado" }).click();
  const download = await downloadPromise;const path = testInfo.outputPath("interfloor.pdf");await download.saveAs(path);expect((await readFile(path)).subarray(0, 4).toString()).toBe("%PDF");
  await page.goto(`/floor-plan/${project.id}`);
  await page.getByRole("combobox", { name: "Planta activa", exact: true }).selectOption(String(upper.id));
  await expect(page.getByTestId("active-room")).toHaveCount(2);await expect(page.getByTestId("horizontal-surface-outline")).toHaveCount(1);
  page.once("dialog", dialog => dialog.accept());await panel.getByRole("button", { name: "Desvincular Abajo BOTTOM" }).click();
  await expect(surface.getByText(/Cuerpo común en Arriba B · área neta 14.0000/)).toBeVisible();
  const quote = await (await request.get(`${backend}/api/v1/projects/${project.id}/quotation`)).json();expect(quote.materialCost).toBe(1890);
  const remaining = (await (await request.get(`${backend}/api/v1/projects/${project.id}/surfaces`)).json())[0];
  expect(remaining.id).toBe(saved.id);expect(remaining.holes[0].id).toBe(saved.holes[0].id);
});
