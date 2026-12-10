import { test, expect } from "./fixtures";

test("draws partial cornice runs, quantifies whole pieces and protects the support", async ({ page, request, project }) => {
  const root = (process.env.E2E_API_URL ?? "http://127.0.0.1:8080") + "/api/v1";
  const projectPath = `/projects/${project.id}`;
  const trims = root + projectPath + "/decorative-trims";
  const post = async (path: string, data: unknown) => {
    const response = await request.post(root + path, { data });
    expect(response.ok(), await response.text()).toBeTruthy();
    return response.json();
  };
  const room = await post(projectPath + "/rooms", { name: "Frente", width: 8, length: 4, height: 3, positionX: 1, positionY: 1 });
  const wallBody = { name: "Fachada", sideNumber: 1, offset: 0, length: 8, height: 3, thickness: 0.15,
    structuralRole: "UNDETERMINED", openings: [] };
  const { wall } = await post(`/rooms/${room.id}/walls`, wallBody);
  const support = (offset: number, length: number) => ({ wallId: wall.id, face: "FACE_B", offset, length });
  const draft = { name: "Remate superior", kind: "CORNICE", roomId: room.id, profile: "Escalonado", mountingHeight: 3,
    sectionHeight: 0.2, projection: 0.15, sectionArea: 0.02, unitLength: 2, expectedRevision: 0,
    segments: [support(0, 3), support(4, 2)] };
  const trim = await post(projectPath + "/decorative-trims", draft);
  let recipeRevision: number | undefined;
  try {
    expect(trim.length).toBe(5);
    expect(trim.runs).toHaveLength(2);
    await page.goto(`/floor-plan/${project.id}`);
    await expect(page.getByTestId("decorative-trim-run")).toHaveCount(2);
    const panel = page.getByRole("region", { name: "Cornisas y molduras" });
    await expect(panel.getByText(/5 m lineales/)).toBeVisible();
    const wallUrl = root + `/rooms/${room.id}/walls/${wall.id}`;
    const rejected = await request.put(wallUrl, { data: { ...wallBody, length: 3 } });
    expect(rejected.status()).toBe(409);
    const duplicate = await request.post(trims, { data: { ...draft, name: "Duplicado" } });
    expect(duplicate.status()).toBe(409);

    await post(projectPath + "/quotation", { laborCost: 0, indirectCost: 0, profitMargin: 0,
      coverageScope: { description: "Remate independiente", entries: [{
        elementId: trim.id, disposition: "INCLUDED", basisQuantity: 5, reason: null,
        materialsRequired: null, labor: null, equipment: null,
      }] } });
    const recipe = await post("/recipes", { expectedRevision: 0, definition: {
      name: `Remate ${project.name}`, unit: "PIECE", works: [{ key: "trim", name: "Piezas completas", unit: "PIECE",
        source: "PIECES", component: "COMMON", resources: [{ key: "trim-material", kind: "MATERIAL", catalogId: project.materialId,
          mode: "CONSUMPTION", consumption: 1, waste: 0, covers: [] }] }],
    } });
    const application = { versionId: recipe.versions[0].id, expectedRevision: 0, bindings: [] };
    const preview = await post(`/construction-elements/${trim.id}/recipe/preview`, application);
    expect(preview.proposed.report.bases[0].quantity).toBe(3);
    const applied = await request.put(root + `/construction-elements/${trim.id}/recipe`, { data: { ...application, previewToken: preview.token } });
    expect(applied.ok(), await applied.text()).toBeTruthy();
    recipeRevision = (await applied.json()).revision;

    await panel.getByRole("button", { name: "Editar Remate superior" }).click();
    await panel.getByLabel("Longitud 1 (m)", { exact: true }).fill("1");
    await panel.getByRole("button", { name: "Guardar moldura" }).click();
    await expect(panel.getByText(/3 m lineales/)).toBeVisible();
    const after = await request.get(root + `/construction-elements/${trim.id}/recipe`);
    expect(after.ok()).toBeTruthy();
    const saved = await after.json();
    recipeRevision = saved.revision;
    expect(saved.snapshot.report.bases[0].quantity).toBe(2);
    expect(saved.snapshot.report.materials).toBe(20);
  } finally {
    if (recipeRevision !== undefined) {
      const applied = await request.get(root + `/construction-elements/${trim.id}/recipe`);
      if (applied.ok()) await request.delete(root + `/construction-elements/${trim.id}/recipe?expectedRevision=${(await applied.json()).revision}`);
    }
    const inventory = await (await request.get(trims)).json();
    const current = inventory.trims.find((t: { id: number }) => t.id === trim.id);
    if (current) {
      const cleanup = await request.delete(trims + `/${trim.id}?expectedRevision=${current.revision}`);
      expect(cleanup.ok(), await cleanup.text()).toBeTruthy();
    }
  }
});
