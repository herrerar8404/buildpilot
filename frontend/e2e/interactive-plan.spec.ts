import { test, expect } from "./fixtures";

const backend = process.env.E2E_API_URL ?? "http://127.0.0.1:8080";

test("draws a space, replays a move and rejects overlap without changing the saved plan", async ({ page, request, project }) => {
  const roomsUrl = `${backend}/api/v1/projects/${project.id}/rooms`;
  const obstacle = await request.post(roomsUrl, { data: {
    name: "Pasillo", width: 3, length: 3, height: 3, positionX: 10, positionY: 1,
  } });
  expect(obstacle.ok(), await obstacle.text()).toBeTruthy();
  await page.goto(`/floor-plan/${project.id}`);
  const tool = page.getByLabel("Herramienta del plano");
  const land = page.getByTestId("land-boundary");
  async function drag(from: [number, number], to: [number, number]) {
    await land.scrollIntoViewIfNeeded();
    const [start, end] = await land.evaluate((element: SVGRectElement, points) => {
      const scale = element.width.baseVal.value / 20;
      const matrix = element.getScreenCTM()!;
      return points.map(([x, y]) => {
        const screen = new DOMPoint(element.x.baseVal.value + x * scale, element.y.baseVal.value + y * scale).matrixTransform(matrix);
        return { x: screen.x, y: screen.y };
      });
    }, [from, to]);
    await page.mouse.move(start.x, start.y);
    await page.mouse.down();
    await page.mouse.move(end.x, end.y, { steps: 5 });
    await page.mouse.up();
  }

  async function savedPosition() {
    const response = await request.get(roomsUrl);
    expect(response.ok()).toBeTruthy();
    const rooms = await response.json() as { name: string; positionX: number }[];
    return rooms.find(room => room.name === "Taller")?.positionX;
  }

  await tool.selectOption("rectangle");
  await drag([1, 1], [5, 4]);
  const review = page.getByRole("button", { name: "Revisar nuevo espacio" });
  await expect(review).toBeVisible();
  await review.click();
  await expect(page.getByLabel("Ancho (m)", { exact: true })).toHaveValue("4");
  await expect(page.getByLabel("Largo (m)", { exact: true })).toHaveValue("3");
  await page.getByLabel("Nombre de habitación", { exact: true }).fill("Taller");
  await page.getByLabel("Altura (m), obligatoria", { exact: true }).fill("3");
  await page.getByRole("button", { name: "Crear habitación", exact: true }).click();
  await expect(page.getByTestId("active-room")).toHaveCount(2);
  await page.getByTestId("active-room").and(page.getByRole("button", { name: "Taller", exact: true })).click();

  const save = page.getByRole("button", { name: "Guardar ajuste del plano" });
  await tool.selectOption("move");
  await drag([2, 2], [4, 2]);
  await save.click();
  await expect.poll(savedPosition).toBe(3);
  await page.getByRole("button", { name: "Deshacer ajuste" }).click();
  await expect.poll(savedPosition).toBe(1);
  await page.getByRole("button", { name: "Rehacer ajuste" }).click();
  await expect.poll(savedPosition).toBe(3);

  await tool.selectOption("move");
  await drag([4, 2], [11, 2]);
  await save.click();
  await expect(page.getByRole("alert")).toContainText("solapados");
  expect(await savedPosition()).toBe(3);
});
