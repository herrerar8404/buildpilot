import { test, expect } from "./fixtures";

const backend = process.env.E2E_API_URL ?? "http://127.0.0.1:8080";

test("captures a column and beam through a shared node across two levels", async ({ page, request, project }) => {
  const levelsUrl = `${backend}/api/v1/projects/${project.id}/levels`;
  const initial = await request.get(levelsUrl);
  expect(initial.ok()).toBeTruthy();
  const [ground] = await initial.json();
  const created = await request.post(levelsUrl, { data: { name: "Alta", elevation: 3, height: 3 } });
  expect(created.ok(), await created.text()).toBeTruthy();
  const upper = await created.json();

  await page.goto(`/structure/${project.id}`);
  await page.getByLabel("Responsable de captura (uso local)").fill("Captura E2E");
  await page.getByLabel("Sistema propuesto").selectOption("RC1");
  await page.getByLabel("Niveles declarados").selectOption("2");
  await page.getByLabel("Uso y ocupación", { exact: true }).fill("Casa");
  await page.getByLabel("Ubicación del proyecto", { exact: true }).fill("Sitio de prueba");
  await page.getByRole("button", { name: "Agregar fuente", exact: true }).click();
  await page.getByLabel("Título fuente 1").fill("Plano de prueba");
  await page.getByLabel("Documento o referencia fuente 1").fill("Fixture de captura de dos niveles");
  await page.getByRole("button", { name: "Guardar nueva versión estructural", exact: true }).click();

  const panel = page.getByRole("region", { name: "Expediente de marcos", exact: true });
  await panel.getByLabel("Fuente del expediente de marcos").selectOption("fuente-1");
  for (const node of [
    { id: "N1", levelId: ground.id, x: 0, z: 0 },
    { id: "N2", levelId: upper.id, x: 0, z: 3 },
    { id: "N3", levelId: upper.id, x: 4, z: 3 },
  ]) {
    await panel.getByRole("button", { name: "Agregar nodo de conexión" }).click();
    await panel.getByLabel(`Planta de ${node.id}`).selectOption(String(node.levelId));
    await panel.getByLabel(`X de ${node.id} (m)`).fill(String(node.x));
    await panel.getByLabel(`Y de ${node.id} (m)`).fill("0");
    await panel.getByLabel(`Z de ${node.id} (m)`).fill(String(node.z));
  }
  await panel.getByLabel("Referencia de conexión de N2").fill("Detalle J-02");
  for (const member of [
    { id: "E1", kind: "COLUMN", start: "N1", end: "N2" },
    { id: "E2", kind: "BEAM", start: "N2", end: "N3" },
  ]) {
    await panel.getByRole("button", { name: "Agregar columna o trabe" }).click();
    await panel.getByLabel(`Tipo de ${member.id}`).selectOption(member.kind);
    await panel.getByLabel(`Nodo inicial de ${member.id}`).selectOption(member.start);
    await panel.getByLabel(`Nodo final de ${member.id}`).selectOption(member.end);
  }
  await expect(panel.getByRole("button", { name: "Quitar nodo N2" })).toBeDisabled();
  await panel.getByRole("button", { name: "Guardar expediente de marcos", exact: true }).click();
  await expect(panel.getByRole("status")).toHaveText("Expediente de marcos v1 guardado.");

  await page.reload();
  await expect(panel.getByText("Columna E1 · N1 → N2")).toBeVisible();
  await expect(panel.getByText("Trabe E2 · N2 → N3")).toBeVisible();
  await expect(panel.getByLabel("Referencia de conexión de N2")).toHaveValue("Detalle J-02");
  await expect(panel.getByLabel("Planta de N2")).toHaveValue(String(upper.id));
  await expect(panel.getByLabel("Ancho de sección de E1 (m)")).toBeEmpty();
  await expect(panel.getByText(/Análisis no ejecutado/)).toBeVisible();
});
