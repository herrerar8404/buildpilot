import { readFile } from "node:fs/promises";
import { test, expect } from "./fixtures";

const backend = process.env.E2E_API_URL ?? "http://127.0.0.1:8080";

test("two levels, physical wall and face materials reconcile with quotation and PDF", async ({ page, request, project }, testInfo) => {
  await page.setViewportSize({ width: 1440, height: 900 });
  const errors: string[] = [];
  page.on("pageerror", error => errors.push(error.message));
  page.on("console", message => {
    if (message.type() === "error" && /same key|unique.*key/i.test(message.text())) errors.push(message.text());
  });
  await page.goto("/dashboard");
  await page.getByRole("searchbox", { name: "Buscar proyecto o cliente" }).fill(project.name);
  await page.getByRole("row").filter({ hasText: project.name }).getByRole("link", { name: "Abrir plano" }).click();
  const levels = page.getByRole("region", { name: "Plantas del proyecto" });
  await levels.getByRole("button", { name: "Agregar planta" }).click();
  await levels.getByLabel("Elevación de planta (m)").fill("3");
  await levels.getByLabel("Altura de planta (m)").fill("3");
  await levels.getByRole("button", { name: "Guardar planta", exact: true }).click();
  await expect(levels.getByLabel("Planta activa")).toContainText("Planta alta");
  await expect(levels.getByRole("button", { name: "Agregar planta" })).toBeDisabled();

  // Create through the actual room form rather than seeding the geometry.
  await page.getByRole("button", { name: /Agregar habitación/ }).click();
  await page.getByLabel("Nombre de habitación", { exact: true }).fill("Terraza E2E");
  await page.getByLabel("Altura (m), obligatoria", { exact: true }).fill("3");
  await page.getByLabel("Ancho (m)", { exact: true }).fill("6");
  await page.getByLabel("Largo (m)", { exact: true }).fill("5");
  await page.getByRole("button", { name: "Crear habitación", exact: true }).click();
  await page.getByTestId("active-room").click();
  const panel = page.getByRole("region", { name: "Muros físicos del espacio" });
  await expect(panel.getByText(/No hay muros físicos definidos/)).toBeVisible();
  const roomsResponse = await request.get(`${backend}/api/v1/projects/${project.id}/rooms`);
  expect(roomsResponse.ok()).toBeTruthy();
  const room = (await roomsResponse.json()).find((r: { name: string }) => r.name === "Terraza E2E");
  expect(await (await request.get(`${backend}/api/v1/rooms/${room.id}/construction-elements`)).json()).toEqual([]);

  await panel.getByRole("button", { name: "Agregar tramo de muro" }).click();
  await panel.getByLabel("Nombre del muro").fill("Muro E2E");
  await panel.getByLabel("Longitud del muro (m)").fill("6");
  await panel.getByLabel("Espesor (m)").fill("0.15");
  for (let n = 1; n <= 2; n++) {
    await panel.getByRole("button", { name: "Añadir abertura al muro" }).click();
    await panel.getByLabel(`Tipo abertura ${n}`).selectOption("WINDOW");
    await panel.getByLabel(`X abertura ${n}`).fill("1");
    await panel.getByLabel(`Y abertura ${n}`).fill(n === 1 ? "0" : "2");
    await panel.getByLabel(`Ancho abertura ${n}`).fill("1");
    await panel.getByLabel(`Alto abertura ${n}`).fill("1");
  }
  await panel.getByRole("button", { name: "Guardar muro y aberturas" }).click();
  await expect(panel.getByText(/área neta 16.0000/)).toBeVisible();
  await expect(page.getByTestId("physical-wall-line")).toHaveCount(1);
  const wallsUrl = `${backend}/api/v1/rooms/${room.id}/walls`;
  const before = (await (await request.get(wallsUrl)).json())[0];
  expect(before.components).toHaveLength(3);
  const face = panel.getByRole("heading", { name: /Muro E2E — cara A/ }).locator("..");
  await face.getByRole("combobox", { name: "Material", exact: true }).selectOption(String(project.materialId));
  await face.getByLabel("Consumo por m²").fill("0.5");
  await face.getByRole("button", { name: "Agregar material" }).click();
  await expect(face.getByText("Costo de superficie: $80.00")).toBeVisible();

  await expect(page.getByTestId("plan-opening-window")).toHaveCount(2);
  const wallOnPlan = page.getByRole("button", { name: "Seleccionar muro Muro E2E", exact: true });
  await wallOnPlan.focus();
  await page.keyboard.press("Enter");
  const inspector = page.getByRole("complementary", { name: "Muro seleccionado" });
  await expect(inspector.getByText("Longitud", { exact: true })).toBeVisible();
  await expect(inspector.getByText(`${project.name}-acabado`, { exact: true })).toBeVisible();
  await inspector.getByRole("button", { name: "Editar muro", exact: true }).click();
  const wallForm = page.getByRole("form", { name: "Editar muro junto al plano" });
  await expect(wallForm).toBeFocused();
  await expect(wallForm.getByLabel("Nombre del muro")).toBeInViewport();
  await expect(page.getByTestId("plan-opening-window").first()).toBeInViewport();
  await wallForm.getByLabel("Ancho abertura 1").fill("7");
  await wallForm.getByRole("button", { name: "Guardar muro y aberturas" }).click();
  await expect(wallForm.getByRole("alert")).toContainText("La abertura no cabe");
  expect((await (await request.get(wallsUrl)).json())[0].wall).toEqual(before.wall);
  await wallForm.getByLabel("Ancho abertura 1").fill("1.5");
  await wallForm.getByRole("button", { name: "Guardar muro y aberturas" }).click();
  await expect(wallForm).toHaveCount(0);
  await expect(panel.getByText(/área neta 15.5000/)).toBeVisible();
  await expect(face.getByText("Costo de superficie: $77.50")).toBeVisible();
  const after = (await (await request.get(wallsUrl)).json())[0];
  expect(after.wall.openings.map((o: { id: number }) => o.id)).toEqual(before.wall.openings.map((o: { id: number }) => o.id));
  expect(after.components.map((c: { id: number }) => c.id)).toEqual(before.components.map((c: { id: number }) => c.id));
  const bodyId = after.components.find((c: { wallComponent: string }) => c.wallComponent === "BODY").id;
  expect(await (await request.get(`${backend}/api/v1/construction-elements/${bodyId}/materials`)).json()).toEqual([]);

  const tabs = page.getByRole("navigation", { name: "Secciones del proyecto" });
  await tabs.getByRole("link", { name: "Presupuesto" }).click();
  await expect(tabs.getByRole("link", { name: "Presupuesto" })).toHaveAttribute("aria-current", "page");
  await tabs.getByRole("link", { name: "Cotizaciones" }).click();
  await expect(page.getByText("La obra aún no tiene cotización. Guarda para crearla.", { exact: true })).toBeVisible();
  await page.getByRole("button", { name: "Guardar y recalcular" }).click();
  await expect(page.locator("dl").getByText("$77.50")).toHaveCount(3);
  await expect(page.getByRole("heading", { name: /Planta alta \/ Terraza E2E/ })).toBeVisible();
  await page.getByLabel("Notas", { exact: true }).fill("Cotización comprobada");
  await expect(page.getByRole("button", { name: "Descargar PDF actualizado" })).toHaveCount(0);
  await page.getByRole("button", { name: "Guardar y recalcular" }).click();
  const downloadPromise = page.waitForEvent("download");
  await page.getByRole("button", { name: "Descargar PDF actualizado" }).click();
  const download = await downloadPromise;
  const pdfPath = testInfo.outputPath("quotation.pdf");
  await download.saveAs(pdfPath);
  expect((await readFile(pdfPath)).subarray(0, 4).toString()).toBe("%PDF");
  expect(errors).toEqual([]);

  await page.goto(`/floor-plan/${project.id}`);
  await expect(page.getByTestId("active-room")).toHaveCount(0);
  await page.getByLabel("Planta activa").selectOption(String(room.levelId));
  await expect(page.getByTestId("active-room")).toHaveCount(1);
});

test("legacy estimates remain protected when physical-wall adoption is requested", async ({ page, request, project }) => {
  const roomResponse = await request.post(`${backend}/api/v1/projects/${project.id}/rooms`, { data: {
    name: "Legado E2E", geometryMode: "LEGACY", shapeType: "RECTANGLE", wallCount: 4,
    width: 4, length: 4, height: 3, positionX: 0, positionY: 0,
  } });
  expect(roomResponse.ok()).toBeTruthy();
  const room = await roomResponse.json();
  const estimate = await request.put(`${backend}/api/v1/rooms/${room.id}/estimation`, { data: { openings: [] } });
  expect(estimate.ok()).toBeTruthy();
  const elementsUrl = `${backend}/api/v1/rooms/${room.id}/construction-elements`;
  const before = await (await request.get(elementsUrl)).json();
  expect(before).toHaveLength(6);
  await page.goto(`/floor-plan/${project.id}`);
  await page.getByTestId("active-room").click();
  await page.getByRole("button", { name: /Adoptar muros físicos/ }).click();
  await expect(page.getByRole("alert")).toContainText("conciliarse");
  expect(await (await request.get(elementsUrl)).json()).toEqual(before);
  expect((await (await request.get(`${backend}/api/v1/rooms/${room.id}`)).json()).geometryMode).toBe("LEGACY");
});
