import { test, expect } from "./fixtures";
const backend = process.env.E2E_API_URL ?? "http://127.0.0.1:8080";
test("layout validation rejects overlaps and explicit boundary conflicts while allowing adjacent and separate-level spaces", async ({ page, request, project }) => {
  async function post(path: string, data: unknown) {
    const response = await request.post(`${backend}/api/v1${path}`, { data }); expect(response.ok(), await response.text()).toBeTruthy(); return response.json();
  }
  const a = await post(`/projects/${project.id}/rooms`, { name: "A", width: 2, length: 2, height: 3, positionX: 0, positionY: 0 });
  await page.goto(`/floor-plan/${project.id}`);
  const validation = page.getByRole("region", { name: "Validación geométrica del plano", exact: true });
  await expect(validation.getByRole("status")).toContainText("Sin errores geométricos");
  await page.getByRole("button", { name: "Agregar habitación", exact: true }).click();
  await page.getByLabel("Nombre de habitación", { exact: true }).fill("B");
  await page.getByLabel("Altura (m), obligatoria", { exact: true }).fill("3");
  await page.getByLabel("Ancho (m)", { exact: true }).fill("2");
  await page.getByLabel("Largo (m)", { exact: true }).fill("2");
  await page.getByLabel("Posición X (m)", { exact: true }).fill("1");
  await page.getByRole("button", { name: "Crear habitación", exact: true }).click();
  await expect(page.getByText(/tienen interiores solapados/).first()).toBeVisible();
  await expect(page.getByLabel("Nombre de habitación", { exact: true })).toHaveValue("B");
  await page.getByLabel("Posición X (m)", { exact: true }).fill("2");
  await page.getByRole("button", { name: "Crear habitación", exact: true }).click();
  await expect(page.getByTestId("active-room")).toHaveCount(2);
  await page.getByRole("button", { name: "B", exact: true }).click();
  await page.getByLabel("Posición X (m)", { exact: true }).fill("6");
  await page.getByRole("button", { name: "Guardar cambios", exact: true }).click();
  await expect(validation.getByText(/grupos de espacios desconectados/)).toBeVisible();
  await validation.getByRole("button", { name: "Editar límite edificable" }).click();
  const boundary = [[0, 0], [4, 0], [4, 4], [0, 4]];
  for (let i = 0; i < boundary.length; i++) for (const [axis, n] of [["X", 0], ["Y", 1]] as const)
    await validation.getByLabel(`${axis} vértice ${i + 1} del límite edificable`, { exact: true }).fill(String(boundary[i][n]));
  await validation.getByRole("button", { name: "Guardar límite edificable", exact: true }).click();
  await expect(validation.getByRole("alert")).toContainText("excede el límite edificable");
  await expect(page.getByTestId("buildable-boundary")).toHaveCount(0);
  await validation.getByRole("button", { name: "Cancelar límite", exact: true }).click();
  await page.getByLabel("Posición X (m)", { exact: true }).fill("2");
  await page.getByRole("button", { name: "Guardar cambios", exact: true }).click();
  await expect(validation.getByText(/grupos de espacios desconectados/)).toHaveCount(0);
  await validation.getByRole("button", { name: "Editar límite edificable" }).click();
  for (let i = 0; i < boundary.length; i++) for (const [axis, n] of [["X", 0], ["Y", 1]] as const)
    await validation.getByLabel(`${axis} vértice ${i + 1} del límite edificable`, { exact: true }).fill(String(boundary[i][n]));
  await validation.getByRole("button", { name: "Guardar límite edificable", exact: true }).click();
  await expect(page.getByTestId("buildable-boundary")).toHaveCount(1);
  await page.getByLabel("Posición X (m)", { exact: true }).fill("3");
  await page.getByRole("button", { name: "Guardar cambios", exact: true }).click();
  await expect(page.getByRole("alert")).toContainText("excede el límite edificable");
  const saved = (await (await request.get(`${backend}/api/v1/projects/${project.id}/rooms`)).json()).find((r: { name: string }) => r.name === "B"); expect(saved.positionX).toBe(2);
  const upper = await post(`/projects/${project.id}/levels`, { name: "Alta", elevation: 3.2, height: 3 });
  await post(`/projects/${project.id}/rooms`, { name: "Sobre A", levelId: upper.id, width: 2, length: 2, height: 3, positionX: 0, positionY: 0 });
  await validation.getByRole("button", { name: "Validar geometría guardada" }).click();
  await expect(validation.getByRole("status")).toContainText("Sin errores geométricos");
  const report = await (await request.get(`${backend}/api/v1/projects/${project.id}/floor-plan/validation`)).json();
  expect(report.status).toBe("VALID"); expect(report.issues).toEqual([]); expect(a.id).toBeTruthy();
});
