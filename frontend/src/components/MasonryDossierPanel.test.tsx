import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, expect, it, vi } from "vitest";
import { MasonryDossierPanel } from "./MasonryDossierPanel";
import type { StructuralRevision } from "../types/structure";
import { api } from "../services/estimationService";
vi.mock("../services/estimationService", () => ({ api: vi.fn() }));
const mocked=vi.mocked(api);
const revision={id:1,revisionNumber:1,ownerIdentity:"Local",stale:false,input:{system:"CM1",sources:[{id:"s",title:"Ensayo"}]}} as StructuralRevision;
beforeEach(()=>{mocked.mockReset();mocked.mockImplementation(async path=>path.endsWith("/walls")?[{id:7,levelId:1,structuralRole:"LOAD_BEARING_PROPOSED",openings:0}]:[]);});
it("keeps missing confinement geometry null and does not duplicate a wall panel",async()=>{
 render(<MasonryDossierPanel projectId={9} revision={revision}/>);const user=userEvent.setup();await waitFor(()=>expect(screen.getByLabelText("Agregar ficha de muro físico")).toBeEnabled());await user.selectOptions(screen.getByLabelText("Agregar ficha de muro físico"),"7");expect(screen.queryByRole("option",{name:/Muro #7/})).not.toBeInTheDocument();await user.selectOptions(screen.getByLabelText("Fuente muro 7"),"s");
 await user.click(screen.getByRole("button",{name:"Agregar castillo o cadena declarados"}));await user.type(screen.getByLabelText("Identidad física confinamiento 1"),"C1");await user.click(screen.getByLabelText("Muro #7",{selector:'input[type="checkbox"]'}));await user.selectOptions(screen.getByLabelText("Fuente confinamiento 1"),"s");
 mocked.mockResolvedValueOnce({id:1,revisionNumber:1,stale:false,snapshotHash:"h",input:{confinement:[]},report:{panels:[],pending:["Sin análisis global"]}});await user.click(screen.getByRole("button",{name:"Guardar expediente de mampostería"}));expect(await screen.findByRole("status")).toHaveTextContent("sin comprobar");expect(mocked).toHaveBeenCalledWith("/projects/9/structural-revisions/1/masonry","POST",expect.objectContaining({expectedRevision:0,expectedLoadPackageId:null,confinement:[expect.objectContaining({physicalId:"C1",kind:"CASTILLO",wallIds:[7],length:null,sectionWidth:null,sectionDepth:null,axis:null,detailReference:null})]}));expect(screen.getByText(/Diseño: no ejecutado/)).toBeVisible();
});
it("preserves an unsaved dossier after a load-version conflict",async()=>{
 render(<MasonryDossierPanel projectId={9} revision={revision}/>);const user=userEvent.setup();await waitFor(()=>expect(screen.getByLabelText("Responsable del expediente")).toBeEnabled());await user.clear(screen.getByLabelText("Responsable del expediente"));await user.type(screen.getByLabelText("Responsable del expediente"),"Mi captura");mocked.mockRejectedValueOnce(new Error("Cambió el inventario de cargas"));await user.click(screen.getByRole("button",{name:"Guardar expediente de mampostería"}));expect(await screen.findByRole("alert")).toHaveTextContent("Cambió el inventario");expect(screen.getByLabelText("Responsable del expediente")).toHaveValue("Mi captura");
});
it("prevents writes to an obsolete architectural snapshot",async()=>{
 render(<MasonryDossierPanel projectId={9} revision={{...revision,stale:true}}/>);await waitFor(()=>expect(mocked).toHaveBeenCalledTimes(3));expect(screen.getByRole("button",{name:"Guardar expediente de mampostería"})).toBeDisabled();
});
