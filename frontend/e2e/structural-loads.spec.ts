import { test, expect } from "./fixtures";
const backend = process.env.E2E_API_URL ?? "http://127.0.0.1:8080";
test("declared load inventory retains sources and signed combinations without claiming analysis", async ({ page, request, project }) => {
 await page.goto(`/structure/${project.id}`);
 await page.getByLabel("Responsable de captura (uso local)").fill("Local E2E");await page.getByLabel("Uso y ocupación",{exact:true}).fill("Vivienda");await page.getByLabel("Ubicación del proyecto",{exact:true}).fill("Sitio de prueba");
 await page.getByRole("button",{name:"Agregar fuente",exact:true}).click();await page.getByLabel("Título fuente 1").fill("Carga sintética para prueba");await page.getByLabel("Documento o referencia fuente 1").fill("Fixture E2E; sin adopción normativa");
 await page.getByRole("button",{name:"Guardar nueva versión estructural",exact:true}).click();await expect(page.getByRole("status")).toContainText("Versión 1 guardada");
 const panel=page.getByRole("region",{name:"Inventario de cargas",exact:true});await panel.getByRole("button",{name:"Agregar caso de carga",exact:true}).click();await panel.getByLabel("Nombre caso 1").fill("D");await panel.getByLabel("Fuente caso 1").selectOption("fuente-1");
 await panel.getByRole("button",{name:"Agregar carga declarada",exact:true}).click();await panel.getByLabel("Caso carga 1").selectOption("caso-1");await panel.getByLabel("Valor carga 1 (kN)").fill("-10");await panel.getByLabel("Fuente carga 1").selectOption("fuente-1");
 await panel.getByRole("button",{name:"Agregar combinación declarada",exact:true}).click();await panel.getByLabel("Nombre combinación 1").fill("Sensibilidad académica");await panel.getByLabel("Fuente combinación 1").selectOption("fuente-1");await panel.getByLabel("Factor caso-1 en combinación 1").fill("1.2");
 await panel.getByRole("button",{name:"Guardar registro de cargas",exact:true}).click();await expect(panel.getByRole("status")).toContainText("análisis no ejecutado");await expect(panel.getByText("Combinación combinacion-1: Z = -12 kN",{exact:true})).toBeVisible();
 const preparation=panel.getByRole("region",{name:"Preparación del análisis global"});
 await preparation.getByRole("button",{name:"Revisar datos para el análisis"}).click();
 await expect(preparation.getByRole("status")).toHaveText("Captura estructural v1 · Vigente · Análisis no ejecutado");
 await expect(preparation.getByText("Plantas capturadas: 1 de 1 declaradas.")).toBeVisible();
 await expect(preparation.getByText("Cargas v1 · Cargas: 1 · Casos: 1 · Combinaciones: 1")).toBeVisible();
 await page.reload();const history=await (await request.get(`${backend}/api/v1/projects/${project.id}/structural-revisions`)).json();const records=await (await request.get(`${backend}/api/v1/projects/${project.id}/structural-revisions/${history[0].id}/loads`)).json();expect(records).toHaveLength(1);expect(records[0].executionState).toBe("NOT_RUN");expect(records[0].summary.combinations[0].components.Z).toBe(-12);await expect(panel.getByText("Combinación combinacion-1: Z = -12 kN",{exact:true})).toBeVisible();
});
