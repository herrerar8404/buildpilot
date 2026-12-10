import { test, expect } from "./fixtures";

test("quotes exterior pavement without a room and measures a single curb edge", async ({ page, request, project }) => {
  const root = (process.env.E2E_API_URL ?? "http://127.0.0.1:8080") + "/api/v1";
  const projectPath = root + `/projects/${project.id}`;
  const url = projectPath + "/sidewalks";
  const levels = await (await request.get(projectPath + "/levels")).json();
  const levelId = levels[0].id;
  const draft = { name:"Acceso", levelId, shape:"CONTOUR", scope:"EXTERIOR", location:"Frente, fuera del límite",
    points:[{x:-1,y:1},{x:4,y:1},{x:4,y:2.2},{x:-1,y:2.2}], width:null, elevation:0,
    slope:{percent:0,direction:null}, expectedRevision:0,
    parts:[{name:"Concreto",measure:"VOLUME",thickness:0.1},{name:"Guarnición sur",measure:"LENGTH",edge:1,offset:0,length:5,sectionArea:0.04}] };
  async function post(path:string,data:unknown) {
    const r=await request.post(path,{data}); expect(r.ok(),await r.text()).toBeTruthy(); return r.json();
  }
  const preview=await post(url+"/preview",draft);
  expect(preview.projectedArea).toBe(6);
  expect(preview.developedArea).toBe(6);
  const saved=await post(url,draft);
  const uses=new Map<number,number>();
  try {
    expect((await (await request.get(projectPath+"/rooms")).json())).toEqual([]);
    const [layer,curb]=saved.parts;
    const roomConflict=await request.post(projectPath+"/rooms",{data:{name:"Cruce",width:2,length:2,height:3,positionX:1,positionY:1}});
    expect(roomConflict.status()).toBe(409);
    const invalid=await request.post(url,{data:{...draft,name:"Duplicada"}});
    expect(invalid.status()).toBe(409);
    await page.goto(`/floor-plan/${project.id}`);
    await expect(page.getByTestId("sidewalk-outline")).toHaveCount(1);
    await expect(page.getByRole("region",{name:"Banquetas y guarniciones"}).getByText("Acceso",{exact:true})).toBeVisible();

    const entries=saved.parts.map((p:{id:number},i:number)=>({elementId:p.id,disposition:"INCLUDED",basisQuantity:i===0?0.6:5,materialsRequired:null}));
    await post(projectPath+"/quotation",{laborCost:0,indirectCost:0,profitMargin:0,coverageScope:{description:"Exterior",entries}});
    for(const [part,source,unit,quantity] of [[layer,"VOLUME","M3",0.6],[curb,"LENGTH","ML",5]] as const){
      const recipe=await post(root+"/recipes",{expectedRevision:0,definition:{name:`Banqueta ${project.name} ${unit}`,unit,works:[{
        key:"work",name:"Recursos",unit,source,component:"COMMON",resources:[{
          key:"material",kind:"MATERIAL",catalogId:project.materialId,mode:"CONSUMPTION",consumption:1,waste:0,covers:[],
        }],
      }]}});
      const recipeUrl=root+`/construction-elements/${part.id}/recipe`;
      const application={versionId:recipe.versions[0].id,expectedRevision:0,bindings:[]};
      const check=await post(recipeUrl+"/preview",application);
      expect(check.proposed.report.bases[0].quantity).toBe(quantity);
      const applied=await request.put(recipeUrl,{data:{...application,previewToken:check.token}});
      expect(applied.ok(),await applied.text()).toBeTruthy();
      uses.set(part.id,(await applied.json()).revision);
    }

    const pdf=await request.get(projectPath+"/quotation/pdf");
    expect(pdf.ok(),await pdf.text()).toBeTruthy();
    expect((await pdf.body()).subarray(0,4).toString()).toBe("%PDF");
    const quote=await (await request.get(projectPath+"/quotation")).json();
    expect(quote.materialCost).toBe(56);
    expect(quote.rooms).toHaveLength(1);
    expect(quote.rooms[0].name).toBe("Obra exterior");
    expect(quote.rooms[0].elements.map((e:{quantity:number})=>e.quantity)).toEqual([0.6,5]);
  } finally {
    for(const [id,revision] of uses) {
      const cleared=await request.delete(root+`/construction-elements/${id}/recipe?expectedRevision=${revision}`);
      expect(cleared.ok(),await cleared.text()).toBeTruthy();
    }
    const removed=await request.delete(url+`/${saved.id}?expectedRevision=${saved.revision}`);
    expect(removed.ok(),await removed.text()).toBeTruthy();
  }
});
