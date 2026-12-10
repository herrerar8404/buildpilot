import { readFile } from "node:fs/promises";
import { expect, test } from "./fixtures";

const backend = process.env.E2E_API_URL ?? "http://127.0.0.1:8080";

for (const viewport of [
  { name: "escritorio", width: 1440, height: 900 },
  { name: "pantalla estrecha", width: 390, height: 844 },
]) {
  test(`busca una obra, corrige un pendiente y descarga el PDF en ${viewport.name}`, async ({ page, request, project }, testInfo) => {
    await page.setViewportSize({ width: viewport.width, height: viewport.height });
    const post = async (path: string, data: unknown) => {
      const response = await request.post(`${backend}/api/v1${path}`, { data });
      expect(response.ok(), await response.text()).toBeTruthy();
      return response.json();
    };
    const room = await post(`/projects/${project.id}/rooms`, {
      name: "Terraza", width: 4, length: 5, height: 3, positionX: 0, positionY: 0,
    });
    const wall = await post(`/rooms/${room.id}/walls`, {
      name: "Muro oriente", sideNumber: 1, offset: 0, length: 4, height: 3, thickness: 0.15,
      structuralRole: "UNDETERMINED", openings: [],
    });
    const body = wall.components.find((element: { wallComponent: string }) => element.wallComponent === "BODY");
    await post(`/projects/${project.id}/quotation`, {
      laborCost: 0, indirectCost: 0, profitMargin: 0,
      coverageScope: {
        description: "Cuerpo del muro en obra gris",
        entries: wall.components.map((part: { id: number }) => part.id === body.id ? {
          elementId: body.id, disposition: "INCLUDED", basisQuantity: 12, materialsRequired: true,
          labor: { required: false }, equipment: { required: false },
        } : { elementId: part.id, disposition: "EXCLUDED", reason: "Acabados por separado" }),
      },
    });

    await test.step("Abrir la obra y encontrar la partida", async () => {
      await page.goto("/dashboard");
      await page.getByRole("searchbox", { name: "Buscar proyecto o cliente" }).fill(project.name);
      const row = page.getByRole("row").filter({ hasText: project.name });
      await expect(row).toHaveCount(1);
      await row.getByRole("link", { name: "Abrir plano" }).click();

      const tabs = page.getByRole("navigation", { name: "Secciones del proyecto" });
      await expect(tabs.getByRole("link", { name: "Plano" })).toHaveAttribute("aria-current", "page");
      await tabs.getByRole("link", { name: "Presupuesto" }).click();
      await expect(page.getByRole("region", { name: "Resumen del presupuesto" })).toBeVisible();
      await page.getByRole("searchbox", { name: "Buscar partida" }).fill("terraza");
      await page.getByRole("combobox", { name: "Elemento del presupuesto" }).selectOption(String(body.id));
      await expect(page.getByRole("region", { name: "Partida seleccionada" })).toContainText(body.name);
      await expect.poll(() => page.locator("html").evaluate(html => html.scrollWidth - html.clientWidth)).toBe(0);
      await tabs.getByRole("link", { name: "Cotizaciones" }).click();
    });

    await test.step("Corregir el pendiente de materiales", async () => {
      const pending = page.getByRole("complementary", { name: "Pendientes por resolver" });
      const open = pending.getByRole("button", { name: `Ir a la partida ${body.name}`, exact: false });
      await open.focus();
      await page.keyboard.press("Enter");
      const scope = page.locator(`#quote-scope-${body.id}`);
      await expect(scope.locator("summary")).toBeFocused();
      await expect(scope.getByText("Faltan materiales asignados.")).toBeVisible();
      await scope.getByRole("link", { name: "Asignar materiales en Presupuesto" }).click();
      await expect(page.getByRole("combobox", { name: "Elemento del presupuesto" })).toHaveValue(String(body.id));
      await page.getByRole("combobox", { name: "Material de catálogo" }).selectOption(String(project.materialId));
      await page.getByLabel("Procedencia de cantidad").fill("Medición de prueba en obra");
      await page.getByRole("button", { name: "Guardar material", exact: true }).click();
      await expect(page.getByRole("status")).toContainText("Partida guardada");
      await page.getByRole("navigation", { name: "Secciones del proyecto" })
        .getByRole("link", { name: "Cotizaciones" }).click();
      await expect(page.getByText("Completa dentro del alcance guardado")).toBeVisible();
    });

    await test.step("Descargar y verificar el PDF", async () => {
      const pending = page.getByRole("complementary", { name: "Pendientes por resolver" });
      await expect(pending.getByText("Sin pendientes por partida.")).toBeVisible();
      await expect(page.getByRole("region", { name: "Resumen de cotización" })).toContainText("Total estimado");
      const event = page.waitForEvent("download");
      await page.getByRole("button", { name: "Descargar PDF actualizado" }).click();
      const file = testInfo.outputPath("cotizacion.pdf");
      await (await event).saveAs(file);
      expect((await readFile(file)).subarray(0, 4).toString()).toBe("%PDF");
    });
  });
}
