import { test, expect } from "./fixtures";

const backend = process.env.E2E_API_URL ?? "http://127.0.0.1:8080";

test("compares preliminary axes and preserves a protected room", async ({ page, request, project }) => {
  const created = await request.post(`${backend}/api/v1/projects/${project.id}/rooms`, {
    data: { name: "Cochera", roomType: "GARAGE", width: 4, length: 4, height: 3, positionX: 0, positionY: 0 },
  });
  expect(created.ok()).toBeTruthy();
  const room = await created.json();
  for (const sideNumber of [1, 2]) {
    const wall = await request.post(`${backend}/api/v1/rooms/${room.id}/walls`, {
      data: { name: `Muro ${sideNumber}`, sideNumber, offset: 0, length: 4, height: 3, thickness: 0.15,
        structuralRole: "UNDETERMINED", openings: [] },
    });
    expect(wall.ok(), await wall.text()).toBeTruthy();
  }
  await page.goto(`/structure/${project.id}`);
  await page.getByLabel("Responsable de captura (uso local)").fill("Local E2E");
  await page.getByLabel("Sistema propuesto").selectOption("RC1");
  await page.getByLabel("Uso y ocupación", { exact: true }).fill("Casa");
  await page.getByLabel("Ubicación del proyecto", { exact: true }).fill("Sitio de prueba");
  await page.getByRole("button", { name: "Guardar nueva versión estructural", exact: true }).click();

  const panel = page.getByRole("region", { name: "Anteproyecto estructural", exact: true });
  await panel.getByRole("button", { name: "Generar alternativas preliminares" }).click();
  await expect(panel.getByRole("heading", { name: "Dirección X" })).toBeVisible();
  await expect(panel.getByRole("heading", { name: "Dirección Y" })).toBeVisible();
  await expect(panel.getByText("Estimación preliminar para presupuesto. Requiere revisión estructural antes de construir.")).toBeVisible();

  const save = panel.getByRole("button", { name: "Guardar dirección X para presupuesto" });
  const history = panel.getByRole("region", { name: "Alternativas guardadas", exact: true });
  await save.click();
  await expect(history.getByText(/Alternativa #\d+ · Dirección X/)).toBeVisible();
  await save.click();
  await expect(panel.getByRole("status")).toHaveText(/Alternativa #\d+ guardada/);
  await expect(history.getByRole("listitem")).toHaveCount(1);

  await panel.getByRole("checkbox", { name: new RegExp(`Cochera #${room.id}`) }).check();
  await expect(panel.getByRole("heading", { name: "Dirección X" })).toHaveCount(0);
  await panel.getByRole("button", { name: "Recalcular alternativas" }).click();
  await expect(panel.getByText(/La búsqueda no encontró tramos/)).toBeVisible();
  await expect(panel.getByRole("heading", { name: "Dirección Y" })).toHaveCount(0);
  await page.reload();
  await expect(history.getByText(/Alternativa #\d+ · Dirección X/)).toBeVisible();
  await expect(history.getByRole("listitem")).toHaveCount(1);
  await history.getByRole("button", { name: /Presupuesto preliminar de la alternativa/ }).click();
  const budget = history.getByRole("region", { name: "Presupuesto estructural preliminar" });
  await budget.getByLabel("Tarifa por metro de trabe", { exact: true }).fill("125");
  await budget.getByLabel("Fuente de tarifa por metro de trabe", { exact: true }).fill("Proveedor prueba");
  await budget.getByRole("button", { name: "Guardar presupuesto preliminar" }).click();
  await expect(budget.getByRole("row", { name: /Ejes de columna/ })).toContainText("Pendiente");
  await expect(budget.getByText(/Subtotal de partidas con tarifa/)).toContainText("500");
  await expect(budget.getByRole("region", { name: "Longitud de trabes por espacio responsable" }))
    .toContainText(new RegExp(`Espacio #${room.id} · Nivel #\\d+: 4 m · .*500`));
  const download = page.waitForEvent("download");
  await budget.getByRole("button", { name: "Descargar presupuesto preliminar PDF" }).click();
  expect((await download).suggestedFilename()).toMatch(/^presupuesto-preliminar-\d+\.pdf$/);

  const quotation = await request.post(`${backend}/api/v1/projects/${project.id}/quotation`, {
    data: { laborCost: 900, indirectCost: 0, profitMargin: 0 },
  });
  expect(quotation.ok(), await quotation.text()).toBeTruthy();
  await budget.getByRole("link", { name: "Revisar en cotización comercial" }).click();
  const integration = page.getByRole("region", { name: "Estructura en la cotización" });
  await integration.getByRole("button", { name: /Revisar presupuesto estructural/ }).click();
  const preview = integration.getByRole("region", { name: "Vista previa de planeación" });
  await expect(preview.getByText(/Cotización comercial:/)).toContainText("900");
  await expect(preview.getByText(/Total de planeación:/)).toContainText("1,400");
  await expect(preview.getByText(/Sin tarifa: Ejes de columna/)).toBeVisible();
  await expect(integration.getByText(/Total preliminar de planeación:/)).toHaveCount(0);
  await integration.getByRole("checkbox", { name: /Confirmo que revisé el alcance/ }).check();
  await integration.getByRole("button", { name: "Vincular al total de planeación" }).click();
  await expect(integration.getByText(/Total preliminar de planeación/)).toContainText("1,400");
  await expect(integration.getByRole("list", { name: "Partidas del presupuesto vinculado" }).getByRole("listitem").filter({ hasText: "Ejes de columna" })).toContainText("Tarifa pendiente");
  await page.reload();
  await expect(integration.getByText(/Total preliminar de planeación/)).toContainText("1,400");

  await integration.getByRole("button", { name: /Revisar presupuesto estructural/ }).click();
  await integration.getByRole("checkbox", { name: /Ejes de trabe/ }).check();
  await expect(preview.getByText("Total de planeación pendiente de tarifas.")).toBeVisible();
  await expect(integration.getByText(/Total preliminar de planeación:/)).toContainText("1,400");
  await integration.getByRole("checkbox", { name: /Ejes de columna/ }).check();
  await expect(preview.getByText(/Total de planeación:/)).toContainText("900");
  await expect(preview.getByText(/Sin tarifa:/)).toHaveCount(0);
  await integration.getByRole("checkbox", { name: /Ejes de columna/ }).uncheck();
  await integration.getByRole("checkbox", { name: /Confirmo que revisé el alcance/ }).check();
  await integration.getByRole("button", { name: "Vincular al total de planeación" }).click();
  await expect(integration.getByText("Pendiente de tarifas estructurales.")).toBeVisible();
  await expect(integration.getByText(/Total preliminar de planeación:/)).toHaveCount(0);
  await page.reload();
  await expect(integration.getByRole("listitem").filter({ hasText: "Ejes de trabe" })).toContainText("Ya contemplada; no se suma");

});
