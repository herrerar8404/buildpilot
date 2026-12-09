import type { Report } from '../services/recipeService';
export function RecipeReport({report}:{report:Report}) {
 return <div className="space-y-2 overflow-x-auto">
  {report.pending.map((p,i)=><p key={i} className="text-amber-800">{p}</p>)}
  <table className="w-full text-left text-sm"><thead><tr>{['Trabajo / recurso','Origen y regla','Cantidad / unidad','Tarifa','Importe'].map(t=><th key={t} className="p-2">{t}</th>)}</tr></thead><tbody>
  {report.lines.map(l=><tr key={l.resourceKey} className="border-t"><td className="p-2">{l.work} / {l.name} ({l.kind})</td><td className="p-2">{l.origin}{l.kind==='MATERIAL'?`; merma ${l.waste}%`:''}</td><td className="p-2">{l.quantity??'Pendiente'} {l.unit}</td><td className="p-2">${l.price.toFixed(2)}</td><td className="p-2">{l.cost==null?'Pendiente':`$${l.cost.toFixed(2)}`}</td></tr>)}
  </tbody></table>
  <p>Materiales: ${report.materials.toFixed(2)} · Mano de obra: ${report.labor.toFixed(2)} · Equipo: ${report.equipment.toFixed(2)} · Total: ${report.total.toFixed(2)}</p>
 </div>;
}
