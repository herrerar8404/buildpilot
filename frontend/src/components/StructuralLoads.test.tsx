import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, expect, it, vi } from "vitest";
import { StructuralLoads } from "./StructuralLoads";
import type { StructuralRevision } from "../types/structure";
import { api } from "../services/estimationService";
vi.mock("../services/estimationService", () => ({ api: vi.fn() }));
const mocked = vi.mocked(api);
const revision = { id: 1, revisionNumber: 1, ownerIdentity: "Local", stale: false, input: { sources: [{ id: "s", title: "Ensayo" }] } } as StructuralRevision;
beforeEach(() => { mocked.mockReset(); mocked.mockResolvedValue([]); });
it("submits signed forces with declared source and no implicit self weight or factors", async () => {
 render(<StructuralLoads projectId={9} revision={revision} />);const user=userEvent.setup();
 await waitFor(()=>expect(screen.getByRole("button",{name:"Agregar caso de carga"})).toBeEnabled());
 await user.click(screen.getByRole("button",{name:"Agregar caso de carga"}));await user.type(screen.getByLabelText("Nombre caso 1"),"Permanente");await user.selectOptions(screen.getByLabelText("Fuente caso 1"),"s");
 await user.click(screen.getByRole("button",{name:"Agregar carga declarada"}));await user.selectOptions(screen.getByLabelText("Caso carga 1"),"caso-1");await user.type(screen.getByLabelText("Valor carga 1 (kN)"),"-5");await user.selectOptions(screen.getByLabelText("Fuente carga 1"),"s");
 mocked.mockResolvedValueOnce({id:2,revisionNumber:1,stale:false,snapshotHash:"h",summary:{cases:[{id:"caso-1",components:{Z:-5},unit:"kN"}],combinations:[],pending:["Modelo pendiente"]}});
 await user.click(screen.getByRole("button",{name:"Guardar registro de cargas"}));expect(await screen.findByRole("status")).toHaveTextContent("análisis no ejecutado");
 expect(mocked).toHaveBeenCalledWith("/projects/9/structural-revisions/1/loads","POST",expect.objectContaining({expectedRevision:0,combinations:[],loads:[expect.objectContaining({value:-5,unit:"kN",target:"PROJECT",targetId:null,direction:"Z",sourceId:"s"})]}));expect(screen.getByText(/No son reacciones ni esfuerzos/)).toBeVisible();
});
it("preserves data when concurrent save fails",async()=>{
 render(<StructuralLoads projectId={9} revision={revision} />);const user=userEvent.setup();await waitFor(()=>expect(screen.getByRole("button",{name:"Guardar registro de cargas"})).toBeEnabled());await user.clear(screen.getByLabelText("Responsable del registro de cargas"));await user.type(screen.getByLabelText("Responsable del registro de cargas"),"Nueva captura");mocked.mockRejectedValueOnce(new Error("El registro cambió"));await user.click(screen.getByRole("button",{name:"Guardar registro de cargas"}));expect(await screen.findByRole("alert")).toHaveTextContent("El registro cambió");expect(screen.getByLabelText("Responsable del registro de cargas")).toHaveValue("Nueva captura");
});
it("disables writes on an obsolete structural snapshot",async()=>{
 render(<StructuralLoads projectId={9} revision={{...revision,stale:true}} />);await waitFor(()=>expect(mocked).toHaveBeenCalledTimes(2));expect(screen.getByRole("button",{name:"Guardar registro de cargas"})).toBeDisabled();expect(screen.getByText(/Captura desactualizada/)).toBeVisible();
});
