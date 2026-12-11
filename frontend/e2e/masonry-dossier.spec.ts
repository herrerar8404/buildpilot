import { test, expect } from "./fixtures";
const backend=process.env.E2E_API_URL??"http://127.0.0.1:8080";
test("masonry dossier preserves missing details and identifies pending design after reload",async({page,request,project})=>{
 const roomResponse=await request.post(`${backend}/api/v1/projects/${project.id}/rooms`,{data:{name:"A",width:4,length:4,height:3,positionX:0,positionY:0}});expect(roomResponse.ok()).toBeTruthy();const room=await roomResponse.json();
 const wallResponse=await request.post(`${backend}/api/v1/rooms/${room.id}/walls`,{data:{name:"Muro E2E",sideNumber:1,offset:0,length:4,height:3,thickness:0.15,structuralRole:"LOAD_BEARING_PROPOSED",openings:[]}});expect(wallResponse.ok(),await wallResponse.text()).toBeTruthy();const wall=(await wallResponse.json()).wall;
 await page.goto(`/structure/${project.id}`);await page.getByLabel("Responsable de captura (uso local)").fill("Local E2E");await page.getByLabel("Uso y ocupación",{exact:true}).fill("Casa");await page.getByLabel("Ubicación del proyecto",{exact:true}).fill("Sitio de prueba");await page.getByRole("button",{name:"Agregar fuente",exact:true}).click();await page.getByLabel("Título fuente 1").fill("Especificación de prueba");await page.getByLabel("Documento o referencia fuente 1").fill("Fixture sin adopción normativa");await page.getByRole("button",{name:"Guardar nueva versión estructural",exact:true}).click();await expect(page.getByRole("status")).toContainText("Versión 1 guardada");
 const panel=page.getByRole("region",{name:"Expediente de mampostería",exact:true});await panel.getByLabel("Agregar ficha de muro físico").selectOption(String(wall.id));await panel.getByLabel(`Especificación de pieza muro ${wall.id}`).fill("Pieza de prueba, ensayo pendiente");await panel.getByLabel(`Fuente muro ${wall.id}`).selectOption("fuente-1");await panel.getByRole("button",{name:"Agregar castillo o cadena declarados",exact:true}).click();await panel.getByLabel("Identidad física confinamiento 1").fill("C1");await panel.getByLabel(`Muro #${wall.id}`,{exact:true}).check();await panel.getByLabel("Fuente confinamiento 1").selectOption("fuente-1");
 await panel.getByLabel("Registrar ubicación del eje 1").check();
 for(const end of ["Inicio","Fin"]){
  for(const coordinate of ["X","Y","Z"]){
   await panel.getByLabel(`${end} ${coordinate} del eje 1 (m)`).fill("0");
  }
 }
 await panel.getByRole("button",{name:"Guardar expediente de mampostería",exact:true}).click();
 await expect(panel.getByRole("alert")).toContainText("El inicio y el fin del eje deben ser distintos");
 await expect(panel.getByLabel("Identidad física confinamiento 1")).toHaveValue("C1");
 await panel.getByLabel("Fin Z del eje 1 (m)").fill("3");
 await panel.getByRole("button",{name:"Guardar expediente de mampostería",exact:true}).click();await expect(panel.getByRole("status")).toContainText("sin comprobar");await expect(panel.getByText("Geometría de confinamiento incompleta: C1",{exact:true})).toBeVisible();
 await page.reload();await expect(panel.getByLabel("Especificación de pieza muro "+wall.id)).toHaveValue("Pieza de prueba, ensayo pendiente");await expect(panel.getByLabel("Longitud confinamiento 1 (m)")).toBeEmpty();
 await expect(panel.getByLabel("Inicio Z del eje 1 (m)")).toHaveValue("0");
 await expect(panel.getByLabel("Fin Z del eje 1 (m)")).toHaveValue("3");
 await expect(panel.getByText("Castillo C1 · Eje declarado de (0, 0, 0) a (0, 0, 3) m en X, Y, Z")).toBeVisible();
 await expect(panel.getByText(/Diseño: no ejecutado. Capacidad: sin comprobar/)).toBeVisible();
 const history=await(await request.get(`${backend}/api/v1/projects/${project.id}/structural-revisions`)).json();const records=await(await request.get(`${backend}/api/v1/projects/${project.id}/structural-revisions/${history[0].id}/masonry`)).json();expect(records).toHaveLength(1);
 expect(records[0].input.confinement[0].axis).toEqual({start:{x:0,y:0,z:0},end:{x:0,y:0,z:3}});
 expect(records[0].input.confinement[0].length).toBeNull();expect(records[0].verificationState).toBe("NOT_CHECKED");
});
