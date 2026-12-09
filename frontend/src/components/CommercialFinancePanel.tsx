import {useEffect,useState} from 'react';
import {api} from '../services/estimationService';

type Mode='FIXED'|'PERCENT';
type Supplier='CONTRACTOR'|'CLIENT';
type Availability='UNKNOWN'|'NOT_ORDERED'|'ORDERED'|'ON_SITE'|'UNAVAILABLE';
type Input={mode:Mode,value:number};
type Supply={supplier:Supplier,availability:Availability};
type Material=Supply & {key:string,elementId:number,location:string,name:string,unit:string,quantity:number|null,estimate:number|null};
type Settings={indirect:Input,profit:Input,discount:Input,taxes:{name:string,rate:number}[],supplies:Record<string,Supply>};
type Charge={mode:Mode,entered:number,base:number,amount:number};
type Pricing={contractorMaterials:number,clientMaterialsReference:number,labor:number,equipment:number,
 direct:number,indirect:Charge,subtotal:number,profit:Charge,beforeDiscount:number,discount:Charge,
 taxBase:number,taxes:{name:string,rate:number,base:number,amount:number}[],total:number,materials:Material[],warnings:string[]};
type Finance={settings:Settings,pricing:Pricing};
type Preview={token:string,previous:Pricing,proposed:Pricing};
type Payment={kind:'ADVANCE'|'PAYMENT',date:string,amount:string,method:string,reference:string};
type Event={id:number,kind:'ADVANCE'|'PAYMENT'|'VOID',date:string,amount:number,method:string|null,
 reference:string|null,reason:string|null,voidsId:number|null};
type Ledger={version:number,quoted:number,collected:number,remaining:number,events:Event[]};
const box='rounded border p-2';
const money=(n:number)=>new Intl.NumberFormat('es-MX',{style:'currency',currency:'MXN'}).format(n);
const availability:Record<Availability,string>={UNKNOWN:'Sin confirmar',NOT_ORDERED:'Sin comprar',ORDERED:'Pedido',ON_SITE:'En obra',UNAVAILABLE:'No disponible'};
const kindLabels={ADVANCE:'Anticipo',PAYMENT:'Pago',VOID:'Anulación'};
const blank=():Payment=>({kind:'ADVANCE',date:'',amount:'',method:'',reference:''});

function Summary({p}:{p:Pricing}){
 function charge(label:string,c:Charge){return <li>{label}: {money(c.amount)} ({c.mode==='PERCENT'?`${c.entered}% sobre ${money(c.base)}`:'fijo'})</li>;}
 return <ul className="space-y-1">
  <li>Materiales a cargo del contratista: {money(p.contractorMaterials)}</li>
  <li>Materiales del cliente, solo referencia: {money(p.clientMaterialsReference)}</li>
  <li>Mano de obra: {money(p.labor)} · Equipo: {money(p.equipment)}</li>
  <li>Costo directo a cobrar: {money(p.direct)}</li>
  {charge('Indirectos',p.indirect)}<li>Subtotal de costo: {money(p.subtotal)}</li>
  {charge('Utilidad',p.profit)}<li>Precio antes de descuento: {money(p.beforeDiscount)}</li>
  {charge('Descuento',p.discount)}<li>Base después de descuento: {money(p.taxBase)}</li>
  {p.taxes.map(t=><li key={t.name}>{t.name}: {money(t.amount)} ({t.rate}% sobre {money(t.base)})</li>)}
  <li className="font-bold">Total a pagar al contratista: {money(p.total)}</li>
 </ul>;
}

export function CommercialFinancePanel({projectId,blocked,onSaved}:{projectId:number,blocked:boolean,onSaved:()=>Promise<void>}){
 const root=`/projects/${projectId}`,path=root+'/commercial-finance';
 const [state,setState]=useState<Finance|null>(null),[edit,setEdit]=useState<Settings|null>(null),[review,setReview]=useState<Preview|null>(null);
 const [versions,setVersions]=useState<{number:number}[]>([]),[ledger,setLedger]=useState<Ledger|null>(null),[version,setVersion]=useState(0);
 const [payment,setPayment]=useState<Payment>(blank),[paymentAction,setPaymentAction]=useState<{id:number,kind:'correct'|'void'}|null>(null),[reason,setReason]=useState('');
 const [busy,setBusy]=useState(false),[message,setMessage]=useState(''),[error,setError]=useState('');
 const run=async(fn:()=>Promise<void>)=>{setBusy(true);setError('');setMessage('');try{await fn();}catch(e){setError(e instanceof Error?e.message:String(e));}finally{setBusy(false);}};
 useEffect(()=>{
  let active=true;
  setBusy(true);
  Promise.all([api<Finance>(path),api<{number:number}[]>(root+'/quotation-versions')])
   .then(([current,list])=>{if(active){setState(current);setEdit(current.settings);setVersions(list);setReview(null);}})
   .catch(e=>{if(active)setError(e instanceof Error?e.message:String(e));})
   .finally(()=>{if(active)setBusy(false);});
  return ()=>{active=false;};
 },[path,root]);
 function replace(s:Settings){setEdit(s);setReview(null);}
 function changeSupply(lines:Material[], patch:Partial<Supply>){
  setEdit(current=>{
   if(!current)return current;
   const next={...current.supplies};
   lines.forEach(line=>{next[line.key]={...(next[line.key]??{supplier:line.supplier,availability:line.availability}),...patch};});
   return {...current,supplies:next};
  });
  setReview(null);
 }
 const payPath=`${root}/quotation-versions/${version}/payments`;
 const kind=(x:Payment['kind'])=> (x==='ADVANCE'?'Anticipo':'Pago');
 function selectedEvent(id:number,k:'correct'|'void',e:Event){
  setPaymentAction({id,kind:k});setReason('');
  setPayment({kind:e.kind==='ADVANCE'?'ADVANCE':'PAYMENT',date:e.date,amount:String(e.amount),method:e.method??'',reference:e.reference??''});
 }
 return <section className="space-y-4 rounded border p-4" aria-label="Finanzas, suministro y cobros">
 <h3 className="font-bold">Finanzas, suministro y cobros</h3>
 {error&&<p role="alert">{error}</p>}{message&&<p role="status">{message}</p>}
 {state&&edit&&<fieldset className="space-y-3" disabled={busy||blocked}>
  <h4 className="font-semibold">Precio guardado</h4><Summary p={state.pricing}/>
  <h4 className="font-semibold">Editar composición del precio</h4>
  {(['indirect','profit','discount'] as const).map((key,i)=>{
   const label=['Indirectos','Utilidad','Descuento'][i];
   return <div key={key} className="flex flex-wrap gap-2">
    <label>Modalidad: {label} <select className={box} value={edit[key].mode} onChange={e=>replace({...edit,[key]:{...edit[key],mode:e.target.value as Mode}})}><option value="FIXED">Importe fijo</option><option value="PERCENT">Porcentaje de la base</option></select></label>
    <label>Valor: {label} <input className={box} type="number" min="0" step="0.01" value={Number.isFinite(edit[key].value)?edit[key].value:''} onChange={e=>replace({...edit,[key]:{...edit[key],value:e.target.valueAsNumber}})}/></label>
   </div>;
  })}
  <p>Utilidad como recargo sobre costo. Los impuestos no se activan por defecto ni certifican cumplimiento fiscal.</p>
  {edit.taxes.map((tax,i)=><div key={i} className="flex flex-wrap gap-2">
   <label>Nombre impuesto {i+1} <input className={box} maxLength={100} value={tax.name} onChange={e=>replace({...edit,taxes:edit.taxes.map((t,j)=>j===i?{...t,name:e.target.value}:t)})}/></label>
   <label>Tasa impuesto {i+1} <input className={box} type="number" min="0" max="100" step="0.01" value={Number.isFinite(tax.rate)?tax.rate:''} onChange={e=>replace({...edit,taxes:edit.taxes.map((t,j)=>j===i?{...t,rate:e.target.valueAsNumber}:t)})}/></label>
   <button type="button" className={box} onClick={()=>replace({...edit,taxes:edit.taxes.filter((_,j)=>j!==i)})}>Quitar impuesto {i+1}</button>
  </div>)}
  <button type="button" className={box} onClick={()=>replace({...edit,taxes:[...edit.taxes,{name:'',rate:0}]})}>Agregar impuesto</button>
  <h4 className="font-semibold">Asignar responsable por material</h4>
  <p>El responsable de compra no indica si el material ya está en obra.</p>
  {[...new Set(state.pricing.materials.map(m=>m.elementId))].map(id=>{
   const lines=state.pricing.materials.filter(m=>m.elementId===id);
   return <div className="space-y-2 rounded border p-3" key={id}>
    <p>{lines[0].location}</p>
    <button type="button" className={box} onClick={()=>changeSupply(lines,{supplier:'CLIENT'})}>Toda la partida: cliente</button>{' '}
    <button type="button" className={box} onClick={()=>changeSupply(lines,{supplier:'CONTRACTOR'})}>Toda la partida: contratista</button>
    {lines.map(line=>{const s=edit.supplies[line.key]??line;return <div key={line.key} className="flex flex-wrap gap-2">
      <span>{line.name} · {line.quantity??'Pendiente'} {line.unit}</span>
      <label>Responsable: {line.name} <select className={box} value={s.supplier} onChange={e=>changeSupply([line],{supplier:e.target.value as Supplier})}><option value="CONTRACTOR">Contratista</option><option value="CLIENT">Cliente</option></select></label>
      <label>Disponibilidad: {line.name} <select className={box} value={s.availability} onChange={e=>changeSupply([line],{availability:e.target.value as Availability})}>{Object.entries(availability).map(([key,value])=><option value={key} key={key}>{value}</option>)}</select></label>
     </div>;})}
   </div>;
  })}
  <button type="button" className={box} onClick={()=>void run(async()=>setReview(await api<Preview>(path+'/preview','POST',edit)))}>Previsualizar precio y suministro</button>
  {review&&<div className="space-y-2 rounded border p-3">
   <p>Antes: {money(review.previous.total)} → Propuesto: {money(review.proposed.total)}</p>
   <Summary p={review.proposed}/>
   <button type="button" className={box} onClick={()=>void run(async()=>{
    const fresh=await api<Finance>(path,'PUT',{settings:edit,token:review.token});
    setState(fresh);setEdit(fresh.settings);setReview(null);await onSaved();setMessage('Finanzas y suministro guardados en el borrador.');
   })}>Confirmar precio y suministro</button>
  </div>}
  {(['CLIENT','CONTRACTOR'] as const).map(s=><div key={s}>
   <h4 className="font-semibold">{s==='CLIENT'?'Lista del cliente (no cobrada)':'Lista del contratista'}</h4>
   <ul>{state.pricing.materials.filter(m=>m.supplier===s).map(m=><li key={m.key}>{m.location} · {m.name}: {m.quantity??'Pendiente'} {m.unit} · {availability[m.availability]}{m.estimate==null?'':` · ${money(m.estimate)}`}</li>)}</ul>
  </div>)}
 </fieldset>}
 <fieldset disabled={busy} className="space-y-2">
  <h4 className="font-semibold">Anticipos y pagos de una versión</h4>
  <button type="button" className={box} onClick={()=>void run(async()=>setVersions(await api<{number:number}[]>(root+'/quotation-versions')))}>Actualizar versiones para cobros</button>{' '}
  <label>Versión para cobros <select className={box} value={version||''} onChange={e=>{const n=Number(e.target.value);setVersion(n);setLedger(null);setPayment(blank());setPaymentAction(null);if(n)void run(async()=>setLedger(await api<Ledger>(`${root}/quotation-versions/${n}/payments`)));}}>
   <option value="">Selecciona una versión</option>{versions.map(v=><option key={v.number} value={v.number}>v{v.number}</option>)}
  </select></label>
  {ledger&&<>
   <p>Cotizado: {money(ledger.quoted)} · Cobrado: {money(ledger.collected)} · Saldo: {money(ledger.remaining)}</p>
   <ul>{ledger.events.map(e=>{
    const voided=ledger.events.some(v=>v.voidsId===e.id);
    return <li key={e.id}>#{e.id} · {e.date} · {kindLabels[e.kind]} {e.kind==='VOID'?`#${e.voidsId} · ${e.reason}`:`${money(e.amount)} · ${e.method} · ${e.reference}${voided?' · Anulado':''}`}
     {!voided&&e.kind!=='VOID'&&<>{' '}<button type="button" className={box} onClick={()=>selectedEvent(e.id,'void',e)}>Anular #{e.id}</button>{' '}<button type="button" className={box} onClick={()=>selectedEvent(e.id,'correct',e)}>Corregir #{e.id}</button></>}
    </li>;
   })}</ul>
   <form className="space-y-2" onSubmit={e=>{e.preventDefault();void run(async()=>{
    const input={...payment,amount:Number(payment.amount)};
    const endpoint=paymentAction?`${payPath}/${paymentAction.id}/${paymentAction.kind}`:payPath;
    setLedger(await api<Ledger>(endpoint,'POST',paymentAction?{reason,...(paymentAction.kind==='correct'?{replacement:input}:{})}:input));
    setPayment(blank());setPaymentAction(null);setReason('');setMessage('Movimientos de la versión actualizados.');
   });}}>
    {paymentAction&&<label>Motivo de {paymentAction.kind==='void'?'anulación':'corrección'} <input required maxLength={500} className={box} value={reason} onChange={e=>setReason(e.target.value)}/></label>}
    {paymentAction?.kind!=='void'&&<div className="flex flex-wrap gap-2">
     <label>Tipo de cobro <select className={box} value={payment.kind} onChange={e=>setPayment({...payment,kind:e.target.value as Payment['kind']})}>{(['ADVANCE','PAYMENT'] as const).map(k=><option value={k} key={k}>{kind(k)}</option>)}</select></label>
     <label>Fecha de cobro <input required className={box} type="date" value={payment.date} onChange={e=>setPayment({...payment,date:e.target.value})}/></label>
     <label>Importe del cobro <input required className={box} type="number" min="0.01" step="0.01" value={payment.amount} onChange={e=>setPayment({...payment,amount:e.target.value})}/></label>
     <label>Método de cobro <input required className={box} maxLength={60} value={payment.method} onChange={e=>setPayment({...payment,method:e.target.value})}/></label>
     <label>Referencia del cobro <input required className={box} maxLength={150} value={payment.reference} onChange={e=>setPayment({...payment,reference:e.target.value})}/></label>
    </div>}
    <button className={box}>{paymentAction?(paymentAction.kind==='void'?'Confirmar anulación':'Confirmar corrección'):'Registrar cobro'}</button>
    {paymentAction&&<button type="button" className={box} onClick={()=>{setPaymentAction(null);setPayment(blank());setReason('');}}>Cancelar</button>}
   </form>
  </>}
 </fieldset>
 </section>;
}
