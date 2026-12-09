import { readFile } from "node:fs/promises";
import { test, expect } from "./fixtures";
import type { Quotation } from "../src/services/estimationService";

const backend = process.env.E2E_API_URL ?? "http://127.0.0.1:8080";
test("wall-only scope moves from preliminary to complete without charging an excluded finish", async ({ page, request, project }, testInfo) => {
  const api = `${backend}/api/v1`;
  const post = async (path: string, data: unknown) => {
    const r = await request.post(api + path, { data });
    expect(r.ok(), await r.text()).toBeTruthy();
    return r.json();
  };
  const room = await post(`/projects/${project.id}/rooms`, {
    name: "Sala", width: 4, length: 5, height: 3, positionX: 0, positionY: 0,
  });
  const walls = `/rooms/${room.id}/walls`;
  const wallData = { name: "Muro Norte", sideNumber: 1, offset: 0, length: 4, height: 3, thickness: .15, structuralRole: "UNDETERMINED", openings: [] };
  const created = await post(walls, wallData);
  const [body, ...finishes] = [...created.components].sort((a, b) =>
    Number(b.wallComponent === "BODY") - Number(a.wallComponent === "BODY"));
  expect(body.wallComponent).toBe("BODY");
  const assign = (element: number) => post(`/construction-elements/${element}/materials/${project.materialId}`, {
    requiredQuantity: 2, performancePerM2: 1, wastePercentage: 0,
  });
  await assign(finishes[0].id);
  await page.goto(`/quotations?projectId=${project.id}`);
  const save = page.getByRole("button", { name: "Guardar y recalcular", exact: true });
  await save.click();
  await page.getByRole("button", { name: "Definir alcance y trabajos" }).click();
  await page.getByLabel("Alcance de la cotización").fill("Solo muros; sin acabados");
  const row = (name: string) => page.locator("details").filter({ has: page.locator("summary").filter({ hasText: name }) }).first();
  const bodyRow = row(body.name);
  await bodyRow.locator("summary").click();
  await bodyRow.getByLabel(`Clasificación de ${body.name}`).selectOption("INCLUDED");
  await bodyRow.getByLabel("Materiales").selectOption("true");
  await bodyRow.getByLabel("Mano de obra").selectOption("false");
  await bodyRow.getByLabel("Equipo").selectOption("false");
  for (const element of finishes) {
    const finish = row(element.name);
    await finish.locator("summary").click();
    await finish.getByLabel(`Clasificación de ${element.name}`).selectOption("EXCLUDED");
    await finish.getByLabel("Motivo").fill("Acabados fuera del alcance");
  }
  await save.click();
  await expect(bodyRow.getByText("Faltan materiales asignados.")).toBeVisible();
  await expect(page.getByText("Cotización preliminar", { exact: true })).toBeVisible();
  await page.setViewportSize({ width: 390, height: 844 });
  await bodyRow.locator("summary").click();
  await page.getByRole("complementary", { name: "Pendientes por resolver" })
    .getByRole("button", { name: `Ir a la partida ${body.name}`, exact: false }).click();
  await expect(bodyRow.getByLabel(`Clasificación de ${body.name}`)).toBeVisible();
  await expect(bodyRow.locator("summary")).toBeFocused();
  const download = page.waitForEvent("download");
  await page.getByRole("button", { name: "Descargar PDF actualizado" }).click();
  const pdf = testInfo.outputPath("presupuesto-preliminar.pdf");
  await (await download).saveAs(pdf);
  expect((await readFile(pdf)).subarray(0, 4).toString()).toBe("%PDF");

  await assign(body.id);
  await page.getByRole("button", { name: "Cargar / actualizar" }).click();
  await expect(page.getByText("Completa dentro del alcance guardado")).toBeVisible();
  const q: Quotation = await (await request.get(api + `/projects/${project.id}/quotation`)).json();
  expect(q.coverage?.complete).toBe(true);
  expect(q.rooms[0].elements.map(e => e.id)).toEqual([body.id]);
  expect(q.materialCost).toBe(q.rooms[0].elements[0].materialCost);
  expect(q.materialCost).toBeGreaterThan(0);

  const changed = await request.put(api + walls + "/" + created.wall.id, { data: { ...wallData, length: 3 } });
  expect(changed.ok(), await changed.text()).toBeTruthy();
  await page.getByRole("button", { name: "Cargar / actualizar" }).click();
  await expect(page.getByText("Cotización preliminar", { exact: true })).toBeVisible();
});
