import { test, expect } from "./fixtures";

test("links a stair to an existing opening and quotes it once across both plants", async ({ page, request, project }) => {
  const root=(process.env.E2E_API_URL??"http://127.0.0.1:8080")+"/api/v1";
  const path=root+`/projects/${project.id}`;
  const layout={x:0,y:0,width:8,length:4};
  async function post(url:string,data:unknown){
    const response=await request.post(url,{data});expect(response.ok(),await response.text()).toBeTruthy();
    return response.json();
  }
  const [lower]=await (await request.get(path+"/levels")).json();
  const upper=await post(path+"/levels",{name:"Alta",elevation:2.8,height:2.6});
  const room=await post(path+"/rooms",{name:"Planta de llegada",width:8,length:4,height:2.6,positionX:0,positionY:0,levelId:upper.id});
  const surface={name:"Entrepiso",kind:"INTERFLOOR",...layout,elevation:2.8,thickness:0.2,holes:[],
    attachments:[{...layout,roomId:room.id,face:"TOP"}]};
  const slab=await post(path+"/surfaces",surface);
  const draft={name:"Escalera principal",fromLevelId:lower.id,toLevelId:upper.id,fromElevation:0,toElevation:2.8,
    width:1,expectedRiser:0.175,position:"INTERIOR",expectedRevision:0,solution:"INCLINED_SLAB",slabThickness:0.14,
    flights:[{x:1,y:2,direction:"EAST",risers:16,going:0.28,arrivalReplacesTread:true}],landings:[],holeIds:[],
    parts:[{work:"TREADS",name:"Peldaños"}]};
  const obstruction=await request.post(path+"/stairs",{data:draft});
  expect(obstruction.status(),await obstruction.text()).toBe(409);
  const patched=await request.put(path+`/surfaces/${slab.id}`,{data:{...surface,attachments:[{...surface.attachments[0],id:slab.attachments[0].id}],
    holes:[{name:"Hueco existente",x:4.3,y:1.4,width:1.1,length:1.2}]}});
  expect(patched.ok(),await patched.text()).toBeTruthy();
  const adjusted=await patched.json();
  const openingId=adjusted.holes[0].id;
  const stair=await post(path+"/stairs",{...draft,holeIds:[openingId]});
  const part=stair.input.parts[0];
  let applicationRevision:number|undefined;
  try {
    expect(stair.geometry.riserHeight).toBe(0.175);
    expect(stair.geometry.treadCount).toBe(15);
    expect(adjusted.netArea).toBe(30.68);
    await page.goto(`/floor-plan/${project.id}`);
    await expect(page.getByTestId("stair-flight")).toHaveCount(1);
    await page.getByRole("combobox",{name:"Planta activa",exact:true}).selectOption(String(upper.id),{timeout:10000});
    await expect(page.getByTestId("stair-flight")).toHaveCount(1);
    const invalidRemoval=await request.put(path+`/surfaces/${slab.id}`,{data:{...surface,attachments:[{...surface.attachments[0],id:slab.attachments[0].id}]}});
    expect(invalidRemoval.status(),await invalidRemoval.text()).toBe(409);
    const invalidLevel=await request.put(path+`/levels/${upper.id}`,{data:{name:"Alta",height:2.6,elevation:3}});
    expect(invalidLevel.status()).toBe(409);

    await post(path+"/quotation",{laborCost:0,indirectCost:0,profitMargin:0,coverageScope:{
      description:"Únicamente peldaños de la escalera",entries:[{elementId:part.id,disposition:"INCLUDED",basisQuantity:15}]}});
    const recipe=await post(root+"/recipes",{expectedRevision:0,definition:{name:`Peldaños ${project.name}`,unit:"PIECE",works:[{
      key:"tread",name:"Peldaños",unit:"PIECE",source:"PIECES",component:"COMMON",resources:[{
        key:"material",kind:"MATERIAL",catalogId:project.materialId,mode:"CONSUMPTION",consumption:1,waste:0,covers:[],
      }],
    }]}});
    const appPath=root+`/construction-elements/${part.id}/recipe`;
    const setup={versionId:recipe.versions[0].id,expectedRevision:0,bindings:[]};
    const review=await post(appPath+"/preview",setup);
    expect(review.proposed.report.materials).toBe(150);
    const applied=await request.put(appPath,{data:{...setup,previewToken:review.token}});
    expect(applied.ok(),await applied.text()).toBeTruthy();
    applicationRevision=(await applied.json()).revision;
    const quote=await (await request.get(path+"/quotation")).json();
    const parts=quote.rooms.flatMap((r:{elements:{id:number}[]})=>r.elements).filter((p:{id:number})=>p.id===part.id);
    expect(parts).toHaveLength(1);
    expect(quote.materialCost).toBe(150);
    const pdf=await request.get(path+"/quotation/pdf");
    expect(pdf.ok()).toBeTruthy(); expect((await pdf.body()).subarray(0,4).toString()).toBe("%PDF");
  } finally {
    if(applicationRevision!=null) {
      const cleared=await request.delete(root+`/construction-elements/${part.id}/recipe?expectedRevision=${applicationRevision}`);
      expect(cleared.ok(),await cleared.text()).toBeTruthy();
    }
    const deleted=await request.delete(path+`/stairs/${stair.id}?expectedRevision=${stair.revision}`);
    expect(deleted.ok(),await deleted.text()).toBeTruthy();
  }
});
