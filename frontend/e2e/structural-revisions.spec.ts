import { test, expect } from "./fixtures";
const backend = process.env.E2E_API_URL ?? "http://127.0.0.1:8080";
test("structural drafts keep immutable geometry and mark prior revisions stale after an architectural edit", async ({ page, request, project }) => {
 const response = await request.post(`${backend}/api/v1/projects/${project.id}/rooms`, { data: { name: "A", width: 4, length: 4, height: 3, positionX: 0, positionY: 0 } }); expect(response.ok()).toBeTruthy(); const room = await response.json();
 await page.goto(`/structure/${project.id}`);
 await page.getByLabel("Responsable de captura (uso local)").fill("Ricardo E2E"); await page.getByLabel("Uso y ocupación", { exact: true }).fill("Vivienda"); await page.getByLabel("Ubicación del proyecto", { exact: true }).fill("Sitio E2E por medir");
 await page.getByRole("button", { name: "Guardar nueva versión estructural", exact: true }).click(); await expect(page.getByRole("status")).toContainText("Versión 1 guardada");
 await expect(page.getByText(/Cálculo: no ejecutado. Revisión profesional: sin revisar/)).toBeVisible();
 const url = `${backend}/api/v1/projects/${project.id}/structural-revisions`; const initial = (await (await request.get(url)).json())[0]; expect(initial.input.measurements).toEqual([]); expect(initial.reviewState).toBe("UNREVIEWED");
 await page.getByRole("link", { name: "Volver al plano", exact: true }).click(); await page.getByTestId("active-room").click(); await page.getByLabel("Posición X (m)", { exact: true }).fill("2"); await page.getByRole("button", { name: "Guardar cambios", exact: true }).click(); await expect(page.getByText("Habitación actualizada exitosamente.")).toBeVisible();
 await page.getByRole("link", { name: "Datos y versiones estructurales", exact: true }).click(); await expect(page.getByText(/Desactualizada. Borrador arquitectónico/)).toBeVisible();
 await page.getByRole("button", { name: "Guardar nueva versión estructural", exact: true }).click(); await expect(page.getByRole("status")).toContainText("Versión 2 guardada");
 const history = await (await request.get(url)).json(); expect(history).toHaveLength(2); expect(history[0].stale).toBe(false); expect(history[1].stale).toBe(true); expect(history[1].architectureHash).toBe(initial.architectureHash); expect(history[1].snapshotHash).toBe(initial.snapshotHash); expect(history[0].architectureHash).not.toBe(initial.architectureHash);
 const old = await (await request.get(`${url}/${initial.id}`)).json(); expect(old.architecture.rooms[0].positionX).toBe(0); expect(history[0].architecture.rooms[0].positionX).toBe(2); expect(old.reviewState).toBe("UNREVIEWED"); expect(room.id).toBeTruthy();
});
