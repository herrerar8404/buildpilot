import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, expect, it, vi } from "vitest";
import { ProjectNormativePanel } from "./ProjectNormativePanel";
import { contextFixture, profileFixture } from "../test/normativeFixtures";
import { api } from "../services/estimationService";
vi.mock("../services/estimationService", () => ({ api: vi.fn() }));
const mocked=vi.mocked(api);
beforeEach(()=>{mocked.mockReset();mocked.mockImplementation(async path=>path==="/normative/profiles"?[profileFixture]:contextFixture);});
function mount(onChanged=vi.fn()){render(<MemoryRouter><ProjectNormativePanel projectId={9} onChanged={onChanged}/></MemoryRouter>);return onChanged;}
it("preserves legacy address without assigning Sombrerete until explicitly selected",async()=>{
 const changed=mount();const user=userEvent.setup();await waitFor(()=>expect(screen.getByRole("button",{name:"Guardar ubicación y perfil"})).toBeEnabled());expect(screen.getByLabelText("Municipio del proyecto")).toHaveValue("");expect(screen.getByLabelText("Dirección o referencia del sitio")).toHaveValue("Dirección anterior");
 await user.click(screen.getByRole("button",{name:"Usar sugerencia inicial: Sombrerete, Zacatecas"}));await user.type(screen.getByLabelText("Responsable de captura de ubicación"),"Local");await user.type(screen.getByLabelText("Motivo de esta versión de ubicación"),"Sitio confirmado");mocked.mockResolvedValueOnce({...contextFixture.current,id:1,revisionNumber:1,location:{...contextFixture.suggestion,address:"Dirección anterior"},actor:"Local",reason:"Sitio confirmado"});await user.click(screen.getByRole("button",{name:"Guardar ubicación y perfil"}));expect(await screen.findByRole("status")).toHaveTextContent("versión nueva");expect(mocked).toHaveBeenCalledWith("/projects/9/normative","POST",expect.objectContaining({expectedRevision:0,profileVersionId:null,location:expect.objectContaining({municipality:"Sombrerete",address:"Dirección anterior"})}));expect(changed).toHaveBeenCalledOnce();
});
it("keeps unsaved location on concurrent rejection and refresh",async()=>{
 mount();const user=userEvent.setup();await waitFor(()=>expect(screen.getByRole("button",{name:"Guardar ubicación y perfil"})).toBeEnabled());await user.click(screen.getByRole("button",{name:"Usar sugerencia inicial: Sombrerete, Zacatecas"}));await user.clear(screen.getByLabelText("Municipio del proyecto"));await user.type(screen.getByLabelText("Municipio del proyecto"),"Fresnillo");await user.type(screen.getByLabelText("Responsable de captura de ubicación"),"Local");await user.type(screen.getByLabelText("Motivo de esta versión de ubicación"),"Nuevo sitio");mocked.mockRejectedValueOnce(new Error("La versión cambió"));await user.click(screen.getByRole("button",{name:"Guardar ubicación y perfil"}));expect(await screen.findByRole("alert")).toHaveTextContent("La versión cambió");await user.click(screen.getByRole("button",{name:"Recargar ubicación y perfiles sin reemplazar formulario"}));await waitFor(()=>expect(screen.getByRole("button",{name:"Guardar ubicación y perfil"})).toBeEnabled());expect(screen.getByLabelText("Municipio del proyecto")).toHaveValue("Fresnillo");
});
it("shows incompatible candidates and explains unavailable calculation without executing",async()=>{
 mount();const user=userEvent.setup();await waitFor(()=>expect(screen.getByRole("button",{name:"Consultar disponibilidad estructural"})).toBeEnabled());expect(screen.getByRole("option",{name:/Perfil fixture/})).toBeDisabled();mocked.mockResolvedValueOnce({eligible:false,profileVersionId:null,capability:"CM1",reasons:["IMPLEMENTATION_UNAVAILABLE: cálculo pendiente"]});await user.click(screen.getByRole("button",{name:"Consultar disponibilidad estructural"}));expect(await screen.findByText("Cálculo estructural pendiente")).toBeVisible();expect(screen.getByText(/IMPLEMENTATION_UNAVAILABLE/)).toBeVisible();
});
