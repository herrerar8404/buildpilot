import {test,expect} from '@playwright/test';
import {readFile} from 'node:fs/promises';
test('stores numbered preliminary versions and the issued PDF independently of the mutable draft',async({page,request},info)=>{
 const base=(process.env.E2E_API_URL??'http://127.0.0.1:8080')+'/api/v1';
 const p=await request.post(base+'/projects',{data:{projectName:`Historial-E2E-${Date.now()}`,clientName:'Prueba',status:'PENDING'}});expect(p.ok()).toBeTruthy();const project=(await p.json()).id;
 const q=await request.post(base+`/projects/${project}/quotation`,{data:{laborCost:100,indirectCost:0,profitMargin:0}});expect(q.ok()).toBeTruthy();
 await page.goto(`/quotations?projectId=${project}`);await page.getByRole('button',{name:'Ver historial comercial',exact:true}).click();
 await expect(page.getByRole('button',{name:'Actualizar historial',exact:true})).toBeEnabled();
 if(!await page.getByRole('textbox',{name:'Nombre del propietario local',exact:true}).isVisible())await page.getByText('Identidad del propietario local',{exact:true}).click();
 await page.getByRole('textbox',{name:'Nombre del propietario local',exact:true}).fill('Propietario E2E identificado');
 await page.getByRole('button',{name:'Guardar identidad local',exact:true}).click();await expect(page.getByRole('status')).toContainText('Identidad local guardada');
 const save=async(note:string,number:number)=>{
  await page.getByRole('textbox',{name:'Nota de nueva versión',exact:true}).fill(note);
  await page.getByRole('button',{name:'Revisar nueva versión comercial',exact:true}).click();
  await page.getByRole('button',{name:'Guardar versión comercial revisada',exact:true}).click();
  await expect(page.getByRole('status')).toContainText(`Versión comercial v${number} guardada`);
 };
 await save('Propuesta preliminar original',1);
 const download=async(name:string)=>{const event=page.waitForEvent('download');await page.getByRole('button',{name:'Descargar PDF de versión guardada',exact:true}).click();const file=info.outputPath(name);await(await event).saveAs(file);return readFile(file);};
 const original=await download('cotizacion-v1.pdf');expect(original.subarray(0,4).toString()).toBe('%PDF');
 await page.getByLabel('Mano de obra',{exact:true}).fill('150');await page.getByRole('button',{name:'Guardar y recalcular',exact:true}).click();
 await expect(page.getByRole('button',{name:'Descargar PDF actualizado',exact:true})).toBeEnabled();
 await save('Ajuste de mano de obra',2);
 await page.getByRole('button',{name:'Comparar importes y partidas',exact:true}).click();await expect(page.getByRole('cell',{name:'Total',exact:true})).toBeVisible();
 await page.getByRole('combobox',{name:'Versión guardada',exact:true}).selectOption('1');
 expect(await download('cotizacion-v1-sin-cambios.pdf')).toEqual(original);
 await page.getByLabel('Motivo para usar versión como base',{exact:true}).fill('Volver a propuesta original sin cambiar geometría');
 await page.getByRole('button',{name:'Revisar uso como base del borrador',exact:true}).click();
 await page.getByRole('button',{name:'Confirmar reemplazo de partidas del borrador',exact:true}).click();
 await expect(page.getByRole('button',{name:'Ver historial comercial',exact:true})).toBeVisible();
 const draft=await(await request.get(base+`/projects/${project}/quotation`)).json();expect(draft.totalCost).toBe(100);expect(draft.basisVersionId).toBeTruthy();expect(draft.coverage.complete).toBe(false);
 const versions=await(await request.get(base+`/projects/${project}/quotation-versions`)).json();expect(versions.map((v:{number:number})=>v.number)).toEqual([2,1]);
 // Immutable commercial records remain in the isolated E2E database; project deletion must protect them.
 const deletion=await request.delete(base+`/projects/${project}`);expect(deletion.status()).toBe(400);
});
