import { useState } from "react";
import { useNavigate, useParams } from "react-router-dom";
import { ProjectNormativePanel } from "../components/ProjectNormativePanel";
import { StructuralDossier } from "../components/StructuralDossier";
export function StructurePage() {
 const { projectId }=useParams<{ projectId?:string }>();const navigate=useNavigate();const [id,setId]=useState(projectId ?? "");
 const [contextRevision,setContextRevision]=useState(0);
 const parsed=Number(projectId);return <section className="space-y-4">
 <form className="flex items-end gap-3 rounded bg-white p-4" onSubmit={e=>{e.preventDefault();if(Number.isInteger(Number(id)) && Number(id)>0)navigate(`/structure/${Number(id)}`);}}>
 <label>ID del proyecto<input className="block rounded border p-2" required type="number" min="1" value={id} onChange={e=>setId(e.target.value)} /></label><button className="rounded border p-2">Abrir datos estructurales</button>
 </form>{Number.isInteger(parsed) && parsed>0 && <><ProjectNormativePanel key={`context-${parsed}`} projectId={parsed} onChanged={()=>setContextRevision(n=>n+1)} /><StructuralDossier key={parsed} projectId={parsed} contextRevision={contextRevision} /></>}</section>;
}
