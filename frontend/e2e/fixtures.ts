import { test as base, expect } from "@playwright/test";

type Project = { id: number; name: string; materialId: number };
export const test = base.extend<{ project: Project }>({
  project: async ({ playwright }, use, testInfo) => {
    const backend = process.env.E2E_API_URL ?? "http://127.0.0.1:8080";
    const api = await playwright.request.newContext({ baseURL: backend });
    const name = `E2E-${testInfo.workerIndex}-${Date.now()}`;
    let projectId: number | undefined, materialId: number | undefined;
    try {
      const response = await api.post("/api/v1/projects", { data: {
        projectName: name, clientName: "Automated test", status: "PENDING", landWidth: 20, landLength: 20,
      } });
      expect(response.ok(), await response.text()).toBeTruthy();
      projectId = (await response.json()).id;
      const material = await api.post("/api/v1/materials", { data: {
        name: `${name}-acabado`, materialType: "OTHER", unitMeasure: "UNIT", unitPrice: 10, isActive: true,
      } });
      expect(material.ok(), await material.text()).toBeTruthy();
      materialId = (await material.json()).id;
      await use({ id: projectId!, name, materialId: materialId! });
    } finally {
      try {
        if (projectId) {
          const response = await api.delete(`/api/v1/projects/${projectId}`);
          expect(response.ok(), "cleanup test project").toBeTruthy();
        }
      } finally {
        try {
          if (materialId) {
            const response = await api.delete(`/api/v1/materials/${materialId}`);
            expect(response.ok(), "cleanup test material").toBeTruthy();
          }
        } finally { await api.dispose(); }
      }
    }
  },
});
export { expect };
